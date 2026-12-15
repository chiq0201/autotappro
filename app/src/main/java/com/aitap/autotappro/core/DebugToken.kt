package com.aitap.autotappro.core

import android.content.Context
import android.util.Base64
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 调试凭据保管（仅 debug 构建的调试接收器使用）。
 *
 * 设计约束：
 * - 调试口令为安装时随机生成，存应用私有目录，**不硬编码**进 Kotlin 源码 / BuildConfig / APK；
 * - 凭据不写入 Logcat、普通运行日志或异常信息，任何接口都不回显明文；
 * - 仅允许通过已授权的 ADB 调试环境（debuggable 包经 `run-as`）读取私有目录取得；
 * - release 构建不注册调试接收器，本类在 release 包内不可达。
 */
object DebugToken {

    private const val FILE_NAME = "debug_token.bin"
    private const val TOKEN_BYTES = 32

    @Volatile
    private var cached: String? = null

    /**
     * 返回当前调试凭据（Base64）。文件不存在时生成随机凭据并落盘到私有目录。
     * 仅供已授权 ADB 读取，禁止把返回值写入日志或 Toast。
     */
    fun getToken(context: Context): String {
        cached?.let { return it }
        val file = File(context.filesDir, FILE_NAME)
        val existing = runCatching {
            if (file.exists()) file.readText().trim() else ""
        }.getOrDefault("")
        val token = if (existing.isNotEmpty()) {
            existing
        } else {
            val raw = ByteArray(TOKEN_BYTES)
            SecureRandom().nextBytes(raw)
            Base64.encodeToString(raw, Base64.NO_WRAP).also { encoded ->
                runCatching { file.writeText(encoded) }
            }
        }
        cached = token
        return token
    }

    /**
     * 常量时间比对提供的口令与本地凭据。
     * 入参为空、读取异常或长度不符一律返回 false；不记录凭据内容。
     */
    fun matches(context: Context, provided: String?): Boolean {
        if (provided.isNullOrEmpty()) return false
        val expected = runCatching { getToken(context) }.getOrNull() ?: return false
        return constantTimeEquals(provided, expected)
    }

    /**
     * 纯字符串常量时间比对（不依赖 Android Framework，供单元测试覆盖三态）。
     * 任一为 null 或内容不符返回 false；不输出、不记录凭据。
     */
    internal fun constantTimeEquals(provided: String?, expected: String?): Boolean {
        if (provided == null || expected == null) return false
        val a = provided.toByteArray(Charsets.UTF_8)
        val b = expected.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(a, b)
    }
}
