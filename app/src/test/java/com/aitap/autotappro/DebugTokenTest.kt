package com.aitap.autotappro.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 调试凭据授权比对的纯 JVM 回归测试。
 * 覆盖：缺失口令拒绝、错误口令拒绝、正确口令通过、长度不符拒绝。
 *
 * 注意：真实广播入口的授权拦截（未授权广播不得改变点位 / 运行 / 录制状态）
 * 以及「日志不输出 Token」属于 Android Framework / 真机行为，纯 JVM 无法验证，
 * 需通过 Instrumentation 测试或可重复的 ADB 真机脚本核验，记 NOT TESTED。
 */
class DebugTokenTest {

    @Test
    fun `缺失口令 null 拒绝`() {
        assertFalse(DebugToken.constantTimeEquals(null, "expected-token"))
    }

    @Test
    fun `空口令拒绝`() {
        assertFalse(DebugToken.constantTimeEquals("", "expected-token"))
    }

    @Test
    fun `错误口令拒绝`() {
        assertFalse(DebugToken.constantTimeEquals("wrong-token", "expected-token"))
    }

    @Test
    fun `长度不符拒绝`() {
        assertFalse(DebugToken.constantTimeEquals("expected", "expected-token"))
    }

    @Test
    fun `正确口令通过`() {
        assertTrue(DebugToken.constantTimeEquals("expected-token", "expected-token"))
    }

    @Test
    fun `期望为 null 拒绝`() {
        assertFalse(DebugToken.constantTimeEquals("any", null))
    }
}
