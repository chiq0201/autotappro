package com.aitap.autotappro

import com.aitap.autotappro.model.ClickPoint
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 点位默认值与偏移优先级回归测试（纯 JVM，不依赖 Android Framework）。
 */
class ClickPointTest {

    @Test
    fun `新建点位默认重复次数为 1`() {
        val point = ClickPoint(id = 1)
        assertEquals(1, point.repeatCount)
    }

    @Test
    fun `单点偏移优先于全局偏移`() {
        assertEquals(5, ClickPoint.resolveOffset(pointOffset = 5, globalOffset = 9))
    }

    @Test
    fun `单点偏移为 0 时回退全局偏移`() {
        assertEquals(9, ClickPoint.resolveOffset(pointOffset = 0, globalOffset = 9))
    }

    @Test
    fun `两者都为 0 时偏移为 0 且不随机`() {
        assertEquals(0, ClickPoint.resolveOffset(pointOffset = 0, globalOffset = 0))
    }

    @Test
    fun `负的单点偏移按回退全局处理`() {
        assertEquals(9, ClickPoint.resolveOffset(pointOffset = -3, globalOffset = 9))
    }
}
