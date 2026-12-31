package dev.aurefin.core.player

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.lang.ref.Reference

/**
 * Helper for invoking libmpv's named `osd-overlay` command via `mpv_command_node_async`.
 *
 * Uses explicit UTF-8 null-terminated native buffers and [Reference.reachabilityFence] so
 * Generational ZGC cannot reclaim backing [Memory] allocations while C is copying the node tree.
 */
internal object MpvAssOverlayHelper {
    fun sendOverlayAsync(
        mpv: LibMpvLibrary,
        handle: Pointer,
        id: Int,
        assData: String?,
        resX: Int = 1920,
        resY: Int = 1080,
        zOrder: Int = 10,
    ): Int {
        val entries = LinkedHashMap<String, Any>(7)
        entries["name"] = "osd-overlay"
        entries["id"] = id.toLong()
        if (assData != null) {
            entries["format"] = "ass-events"
            entries["data"] = assData
            entries["res_x"] = resX.coerceAtLeast(320).toLong()
            entries["res_y"] = resY.coerceAtLeast(240).toLong()
            entries["z"] = zOrder.toLong()
        } else {
            entries["format"] = "none"
            entries["data"] = ""
        }

        val pinnedStrings = ArrayList<Memory>(entries.size * 2)
        fun utf8(text: String): Memory {
            val bytes = text.toByteArray(Charsets.UTF_8)
            return Memory((bytes.size + 1).toLong()).apply {
                if (bytes.isNotEmpty()) {
                    write(0, bytes, 0, bytes.size)
                }
                setByte(bytes.size.toLong(), 0)
                pinnedStrings.add(this)
            }
        }

        val count = entries.size
        @Suppress("UNCHECKED_CAST")
        val values = MpvNode().toArray(count) as Array<MpvNode>
        val keyPtrs = Memory(Native.POINTER_SIZE.toLong() * count)

        var idx = 0
        for ((key, value) in entries) {
            keyPtrs.setPointer(idx.toLong() * Native.POINTER_SIZE, utf8(key))
            val node = values[idx]
            when (value) {
                is String -> {
                    node.format = MpvConstants.MPV_FORMAT_STRING
                    node.u.setType(Pointer::class.java)
                    node.u.ptr = utf8(value)
                }
                is Long -> {
                    node.format = MpvConstants.MPV_FORMAT_INT64
                    node.u.setType(Long::class.javaPrimitiveType)
                    node.u.int64 = value
                }
            }
            node.write()
            idx++
        }

        val list = MpvNodeList().apply {
            num = count
            this.values = values[0].pointer
            this.keys = keyPtrs
            write()
        }
        val root = MpvNode().apply {
            format = MpvConstants.MPV_FORMAT_NODE_MAP
            u.setType(Pointer::class.java)
            u.ptr = list.pointer
            write()
        }

        return try {
            mpv.mpv_command_node_async(handle, 0L, root)
        } finally {
            Reference.reachabilityFence(pinnedStrings)
            Reference.reachabilityFence(keyPtrs)
            Reference.reachabilityFence(values)
            Reference.reachabilityFence(list)
            Reference.reachabilityFence(root)
        }
    }
}
