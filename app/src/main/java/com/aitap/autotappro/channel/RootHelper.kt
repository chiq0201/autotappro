package com.aitap.autotappro.channel

import android.content.Context
import android.provider.Settings
import com.aitap.autotappro.core.L
import com.aitap.autotappro.service.TapAccessibilityService
import java.util.concurrent.TimeUnit

/**
 * Root 辅助工具：Root 通道的命令执行骨架与探测。
 *
 *  - `su id` 探测是否真 Root（退出码 0 且输出含 uid=0）；
 *  - 可选：在已 Root 时把本服务写入系统无障碍启用列表并打开总开关（读-合并-写，不覆盖其他服务）；
 *  - [RootShellChannel] 复用本类执行 `input tap/swipe/keyevent` 回放命令。
 *
 * 命令执行分三类识别：进程无法启动、执行超时、非零退出码。
 * 主形式 `su -c <cmd>` 启动成功但因命令形式不兼容而失败时，才兜底 `su 0 <cmd>`；
 * 普通业务命令失败不盲目重复执行，避免二次操作。stdout/stderr 并发排空，超时强制终止。
 */
object RootHelper {

    private const val SU_TIMEOUT_MS = 15_000L
    private const val FORM_PRIMARY = "su -c"
    private const val FORM_FALLBACK = "su 0"

    data class SuResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        /** 实际使用的 Root 调用形式（[FORM_PRIMARY] / [FORM_FALLBACK]）。 */
        val form: String,
        val timedOut: Boolean = false,
        val startFailed: Boolean = false
    )

    private const val TAG = "TapRoot"

    /** 探测是否可用真 Root：退出码 0 且输出明确含 uid=0，避免被空壳 su / 授权弹窗蒙蔽。 */
    fun isRootAvailable(): Boolean {
        val result = runSuCommand("id")
        if (result == null) {
            L.w(TAG, "Root 探测：su 进程启动失败或超时")
            return false
        }
        val combined = (result.stdout + result.stderr).trim()
        val ok = result.exitCode == 0 && Regex("uid=0\\b").containsMatchIn(combined)
        L.i(TAG, "Root 探测 id exit=${result.exitCode} form=${result.form} " +
            "stdout='${result.stdout.trim()}' stderr='${result.stderr.trim()}' -> root=$ok")
        return ok
    }

    /**
     * Root 辅助：把本无障碍服务写入系统启用列表并打开总开关。
     * 成功返回 true；未 Root / 命令失败返回 false，由 UI 提示手动开启。
     */
    fun enableAccessibilityViaRoot(context: Context): Boolean {
        if (!isRootAvailable()) return false
        val component = TapAccessibilityService.selfComponentName(context)

        val current = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val merged = (current.split(':').map { it.trim() }.filter { it.isNotEmpty() } + component)
            .distinctBy { it.lowercase() }
            .joinToString(":")

        val putServices = runSuCommand("settings put secure enabled_accessibility_services $merged")
        if (putServices == null || putServices.exitCode != 0) return false

        val putEnabled = runSuCommand("settings put secure accessibility_enabled 1")
        if (putEnabled == null || putEnabled.exitCode != 0) return false

        return TapAccessibilityService.isEnabledBySystem(context)
    }

    /**
     * 执行 Root 命令。返回 null 表示进程启动失败或执行超时；其余情况返回带退出码与调用形式的结果。
     */
    internal fun runSuCommand(command: String): SuResult? {
        val primary = runVariant("su", listOf("-c", command), FORM_PRIMARY)
        when (primary) {
            is VariantResult.Ok -> {
                // 非零退出：仅在疑似命令形式不兼容时才转备用，避免对业务命令盲目重复执行。
                if (primary.exitCode == 0 || !looksLikeFormIncompatible(primary.stderr, primary.stdout)) {
                    return primary.toSuResult()
                }
                L.w(TAG, "主形式 $FORM_PRIMARY 形式不兼容，转备用 $FORM_FALLBACK: $command")
            }
            is VariantResult.Timeout -> {
                // 超时：强杀后直接返回，不重试备用，避免重复下发操作。
                return null
            }
            is VariantResult.StartFailed -> {
                // 主形式进程起不来，转备用形式再试。
            }
        }

        val fallback = runVariant("su", listOf("0", command), FORM_FALLBACK)
        return when (fallback) {
            is VariantResult.Ok -> fallback.toSuResult()
            is VariantResult.Timeout, is VariantResult.StartFailed -> null
        }
    }

    /** 判断非零退出是否由 su 命令行形式不兼容引起（而非授权拒绝 / 业务命令自身失败）。 */
    internal fun looksLikeFormIncompatible(stderr: String, stdout: String): Boolean {
        val text = (stderr + " " + stdout).lowercase()
        return text.contains("usage:") ||
            text.contains("invalid option") ||
            text.contains("illegal option") ||
            text.contains("unrecognized option") ||
            text.contains("su: invalid")
    }

    private sealed class VariantResult {
        data class Ok(
            val exitCode: Int,
            val stdout: String,
            val stderr: String,
            val form: String
        ) : VariantResult()

        data class Timeout(val form: String) : VariantResult()
        data class StartFailed(val form: String) : VariantResult()
    }

    private fun VariantResult.Ok.toSuResult() =
        SuResult(exitCode = exitCode, stdout = stdout, stderr = stderr, form = form)

    private fun runVariant(program: String, args: List<String>, form: String): VariantResult {
        val process = runCatching {
            ProcessBuilder(program, *args.toTypedArray()).start()
        }.getOrNull() ?: return VariantResult.StartFailed(form)

        // 并发排空 stdout/stderr，避免输出填满管道缓冲区导致子进程阻塞、waitFor 卡死。
        var stdout = ""
        var stderr = ""
        val outReader = Thread {
            stdout = runCatching { process.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
        }.apply { isDaemon = true }
        val errReader = Thread {
            stderr = runCatching { process.errorStream.bufferedReader().use { it.readText() } }.getOrDefault("")
        }.apply { isDaemon = true }
        outReader.start()
        errReader.start()

        val finished = runCatching {
            process.waitFor(SU_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!finished) {
            process.destroyForcibly()
            return VariantResult.Timeout(form)
        }
        outReader.join(1_000)
        errReader.join(1_000)

        return VariantResult.Ok(process.exitValue(), stdout, stderr, form)
    }
}
