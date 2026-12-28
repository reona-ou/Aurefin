package dev.aurefin.core.jellyfin

import kotlinx.coroutines.TimeoutCancellationException
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import java.io.IOException
import java.net.SocketTimeoutException

enum class JellyfinErrorContext {
    GENERAL,
    LOGIN,
    SERVER_CONNECT,
    QUICK_CONNECT,
}

object JellyfinErrorMapper {

    fun httpStatusCode(error: Throwable?): Int? {
        var cur = error
        while (cur != null) {
            if (cur is InvalidStatusException) {
                return cur.status
            }
            val msg = cur.message.orEmpty()
            HTTP_STATUS_REGEX.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            cur = cur.cause
        }
        return null
    }

    fun isUnauthorizedError(error: Throwable?): Boolean {
        if (httpStatusCode(error) == 401) return true
        var cur = error
        while (cur != null) {
            val msg = cur.message.orEmpty()
            if (msg.contains("Unauthorized", ignoreCase = true)) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    fun toUserMessage(
        error: Throwable?,
        context: JellyfinErrorContext = JellyfinErrorContext.GENERAL,
    ): String {
        val status = httpStatusCode(error)
        if (status != null) {
            return when (status) {
                401 -> when (context) {
                    JellyfinErrorContext.LOGIN -> "用户名或密码错误"
                    else -> "登录状态已过期，请重新登录"
                }
                403 -> "账号无权限或同时登录会话数已达上限"
                404 -> when (context) {
                    JellyfinErrorContext.QUICK_CONNECT -> "服务器未开启 Quick Connect 或路径异常"
                    else -> "服务器路径异常，请检查地址是否正确"
                }
                in 500..599 -> "服务器内部错误（HTTP $status），请稍后重试"
                else -> "服务器返回异常（HTTP $status）"
            }
        }

        if (isUnauthorizedError(error)) {
            return when (context) {
                JellyfinErrorContext.LOGIN -> "用户名或密码错误"
                else -> "登录状态已过期，请重新登录"
            }
        }

        var cur = error
        while (cur != null) {
            val name = cur.javaClass.simpleName
            if (cur is SocketTimeoutException ||
                cur is TimeoutCancellationException ||
                name.contains("Timeout", ignoreCase = true)
            ) {
                return "连接服务器超时，请检查服务器地址与网络"
            }
            cur = cur.cause
        }

        cur = error
        while (cur != null) {
            val name = cur.javaClass.simpleName
            if (cur is IOException ||
                name.contains("Connect", ignoreCase = true) ||
                name.contains("Unresolved", ignoreCase = true) ||
                name.contains("Socket", ignoreCase = true) ||
                name.contains("NoRoute", ignoreCase = true) ||
                name.contains("Network", ignoreCase = true) ||
                name.contains("SSL", ignoreCase = true)
            ) {
                return "无法连接到服务器，请检查地址与网络连接"
            }
            cur = cur.cause
        }

        cur = error
        while (cur != null) {
            if (cur is ApiClientException) {
                return when (context) {
                    JellyfinErrorContext.QUICK_CONNECT -> "Quick Connect 请求失败，请确认服务器已开启该功能"
                    else -> "服务器响应异常，请检查服务器地址与网络"
                }
            }
            cur = cur.cause
        }

        val fallback = error?.message?.trim().orEmpty()
        return if (fallback.isNotEmpty()) {
            fallback
        } else {
            when (context) {
                JellyfinErrorContext.LOGIN -> "用户名或密码错误"
                JellyfinErrorContext.SERVER_CONNECT -> "请检查服务器地址与网络"
                JellyfinErrorContext.QUICK_CONNECT -> "服务器未开启 Quick Connect"
                JellyfinErrorContext.GENERAL -> "请检查网络连接"
            }
        }
    }

    private val HTTP_STATUS_REGEX = Regex("""\b(401|403|404|408|429|5\d{2})\b""")
}
