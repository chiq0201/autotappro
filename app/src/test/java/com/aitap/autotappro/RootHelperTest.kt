package com.aitap.autotappro.channel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Root 备用执行的判定逻辑回归测试（纯 JVM）。
 * 注意：真实 su 进程启动 / 超时 / 备用形式执行链路需 Root 真机验证，本轮无该环境，记 NOT TESTED。
 */
class RootHelperTest {

    @Test
    fun `usage 输出识别为命令形式不兼容`() {
        assertTrue(RootHelper.looksLikeFormIncompatible("usage: su [-c] cmd", ""))
    }

    @Test
    fun `invalid option 识别为命令形式不兼容`() {
        assertTrue(RootHelper.looksLikeFormIncompatible("", "su: invalid option -- 'c'"))
    }

    @Test
    fun `授权拒绝不属于形式不兼容`() {
        assertFalse(RootHelper.looksLikeFormIncompatible("Permission denied", ""))
    }

    @Test
    fun `空输出不算形式不兼容`() {
        assertFalse(RootHelper.looksLikeFormIncompatible("", ""))
    }
}
