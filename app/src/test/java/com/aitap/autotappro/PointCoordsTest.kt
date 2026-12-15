package com.aitap.autotappro.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 点位朝向换算回归测试（纯 JVM，不依赖 Android Framework）。
 * 覆盖：旧配置原值读取、竖↔横换算方向、往返还原、同朝向不换算、超界比例归一化钳制。
 */
class PointCoordsTest {

    private fun point(
        orientation: String, srcW: Int, srcH: Int,
        x1: Float, y1: Float, x2: Float = x1, y2: Float = y1
    ) = ClickPoint(
        id = 1, type = PointActionType.CLICK,
        x1 = x1, y1 = y1, x2 = x2, y2 = y2,
        orientation = orientation, srcW = srcW, srcH = srcH
    )

    @Test
    fun `旧配置无朝向标识与源尺寸时按原值返回不换算`() {
        val p = point(orientation = "", srcW = 0, srcH = 0, x1 = 320f, y1 = 640f)
        val (x, y) = PointCoords.resolveStart(p, 1080, 2352)
        assertEquals(320f, x, 0.001f)
        assertEquals(640f, y, 0.001f)
    }

    @Test
    fun `竖屏点换算到横屏坐标方向正确`() {
        // 竖屏源 1080x2352，点 (540,1000)；横屏当前 2352x1080。
        val p = point(PointCoords.TAG_PORTRAIT, 1080, 2352, 540f, 1000f)
        val (x, y) = PointCoords.resolveStart(p, 2352, 1080)
        assertEquals(1000f, x, 1f)
        assertEquals(540f, y, 1f)
    }

    @Test
    fun `横屏点换算到竖屏坐标方向正确`() {
        // 横屏源 2352x1080，点 (1000,540)；竖屏当前 1080x2352。
        val p = point(PointCoords.TAG_LANDSCAPE, 2352, 1080, 1000f, 540f)
        val (x, y) = PointCoords.resolveStart(p, 1080, 2352)
        assertEquals(540f, x, 1f)
        assertEquals(1000f, y, 1f)
    }

    @Test
    fun `横竖屏换算往返可还原原像素`() {
        val srcW = 1080; val srcH = 2352
        val p = point(PointCoords.TAG_PORTRAIT, srcW, srcH, 540f, 1000f)
        // 竖 → 横：得到横屏裸坐标
        val (lx, ly) = PointCoords.resolveStart(p, 2352, 1080)
        // 横屏裸坐标作为横记录点，再换算回竖屏，应还原原像素。
        val back = p.copy(
            x1 = lx, y1 = ly,
            orientation = PointCoords.TAG_LANDSCAPE, srcW = 2352, srcH = 1080
        )
        val (nx, ny) = PointCoords.resolveStart(back, srcW, srcH)
        assertEquals(540f, nx, 1f)
        assertEquals(1000f, ny, 1f)
        assertTrue("往返不应偏离原像素", Math.abs(nx - 540f) <= 1f && Math.abs(ny - 1000f) <= 1f)
    }

    @Test
    fun `同朝向不做换算`() {
        val p = point(PointCoords.TAG_PORTRAIT, 1080, 2352, 320f, 640f)
        val (x, y) = PointCoords.resolveStart(p, 1080, 2352)
        assertEquals(320f, x, 0.001f)
        assertEquals(640f, y, 0.001f)
    }

    @Test
    fun `超出源屏范围的坐标归一化钳制到 0 到 1`() {
        // x1=2000 超出 srcW=1080，归一化后钳到 1，不应出现负坐标或越界比例。
        val p = point(PointCoords.TAG_PORTRAIT, 1080, 2352, 2000f, 100f)
        val (x, y) = PointCoords.resolveStart(p, 2352, 1080)
        assertTrue("横屏落点不应为负", x >= 0f && y >= 0f)
        assertTrue("横屏落点不应越界", x <= 2352f && y <= 1080f)
    }
}
