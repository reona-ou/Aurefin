package dev.aurefin.core.player

import com.sun.jna.Library
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.Union
import com.sun.jna.ptr.DoubleByReference
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference

/**
 * Minimal libmpv C API surface (core client) mapped via JNA.
 * Works identically on Windows x64 and Windows ARM64 across JDK 21 and JDK 25.
 */
interface LibMpvLibrary : Library {
    fun mpv_client_api_version(): Long
    fun mpv_error_string(error: Int): String

    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)

    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_async(
        ctx: Pointer,
        replyUserdata: Long,
        name: String,
        format: Int,
        data: Pointer,
    ): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int

    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_command_async(ctx: Pointer, replyUserdata: Long, args: Array<String?>): Int
    fun mpv_command_node_async(ctx: Pointer, replyUserdata: Long, args: MpvNode): Int
    fun mpv_command_string(ctx: Pointer, args: String): Int

    fun mpv_observe_property(ctx: Pointer, replyUserdata: Long, name: String, format: Int): Int
    fun mpv_unobserve_property(ctx: Pointer, registeredReplyUserdata: Long): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): MpvEvent?
    fun mpv_wakeup(ctx: Pointer)
    fun mpv_free(data: Pointer)

    fun mpv_request_log_messages(ctx: Pointer, minLevel: String): Int
}

/**
 * libmpv format and event constants matching mpv/client.h (API 2.x).
 */
object MpvConstants {
    // mpv_format
    const val MPV_FORMAT_NONE = 0
    const val MPV_FORMAT_STRING = 1
    const val MPV_FORMAT_OSD_STRING = 2
    const val MPV_FORMAT_FLAG = 3
    const val MPV_FORMAT_INT64 = 4
    const val MPV_FORMAT_DOUBLE = 5
    const val MPV_FORMAT_NODE_ARRAY = 7
    const val MPV_FORMAT_NODE_MAP = 8

    // mpv_event_id
    const val MPV_EVENT_NONE = 0
    const val MPV_EVENT_SHUTDOWN = 1
    const val MPV_EVENT_LOG_MESSAGE = 2
    const val MPV_EVENT_GET_PROPERTY_REPLY = 3
    const val MPV_EVENT_SET_PROPERTY_REPLY = 4
    const val MPV_EVENT_COMMAND_REPLY = 5
    const val MPV_EVENT_START_FILE = 6
    const val MPV_EVENT_END_FILE = 7
    const val MPV_EVENT_FILE_LOADED = 8
    const val MPV_EVENT_IDLE = 11
    const val MPV_EVENT_VIDEO_RECONFIG = 17
    const val MPV_EVENT_AUDIO_RECONFIG = 18
    const val MPV_EVENT_SEEK = 20
    const val MPV_EVENT_PLAYBACK_RESTART = 21
    const val MPV_EVENT_PROPERTY_CHANGE = 22

    // mpv_error
    const val MPV_ERROR_LOADING_FAILED = -13

    // mpv_end_file_reason
    const val MPV_END_FILE_REASON_EOF = 0
    const val MPV_END_FILE_REASON_STOP = 2
    const val MPV_END_FILE_REASON_QUIT = 3
    const val MPV_END_FILE_REASON_ERROR = 4
    const val MPV_END_FILE_REASON_REDIRECT = 5

    fun endFileReasonName(reason: Int): String = when (reason) {
        MPV_END_FILE_REASON_EOF -> "eof"
        MPV_END_FILE_REASON_STOP -> "stop"
        MPV_END_FILE_REASON_QUIT -> "quit"
        MPV_END_FILE_REASON_ERROR -> "error"
        MPV_END_FILE_REASON_REDIRECT -> "redirect"
        else -> "unknown($reason)"
    }
}

@Structure.FieldOrder("event_id", "error", "reply_userdata", "data")
open class MpvEvent : Structure() {
    @JvmField var event_id: Int = 0
    @JvmField var error: Int = 0
    @JvmField var reply_userdata: Long = 0L
    @JvmField var data: Pointer? = null
}

@Structure.FieldOrder("u", "format")
open class MpvNode : Structure() {
    open class ValueUnion : Union() {
        @JvmField var ptr: Pointer? = null
        @JvmField var flag: Int = 0
        @JvmField var int64: Long = 0L
        @JvmField var doubleValue: Double = 0.0
    }

    @JvmField var u: ValueUnion = ValueUnion()
    @JvmField var format: Int = 0
}

@Structure.FieldOrder("num", "values", "keys")
open class MpvNodeList : Structure() {
    @JvmField var num: Int = 0
    @JvmField var values: Pointer? = null // MpvNode*
    @JvmField var keys: Pointer? = null   // char**
}

@Structure.FieldOrder("name", "format", "data")
open class MpvEventProperty(p: Pointer? = null) : Structure(p) {
    @JvmField var name: String? = null
    @JvmField var format: Int = 0
    @JvmField var data: Pointer? = null

    init {
        if (p != null) {
            read()
        }
    }

    fun readStringValue(): String? {
        val ptr = data ?: return null
        if (format != MpvConstants.MPV_FORMAT_STRING && format != MpvConstants.MPV_FORMAT_OSD_STRING) {
            return null
        }
        val charPtr = ptr.getPointer(0) ?: return null
        return charPtr.getString(0, "UTF-8")
    }

    fun readFlagValue(): Boolean? {
        val ptr = data ?: return null
        if (format != MpvConstants.MPV_FORMAT_FLAG) return null
        return ptr.getInt(0) != 0
    }

    fun readInt64Value(): Long? {
        val ptr = data ?: return null
        if (format != MpvConstants.MPV_FORMAT_INT64) return null
        return ptr.getLong(0)
    }

    fun readDoubleValue(): Double? {
        val ptr = data ?: return null
        if (format != MpvConstants.MPV_FORMAT_DOUBLE) return null
        return ptr.getDouble(0)
    }
}

@Structure.FieldOrder("reason", "error", "playlist_entry_id", "playlist_insert_id", "playlist_insert_num_entries")
open class MpvEventEndFile(p: Pointer? = null) : Structure(p) {
    @JvmField var reason: Int = 0
    @JvmField var error: Int = 0
    @JvmField var playlist_entry_id: Long = 0L
    @JvmField var playlist_insert_id: Long = 0L
    @JvmField var playlist_insert_num_entries: Int = 0

    init {
        if (p != null) {
            read()
        }
    }
}

@Structure.FieldOrder("prefix", "level", "text", "log_level")
open class MpvEventLogMessage(p: Pointer? = null) : Structure(p) {
    @JvmField var prefix: String? = null
    @JvmField var level: String? = null
    @JvmField var text: String? = null
    @JvmField var log_level: Int = 0

    init {
        if (p != null) {
            read()
        }
    }
}

internal fun LibMpvLibrary.getStringPropertyAndFree(ctx: Pointer, name: String): String? {
    val ptr = mpv_get_property_string(ctx, name) ?: return null
    return try {
        ptr.getString(0, "UTF-8")
    } finally {
        mpv_free(ptr)
    }
}

internal fun LibMpvLibrary.getDoubleProperty(ctx: Pointer, name: String): Double? {
    val ref = DoubleByReference()
    val rc = mpv_get_property(ctx, name, MpvConstants.MPV_FORMAT_DOUBLE, ref.pointer)
    return if (rc >= 0) ref.value else null
}

internal fun LibMpvLibrary.getLongProperty(ctx: Pointer, name: String): Long? {
    val ref = LongByReference()
    val rc = mpv_get_property(ctx, name, MpvConstants.MPV_FORMAT_INT64, ref.pointer)
    return if (rc >= 0) ref.value else null
}

internal fun LibMpvLibrary.getFlagProperty(ctx: Pointer, name: String): Boolean? {
    val ref = IntByReference()
    val rc = mpv_get_property(ctx, name, MpvConstants.MPV_FORMAT_FLAG, ref.pointer)
    return if (rc >= 0) ref.value != 0 else null
}
