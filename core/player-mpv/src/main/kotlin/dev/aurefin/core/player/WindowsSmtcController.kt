package dev.aurefin.core.player

import com.sun.jna.CallbackReference
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.COM.Unknown
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Native Windows 10/11 System Media Transport Controls (SMTC) integration via pure JNA WinRT COM vtables.
 *
 * Architecture & Threading Guarantees:
 * - Works identically on Windows x64 and Windows ARM64 with zero extra native DLLs (uses OS `combase.dll`).
 * - Runs all WinRT COM calls on a single dedicated MTA daemon thread (`RoInitialize(RO_INIT_MULTITHREADED)`),
 *   so it never interferes with AWT EDT's STA apartment and never blocks Compose UI rendering.
 * - COM event handlers implement `IAgileObject` so WinRT dispatches hardware media-key & flyout clicks
 *   directly without cross-apartment STA message-pump deadlocks.
 * - Timeline updates are throttled to <=1Hz (unless forced on seek/pause/play) to keep the Windows 11
 *   media flyout smooth and free of RPC chatter.
 */
class WindowsSmtcController : SystemMediaControls {
    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    private val closed = AtomicBoolean(false)
    private val available = AtomicBoolean(false)

    override val isSupported: Boolean
        get() = isWindows && !closed.get()

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Aurefin-WinSMTC").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }

    @Volatile
    private var commandListener: ((SmtcCommand) -> Unit)? = null

    private var combase: CombaseLibrary? = null
    private var roInitialized = false
    private var attachedHwnd: Long = 0L

    private var smtc: ComObject? = null
    private var smtc2: ComObject? = null
    private var displayUpdater: ComObject? = null
    private var timelineProperties: ComObject? = null

    private var buttonHandler: ComTypedEventHandler? = null
    private var buttonToken: Long = 0L
    private var seekHandler: ComTypedEventHandler? = null
    private var seekToken: Long = 0L

    private var lastMetadata: SmtcMetadata? = null
    private var lastPlaybackState: SmtcPlaybackState? = null

    @Volatile
    private var lastTimelinePushNs: Long = 0L

    @Volatile
    private var lastPushedPosSec: Double = -1.0

    @Volatile
    private var lastPushedDurSec: Double = -1.0

    override fun attach(windowHwnd: Long, onCommand: (SmtcCommand) -> Unit) {
        if (!isWindows || closed.get() || windowHwnd == 0L) return
        commandListener = onCommand
        submitSafe {
            if (attachedHwnd == windowHwnd && smtc != null) {
                enableControlsLocked()
                return@submitSafe
            }
            detachLocked()
            initForWindowLocked(windowHwnd)
        }
    }

    override fun updateMetadata(metadata: SmtcMetadata) {
        if (!isWindows || closed.get()) return
        submitSafe {
            if (metadata == lastMetadata) return@submitSafe
            val updater = displayUpdater ?: return@submitSafe
            lastMetadata = metadata

            // MediaPlaybackType.Video = 2
            updater.invokeInt(VTBL_UPDATER_PUT_TYPE, MEDIA_PLAYBACK_TYPE_VIDEO)

            val videoPropsRef = PointerByReference()
            if (updater.invokeInt(VTBL_UPDATER_GET_VIDEO_PROPERTIES, videoPropsRef) >= 0 && videoPropsRef.value != null) {
                val videoProps = ComObject(videoPropsRef.value)
                try {
                    withHString(metadata.title) { hTitle ->
                        videoProps.invokeInt(VTBL_VIDEO_PROPS_PUT_TITLE, hTitle)
                    }
                    withHString(metadata.subtitle.orEmpty()) { hSub ->
                        videoProps.invokeInt(VTBL_VIDEO_PROPS_PUT_SUBTITLE, hSub)
                    }
                } finally {
                    runCatching { videoProps.Release() }
                }
            }

            // Optional poster artwork thumbnail via RandomAccessStreamReference.CreateFromUri
            val thumbUrl = metadata.thumbnailUrl?.takeIf {
                it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
            }
            if (thumbUrl != null) {
                val streamRefPtr = createStreamReferenceFromUriLocked(thumbUrl)
                if (streamRefPtr != null) {
                    val streamRefCom = ComObject(streamRefPtr)
                    try {
                        updater.invokeInt(VTBL_UPDATER_PUT_THUMBNAIL, streamRefPtr)
                    } finally {
                        runCatching { streamRefCom.Release() }
                    }
                } else {
                    updater.invokeInt(VTBL_UPDATER_PUT_THUMBNAIL, Pointer.NULL)
                }
            } else {
                updater.invokeInt(VTBL_UPDATER_PUT_THUMBNAIL, Pointer.NULL)
            }

            updater.invokeInt(VTBL_UPDATER_UPDATE)
        }
    }

    override fun updatePlaybackState(state: SmtcPlaybackState) {
        if (!isWindows || closed.get()) return
        submitSafe {
            if (state == lastPlaybackState) return@submitSafe
            val ctrl = smtc ?: return@submitSafe
            lastPlaybackState = state

            ctrl.invokeInt(VTBL_SMTC_PUT_IS_ENABLED, if (state.status == SmtcPlaybackStatus.CLOSED) 0.toByte() else 1.toByte())
            ctrl.invokeInt(VTBL_SMTC_PUT_PLAYBACK_STATUS, state.status.winrtValue)
            ctrl.invokeInt(VTBL_SMTC_PUT_IS_NEXT_ENABLED, if (state.canNext) 1.toByte() else 0.toByte())
            ctrl.invokeInt(VTBL_SMTC_PUT_IS_PREVIOUS_ENABLED, if (state.canPrevious) 1.toByte() else 0.toByte())

            smtc2?.invokeInt(VTBL_SMTC2_PUT_PLAYBACK_RATE, state.playbackRate.coerceIn(0.25, 4.0))
        }
    }

    override fun updateTimeline(timeline: SmtcTimeline, force: Boolean) {
        if (!isWindows || closed.get()) return
        val nowNs = System.nanoTime()
        if (!force && (nowNs - lastTimelinePushNs) < TIMELINE_THROTTLE_NS) {
            return
        }
        if (!force && abs(timeline.positionSeconds - lastPushedPosSec) < 0.8 &&
            abs(timeline.durationSeconds - lastPushedDurSec) < 0.5
        ) {
            return
        }
        lastTimelinePushNs = nowNs
        lastPushedPosSec = timeline.positionSeconds
        lastPushedDurSec = timeline.durationSeconds

        submitSafe {
            val ctrl2 = smtc2 ?: return@submitSafe
            val durationTicks = (timeline.durationSeconds.coerceAtLeast(0.0) * TICKS_PER_SECOND).roundToLong()
            if (durationTicks <= 0L) return@submitSafe
            val positionTicks = (timeline.positionSeconds.coerceIn(0.0, timeline.durationSeconds) * TICKS_PER_SECOND).roundToLong()

            val timelineCom = timelineProperties ?: activateTimelinePropertiesLocked()?.also {
                timelineProperties = it
            } ?: return@submitSafe
            timelineCom.invokeInt(VTBL_TIMELINE_PUT_START_TIME, 0L)
            timelineCom.invokeInt(VTBL_TIMELINE_PUT_MIN_SEEK_TIME, 0L)
            timelineCom.invokeInt(VTBL_TIMELINE_PUT_END_TIME, durationTicks)
            timelineCom.invokeInt(VTBL_TIMELINE_PUT_MAX_SEEK_TIME, durationTicks)
            timelineCom.invokeInt(VTBL_TIMELINE_PUT_POSITION, positionTicks)
            ctrl2.invokeInt(VTBL_SMTC2_UPDATE_TIMELINE, timelineCom.pointer)
        }
    }

    override fun clear() {
        if (!isWindows || closed.get()) return
        commandListener = null
        submitSafe {
            lastMetadata = null
            lastPlaybackState = null
            lastPushedPosSec = -1.0
            lastPushedDurSec = -1.0
            displayUpdater?.let { updater ->
                runCatching {
                    updater.invokeInt(VTBL_UPDATER_CLEAR_ALL)
                    updater.invokeInt(VTBL_UPDATER_UPDATE)
                }
            }
            smtc?.let { ctrl ->
                runCatching {
                    ctrl.invokeInt(VTBL_SMTC_PUT_PLAYBACK_STATUS, SmtcPlaybackStatus.CLOSED.winrtValue)
                    ctrl.invokeInt(VTBL_SMTC_PUT_IS_ENABLED, 0.toByte())
                }
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        commandListener = null
        runCatching {
            val future = executor.submit {
                detachLocked()
                if (roInitialized) {
                    runCatching { combase?.RoUninitialize() }
                    roInitialized = false
                }
            }
            future.get(1500, TimeUnit.MILLISECONDS)
        }
        executor.shutdownNow()
    }

    internal fun isAttachedForTest(): Boolean {
        if (!isWindows || closed.get()) return false
        return runCatching {
            executor.submit<Boolean> { smtc != null && available.get() }.get(1500, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
    }

    private fun submitSafe(block: () -> Unit) {
        if (closed.get() || executor.isShutdown) return
        runCatching {
            executor.execute {
                if (closed.get()) return@execute
                runCatching(block).onFailure { err ->
                    println("[Aurefin][smtc] WinRT call skipped: ${err.message}")
                }
            }
        }
    }

    private fun ensureCombaseLocked(): CombaseLibrary? {
        combase?.let { return it }
        val lib = runCatching {
            Native.load("combase", CombaseLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }.getOrNull() ?: return null
        combase = lib
        if (!roInitialized) {
            val hr = lib.RoInitialize(RO_INIT_MULTITHREADED)
            // S_OK (0) or S_FALSE (1) mean initialized; RPC_E_CHANGED_MODE (0x80010106) means already initialized in another mode
            if (hr == 0 || hr == 1) {
                roInitialized = true
            }
        }
        return lib
    }

    private fun initForWindowLocked(hwndValue: Long) {
        val lib = ensureCombaseLocked() ?: return
        val interopPtrRef = PointerByReference()
        val factoryHr = withHString(RUNTIME_CLASS_SMTC) { hClass ->
            lib.RoGetActivationFactory(hClass, Guid.REFIID(IID_SMTC_INTEROP), interopPtrRef)
        }
        if (factoryHr < 0 || interopPtrRef.value == null) {
            println("[Aurefin][smtc] RoGetActivationFactory failed hr=0x${factoryHr.toUInt().toString(16)}")
            return
        }

        val interopCom = ComObject(interopPtrRef.value)
        try {
            val smtcPtrRef = PointerByReference()
            val hwndPtr = Pointer.createConstant(hwndValue)
            val getHr = interopCom.invokeInt(
                VTBL_INTEROP_GET_FOR_WINDOW,
                hwndPtr,
                Guid.REFIID(IID_SMTC),
                smtcPtrRef,
            )
            if (getHr < 0 || smtcPtrRef.value == null) {
                println("[Aurefin][smtc] GetForWindow failed hr=0x${getHr.toUInt().toString(16)}")
                return
            }

            val ctrl = ComObject(smtcPtrRef.value)
            smtc = ctrl
            attachedHwnd = hwndValue

            val updaterRef = PointerByReference()
            if (ctrl.invokeInt(VTBL_SMTC_GET_DISPLAY_UPDATER, updaterRef) >= 0 && updaterRef.value != null) {
                displayUpdater = ComObject(updaterRef.value)
            }

            val smtc2Ref = PointerByReference()
            if (ctrl.queryInterface(IID_SMTC2, smtc2Ref) >= 0 && smtc2Ref.value != null) {
                smtc2 = ComObject(smtc2Ref.value)
            }

            registerHandlersLocked(ctrl)
            enableControlsLocked()
            available.set(true)
            println("[Aurefin][smtc] Attached Windows SMTC to HWND=0x${hwndValue.toULong().toString(16)}")
        } finally {
            runCatching { interopCom.Release() }
        }
    }

    private fun registerHandlersLocked(ctrl: ComObject) {
        val btnHandler = ComTypedEventHandler(IID_HANDLER_BUTTON_PRESSED) { _, argsPtr ->
            if (argsPtr == null) return@ComTypedEventHandler
            val argsCom = ComObject(argsPtr)
            val btnRef = IntByReference(-1)
            if (argsCom.invokeInt(VTBL_BUTTON_ARGS_GET_BUTTON, btnRef) >= 0) {
                val cmd = mapSmtcButtonToCommand(btnRef.value)
                if (cmd != null) {
                    commandListener?.invoke(cmd)
                }
            }
        }
        val tokenRef = LongByReference(0L)
        if (ctrl.invokeInt(VTBL_SMTC_ADD_BUTTON_PRESSED, btnHandler.comPointer, tokenRef) >= 0) {
            buttonHandler = btnHandler
            buttonToken = tokenRef.value
        }

        val ctrl2 = smtc2
        if (ctrl2 != null) {
            val posHandler = ComTypedEventHandler(IID_HANDLER_POSITION_CHANGE) { _, argsPtr ->
                if (argsPtr == null) return@ComTypedEventHandler
                val argsCom = ComObject(argsPtr)
                val ticksRef = LongByReference(0L)
                if (argsCom.invokeInt(VTBL_POSITION_ARGS_GET_POSITION, ticksRef) >= 0) {
                    val seconds = (ticksRef.value / TICKS_PER_SECOND).coerceAtLeast(0.0)
                    commandListener?.invoke(SmtcCommand.SeekTo(seconds))
                }
            }
            val posTokenRef = LongByReference(0L)
            if (ctrl2.invokeInt(VTBL_SMTC2_ADD_POSITION_CHANGE, posHandler.comPointer, posTokenRef) >= 0) {
                seekHandler = posHandler
                seekToken = posTokenRef.value
            }
        }
    }

    private fun enableControlsLocked() {
        val ctrl = smtc ?: return
        ctrl.invokeInt(VTBL_SMTC_PUT_IS_ENABLED, 1.toByte())
        ctrl.invokeInt(VTBL_SMTC_PUT_IS_PLAY_ENABLED, 1.toByte())
        ctrl.invokeInt(VTBL_SMTC_PUT_IS_PAUSE_ENABLED, 1.toByte())
        ctrl.invokeInt(VTBL_SMTC_PUT_IS_STOP_ENABLED, 1.toByte())
        ctrl.invokeInt(VTBL_SMTC_PUT_IS_FAST_FORWARD_ENABLED, 1.toByte())
        ctrl.invokeInt(VTBL_SMTC_PUT_IS_REWIND_ENABLED, 1.toByte())
    }

    private fun detachLocked() {
        available.set(false)
        val ctrl = smtc
        if (ctrl != null) {
            if (buttonToken != 0L) {
                runCatching { ctrl.invokeInt(VTBL_SMTC_REMOVE_BUTTON_PRESSED, buttonToken) }
                buttonToken = 0L
            }
            runCatching {
                ctrl.invokeInt(VTBL_SMTC_PUT_PLAYBACK_STATUS, SmtcPlaybackStatus.CLOSED.winrtValue)
                ctrl.invokeInt(VTBL_SMTC_PUT_IS_ENABLED, 0.toByte())
            }
        }
        val ctrl2 = smtc2
        if (ctrl2 != null && seekToken != 0L) {
            runCatching { ctrl2.invokeInt(VTBL_SMTC2_REMOVE_POSITION_CHANGE, seekToken) }
            seekToken = 0L
        }
        buttonHandler = null
        seekHandler = null
        runCatching { timelineProperties?.Release() }
        timelineProperties = null
        runCatching { displayUpdater?.Release() }
        displayUpdater = null
        runCatching { smtc2?.Release() }
        smtc2 = null
        runCatching { smtc?.Release() }
        smtc = null
        attachedHwnd = 0L
        lastMetadata = null
        lastPlaybackState = null
    }

    private fun activateTimelinePropertiesLocked(): ComObject? {
        val lib = ensureCombaseLocked() ?: return null
        val inspectableRef = PointerByReference()
        val hr = withHString(RUNTIME_CLASS_TIMELINE_PROPERTIES) { hClass ->
            lib.RoActivateInstance(hClass, inspectableRef)
        }
        if (hr < 0 || inspectableRef.value == null) return null
        val raw = ComObject(inspectableRef.value)
        val typedRef = PointerByReference()
        val qiHr = raw.queryInterface(IID_TIMELINE_PROPERTIES, typedRef)
        runCatching { raw.Release() }
        return if (qiHr >= 0 && typedRef.value != null) ComObject(typedRef.value) else null
    }

    private fun createStreamReferenceFromUriLocked(uriText: String): Pointer? {
        val lib = ensureCombaseLocked() ?: return null
        val uriFactoryRef = PointerByReference()
        val uriFacHr = withHString(RUNTIME_CLASS_URI) { hClass ->
            lib.RoGetActivationFactory(hClass, Guid.REFIID(IID_URI_FACTORY), uriFactoryRef)
        }
        if (uriFacHr < 0 || uriFactoryRef.value == null) return null

        val streamStaticsRef = PointerByReference()
        val streamStatHr = withHString(RUNTIME_CLASS_STREAM_REF) { hClass ->
            lib.RoGetActivationFactory(hClass, Guid.REFIID(IID_STREAM_REF_STATICS), streamStaticsRef)
        }
        if (streamStatHr < 0 || streamStaticsRef.value == null) {
            runCatching { ComObject(uriFactoryRef.value).Release() }
            return null
        }

        val uriFactory = ComObject(uriFactoryRef.value)
        val streamStatics = ComObject(streamStaticsRef.value)
        var uriCom: ComObject? = null
        try {
            val uriPtrRef = PointerByReference()
            val createUriHr = withHString(uriText) { hUri ->
                uriFactory.invokeInt(VTBL_URI_FACTORY_CREATE_URI, hUri, uriPtrRef)
            }
            if (createUriHr < 0 || uriPtrRef.value == null) return null
            uriCom = ComObject(uriPtrRef.value)

            val streamRefOut = PointerByReference()
            val createStreamHr = streamStatics.invokeInt(VTBL_STREAM_REF_CREATE_FROM_URI, uriPtrRef.value, streamRefOut)
            return if (createStreamHr >= 0) streamRefOut.value else null
        } finally {
            runCatching { uriCom?.Release() }
            runCatching { streamStatics.Release() }
            runCatching { uriFactory.Release() }
        }
    }

    private inline fun <T> withHString(text: String, block: (Pointer?) -> T): T {
        val lib = combase
        if (lib == null || text.isEmpty()) {
            return block(null)
        }
        val ref = PointerByReference()
        val hr = lib.WindowsCreateString(WString(text), text.length, ref)
        val handle = if (hr >= 0) ref.value else null
        return try {
            block(handle)
        } finally {
            if (handle != null) {
                runCatching { lib.WindowsDeleteString(handle) }
            }
        }
    }

    private interface CombaseLibrary : StdCallLibrary {
        fun RoInitialize(initType: Int): Int
        fun RoUninitialize()
        fun RoGetActivationFactory(
            activatableClassId: Pointer?,
            iid: Guid.REFIID,
            factory: PointerByReference,
        ): Int
        fun RoActivateInstance(
            activatableClassId: Pointer?,
            instance: PointerByReference,
        ): Int
        fun WindowsCreateString(
            sourceString: WString,
            length: Int,
            string: PointerByReference,
        ): Int
        fun WindowsDeleteString(string: Pointer?): Int
    }

    private class ComObject(pointer: Pointer) : Unknown(pointer) {
        fun queryInterface(iid: Guid.IID, ppv: PointerByReference): Int {
            val hr: WinNT.HRESULT = QueryInterface(Guid.REFIID(iid), ppv)
            return hr.toInt()
        }

        fun invokeInt(vtableId: Int, vararg args: Any?): Int {
            val fullArgs = Array<Any?>(args.size + 1) { idx ->
                if (idx == 0) pointer else args[idx - 1]
            }
            return _invokeNativeInt(vtableId, fullArgs)
        }
    }

    /**
     * Minimal WinRT COM callback implementing `ITypedEventHandler<TSender, TArgs>` + `IAgileObject`.
     * Strong references to callbacks & native memory are retained for the lifetime of this instance.
     */
    private class ComTypedEventHandler(
        handlerIid: Guid.IID,
        private val onInvoke: (sender: Pointer?, args: Pointer?) -> Unit,
    ) {
        private val refCount = AtomicInteger(1)
        private val targetIidBytes = handlerIid.toByteArray()

        private val queryInterfaceCb = object : QueryInterfaceCallback {
            override fun invoke(thisPtr: Pointer?, riidPtr: Pointer?, ppvOut: PointerByReference?): Int {
                if (ppvOut == null) return E_POINTER
                if (riidPtr == null) {
                    ppvOut.value = null
                    return E_NOINTERFACE
                }
                val queried = riidPtr.getByteArray(0, 16)
                val matches = queried.contentEquals(IID_IUNKNOWN_BYTES) ||
                    queried.contentEquals(IID_IAGILEOBJECT_BYTES) ||
                    queried.contentEquals(targetIidBytes)
                return if (matches) {
                    refCount.incrementAndGet()
                    ppvOut.value = thisPtr
                    S_OK
                } else {
                    ppvOut.value = null
                    E_NOINTERFACE
                }
            }
        }

        private val addRefCb = object : RefCountCallback {
            override fun invoke(thisPtr: Pointer?): Int = refCount.incrementAndGet()
        }

        private val releaseCb = object : RefCountCallback {
            override fun invoke(thisPtr: Pointer?): Int = refCount.decrementAndGet().coerceAtLeast(0)
        }

        private val invokeCb = object : InvokeCallback {
            override fun invoke(thisPtr: Pointer?, sender: Pointer?, args: Pointer?): Int {
                runCatching { onInvoke(sender, args) }
                return S_OK
            }
        }

        private val vtableMem: Memory
        private val objMem: Memory
        val comPointer: Pointer get() = objMem

        init {
            val ptrSize = Native.POINTER_SIZE.toLong()
            vtableMem = Memory(4L * ptrSize)
            vtableMem.setPointer(0L * ptrSize, CallbackReference.getFunctionPointer(queryInterfaceCb))
            vtableMem.setPointer(1L * ptrSize, CallbackReference.getFunctionPointer(addRefCb))
            vtableMem.setPointer(2L * ptrSize, CallbackReference.getFunctionPointer(releaseCb))
            vtableMem.setPointer(3L * ptrSize, CallbackReference.getFunctionPointer(invokeCb))

            objMem = Memory(ptrSize)
            objMem.setPointer(0L, vtableMem)
        }

        private interface QueryInterfaceCallback : StdCallLibrary.StdCallCallback {
            fun invoke(thisPtr: Pointer?, riidPtr: Pointer?, ppvOut: PointerByReference?): Int
        }

        private interface RefCountCallback : StdCallLibrary.StdCallCallback {
            fun invoke(thisPtr: Pointer?): Int
        }

        private interface InvokeCallback : StdCallLibrary.StdCallCallback {
            fun invoke(thisPtr: Pointer?, sender: Pointer?, args: Pointer?): Int
        }
    }

    companion object {
        private const val RO_INIT_MULTITHREADED = 1
        private const val S_OK = 0
        private const val E_NOINTERFACE = 0x80004002.toInt()
        private const val E_POINTER = 0x80004003.toInt()

        private const val TICKS_PER_SECOND = 10_000_000.0
        private const val TIMELINE_THROTTLE_NS = 1_000_000_000L // <=1Hz RPC updates

        private const val MEDIA_PLAYBACK_TYPE_VIDEO = 2

        private const val RUNTIME_CLASS_SMTC = "Windows.Media.SystemMediaTransportControls"
        private const val RUNTIME_CLASS_TIMELINE_PROPERTIES = "Windows.Media.SystemMediaTransportControlsTimelineProperties"
        private const val RUNTIME_CLASS_URI = "Windows.Foundation.Uri"
        private const val RUNTIME_CLASS_STREAM_REF = "Windows.Storage.Streams.RandomAccessStreamReference"

        // Verified against Windows SDK 10.0.26100.0 (windows.media.h / SystemMediaTransportControlsInterop.h)
        private val IID_IUNKNOWN_BYTES = Guid.IID("{00000000-0000-0000-C000-000000000046}").toByteArray()
        private val IID_IAGILEOBJECT_BYTES = Guid.IID("{94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90}").toByteArray()

        private val IID_SMTC_INTEROP = Guid.IID("{DDB0472D-C911-4A1F-86D9-DC3D71A95F5A}")
        private val IID_SMTC = Guid.IID("{99FA3FF4-1742-42A6-902E-087D41F965EC}")
        private val IID_SMTC2 = Guid.IID("{EA98D2F6-7F3C-4AF2-A586-72889808EFB1}")
        private val IID_TIMELINE_PROPERTIES = Guid.IID("{5125316A-C3A2-475B-8507-93534DC88F15}")
        private val IID_URI_FACTORY = Guid.IID("{44A9796F-723E-4FDF-A218-033E75B0C084}")
        private val IID_STREAM_REF_STATICS = Guid.IID("{857309DC-3FBF-4E7D-986F-EF3B1A07A964}")
        private val IID_HANDLER_BUTTON_PRESSED = Guid.IID("{0557E996-7B23-5BAE-AA81-EA0D671143A4}")
        private val IID_HANDLER_POSITION_CHANGE = Guid.IID("{44E34F15-BDC0-50A7-ACE4-39E91FB753F1}")

        // Vtable indices (0-based; IUnknown = 0..2, IInspectable = 3..5)
        private const val VTBL_INTEROP_GET_FOR_WINDOW = 6

        private const val VTBL_SMTC_PUT_PLAYBACK_STATUS = 7
        private const val VTBL_SMTC_GET_DISPLAY_UPDATER = 8
        private const val VTBL_SMTC_PUT_IS_ENABLED = 11
        private const val VTBL_SMTC_PUT_IS_PLAY_ENABLED = 13
        private const val VTBL_SMTC_PUT_IS_STOP_ENABLED = 15
        private const val VTBL_SMTC_PUT_IS_PAUSE_ENABLED = 17
        private const val VTBL_SMTC_PUT_IS_FAST_FORWARD_ENABLED = 21
        private const val VTBL_SMTC_PUT_IS_REWIND_ENABLED = 23
        private const val VTBL_SMTC_PUT_IS_PREVIOUS_ENABLED = 25
        private const val VTBL_SMTC_PUT_IS_NEXT_ENABLED = 27
        private const val VTBL_SMTC_ADD_BUTTON_PRESSED = 32
        private const val VTBL_SMTC_REMOVE_BUTTON_PRESSED = 33

        private const val VTBL_SMTC2_PUT_PLAYBACK_RATE = 11
        private const val VTBL_SMTC2_UPDATE_TIMELINE = 12
        private const val VTBL_SMTC2_ADD_POSITION_CHANGE = 13
        private const val VTBL_SMTC2_REMOVE_POSITION_CHANGE = 14

        private const val VTBL_UPDATER_PUT_TYPE = 7
        private const val VTBL_UPDATER_PUT_THUMBNAIL = 11
        private const val VTBL_UPDATER_GET_VIDEO_PROPERTIES = 13
        private const val VTBL_UPDATER_CLEAR_ALL = 16
        private const val VTBL_UPDATER_UPDATE = 17

        private const val VTBL_VIDEO_PROPS_PUT_TITLE = 7
        private const val VTBL_VIDEO_PROPS_PUT_SUBTITLE = 9

        private const val VTBL_TIMELINE_PUT_START_TIME = 7
        private const val VTBL_TIMELINE_PUT_END_TIME = 9
        private const val VTBL_TIMELINE_PUT_MIN_SEEK_TIME = 11
        private const val VTBL_TIMELINE_PUT_MAX_SEEK_TIME = 13
        private const val VTBL_TIMELINE_PUT_POSITION = 15

        private const val VTBL_BUTTON_ARGS_GET_BUTTON = 6
        private const val VTBL_POSITION_ARGS_GET_POSITION = 6

        private const val VTBL_URI_FACTORY_CREATE_URI = 6
        private const val VTBL_STREAM_REF_CREATE_FROM_URI = 7

        internal fun mapSmtcButtonToCommand(buttonValue: Int): SmtcCommand? = when (buttonValue) {
            0 -> SmtcCommand.Play
            1 -> SmtcCommand.Pause
            2 -> SmtcCommand.Stop
            4 -> SmtcCommand.FastForward
            5 -> SmtcCommand.Rewind
            6 -> SmtcCommand.Next
            7 -> SmtcCommand.Previous
            else -> null
        }
    }
}
