package com.aitap.autotappro.channel

import com.aitap.autotappro.core.L
import com.aitap.autotappro.model.ChannelKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Root 回放通道：通过 `su` 执行 shell `input` 命令。
 *
 * - 点击：`input tap x y`（短按，不按住）；
 * - 长按：同一起终点 `input swipe x y x y dur` 按住 dur 毫秒；
 * - 滑动：`input swipe x1 y1 x2 y2 dur`；
 * - Home/Back：`input keyevent KEYCODE_HOME / KEYCODE_BACK`。
 *
 * 执行骨架复用 [RootHelper.runSuCommand]：读 exitCode/stdout/stderr，超时强杀。
 * 失败一律返回带退出码与 stderr 摘要的 [GestureOutcome.Failed]，由上层回执，禁止静默吞掉。
 *
 * 注意：模拟器 toybox su 通常不支持 `-c`，本通道的实际 input 执行需在真机验证；
 * 模拟器仅能验证探测与选择逻辑。若某设备/ROM 不支持对应 input 子命令，
 * 命令非零退出会如实返回失败，不伪装成功。
 */
class RootShellChannel : GestureChannel {

    override val kind: ChannelKind = ChannelKind.ROOT

    private companion object {
        /** 按下到抬起时长下限（ms），低于此值按点击处理。 */
        const val TOUCH_MIN_MS = 10L
        /** 按下到抬起时长上限（ms），避免异常值造成长时间阻塞。 */
        const val TOUCH_MAX_MS = 5_000L
        /** 达到该时长即视为长按（ms）。 */
        const val LONG_PRESS_MIN_MS = 300L
        const val SWIPE_MIN_MS = 1L
        const val SWIPE_MAX_MS = 5_000L
    }

    private suspend fun exec(command: String): GestureOutcome = withContext(Dispatchers.IO) {
        val result = RootHelper.runSuCommand(command)
        if (result == null) {
            L.w("TapRoot", "Root 命令启动失败/超时: $command")
            return@withContext GestureOutcome.Failed("su 进程启动失败或执行超时: $command")
        }
        L.i("TapRoot", "Root 命令 exit=${result.exitCode} form=${result.form} " +
            "stdout='${result.stdout.trim()}' stderr='${result.stderr.trim()}' cmd=$command")
        if (result.exitCode == 0) {
            GestureOutcome.Completed
        } else {
            val detail = (result.stderr.trim().ifEmpty { result.stdout.trim() }).take(120)
            GestureOutcome.Failed("Root 命令失败 exit=${result.exitCode} $detail".trim())
        }
    }

    override suspend fun tap(x: Int, y: Int, durationMs: Long): GestureOutcome {
        val dur = durationMs.coerceIn(TOUCH_MIN_MS, TOUCH_MAX_MS)
        return if (dur >= LONG_PRESS_MIN_MS) {
            // 长按：同一起终点滑动并保持 dur 毫秒，模拟按住不抬起。
            exec("input swipe $x $y $x $y $dur")
        } else {
            exec("input tap $x $y")
        }
    }

    override suspend fun swipe(
        sx: Int, sy: Int, ex: Int, ey: Int, durationMs: Long
    ): GestureOutcome {
        val dur = durationMs.coerceIn(SWIPE_MIN_MS, SWIPE_MAX_MS)
        return exec("input swipe $sx $sy $ex $ey $dur")
    }

    override suspend fun goHome(): GestureOutcome =
        exec("input keyevent KEYCODE_HOME")

    override suspend fun goBack(): GestureOutcome =
        exec("input keyevent KEYCODE_BACK")
}
