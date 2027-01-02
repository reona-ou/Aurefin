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
                    JellyfinErrorContext.LOGIN -> JellyfinI18n.pick("用户名或密码错误", "Invalid username or password", "ユーザー名またはパスワードが正しくありません")
                    else -> JellyfinI18n.pick("登录状态已过期，请重新登录", "Session expired. Please sign in again.", "セッションの有効期限が切れました。再度サインインしてください。")
                }
                403 -> JellyfinI18n.pick("账号无权限或同时登录会话数已达上限", "Access denied or active session limit reached", "権限がないか、同時セッション数の上限に達しています")
                404 -> when (context) {
                    JellyfinErrorContext.QUICK_CONNECT -> JellyfinI18n.pick("服务器未开启 Quick Connect 或路径异常", "Quick Connect is disabled or server path is invalid", "Quick Connect が無効か、サーバーパスが正しくありません")
                    else -> JellyfinI18n.pick("服务器路径异常，请检查地址是否正确", "Invalid server path. Please check the URL.", "サーバーパスが見つかりません。URL を確認してください。")
                }
                in 500..599 -> JellyfinI18n.pick("服务器内部错误（HTTP $status），请稍后重试", "Server error (HTTP $status). Please try again later.", "サーバー内部エラー (HTTP $status)。しばらくしてから再試行してください。")
                else -> JellyfinI18n.pick("服务器返回异常（HTTP $status）", "Unexpected server response (HTTP $status)", "サーバーから異常な応答が返りました (HTTP $status)")
            }
        }

        if (isUnauthorizedError(error)) {
            return when (context) {
                JellyfinErrorContext.LOGIN -> JellyfinI18n.pick("用户名或密码错误", "Invalid username or password", "ユーザー名またはパスワードが正しくありません")
                else -> JellyfinI18n.pick("登录状态已过期，请重新登录", "Session expired. Please sign in again.", "セッションの有効期限が切れました。再度サインインしてください。")
            }
        }

        var cur = error
        while (cur != null) {
            val name = cur.javaClass.simpleName
            if (cur is SocketTimeoutException ||
                cur is TimeoutCancellationException ||
                name.contains("Timeout", ignoreCase = true)
            ) {
                return JellyfinI18n.pick("连接服务器超时，请检查服务器地址与网络", "Connection timed out. Please check the server URL and network.", "サーバーへの接続がタイムアウトしました。URL とネットワークを確認してください。")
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
                return JellyfinI18n.pick("无法连接到服务器，请检查地址与网络连接", "Unable to reach the server. Please check the URL and connection.", "サーバーに接続できません。URL とネットワーク接続を確認してください。")
            }
            cur = cur.cause
        }

        cur = error
        while (cur != null) {
            if (cur is ApiClientException) {
                return when (context) {
                    JellyfinErrorContext.QUICK_CONNECT -> JellyfinI18n.pick("Quick Connect 请求失败，请确认服务器已开启该功能", "Quick Connect failed. Make sure it is enabled on the server.", "Quick Connect に失敗しました。サーバーで有効になっているか確認してください。")
                    else -> JellyfinI18n.pick("服务器响应异常，请检查服务器地址与网络", "Invalid server response. Please check the URL and network.", "サーバーの応答が不正です。URL とネットワークを確認してください。")
                }
            }
            cur = cur.cause
        }

        val fallback = error?.message?.trim().orEmpty()
        return if (fallback.isNotEmpty()) {
            fallback
        } else {
            when (context) {
                JellyfinErrorContext.LOGIN -> JellyfinI18n.pick("用户名或密码错误", "Invalid username or password", "ユーザー名またはパスワードが正しくありません")
                JellyfinErrorContext.SERVER_CONNECT -> JellyfinI18n.pick("请检查服务器地址与网络", "Please check the server URL and network", "サーバー URL とネットワークを確認してください")
                JellyfinErrorContext.QUICK_CONNECT -> JellyfinI18n.pick("服务器未开启 Quick Connect", "Quick Connect is not enabled on this server", "このサーバーでは Quick Connect が無効です")
                JellyfinErrorContext.GENERAL -> JellyfinI18n.pick("请检查网络连接", "Please check your network connection", "ネットワーク接続を確認してください")
            }
        }
    }

    private val HTTP_STATUS_REGEX = Regex("""\b(401|403|404|408|429|5\d{2})\b""")
}
