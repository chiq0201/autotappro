package com.aitap.autotappro.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 通道模式名称解析与配置序列化往返回归测试（纯 JVM）。
 */
class ChannelModeTest {

    @Test
    fun `合法模式名正确解析`() {
        assertEquals(ChannelMode.AUTO, ChannelMode.fromName("AUTO"))
        assertEquals(ChannelMode.FORCE_ACCESSIBILITY, ChannelMode.fromName("FORCE_ACCESSIBILITY"))
        assertEquals(ChannelMode.FORCE_ROOT, ChannelMode.fromName("FORCE_ROOT"))
    }

    @Test
    fun `非法模式名兜底为自动`() {
        assertEquals(ChannelMode.AUTO, ChannelMode.fromName("NOT_A_MODE"))
    }

    @Test
    fun `空与 null 模式名兜底为自动`() {
        assertEquals(ChannelMode.AUTO, ChannelMode.fromName(""))
        assertEquals(ChannelMode.AUTO, ChannelMode.fromName(null))
    }
}

class ProfileSerializationTest {

    private fun buildProfile() = ClickProfile(
        id = "p1",
        name = "测试配置",
        runMode = RunMode.ONCE,
        cycleCount = 3,
        loopIntervalDelayMs = 250L,
        clickRandomOffsetPx = 6,
        randomDelayMs = 40L,
        panelCollapsed = true,
        snapToEdge = false,
        pointsVisible = false,
        channelMode = ChannelMode.FORCE_ROOT
    ).apply {
        add(ClickPoint(
            id = 1, type = PointActionType.SWIPE,
            x1 = 100f, y1 = 200f, x2 = 300f, y2 = 400f,
            delayMs = 180L, touchDurationMs = 320L, repeatCount = 2,
            randomOffsetPx = 4, randomDelayMs = 20L,
            orientation = PointCoords.TAG_LANDSCAPE, srcW = 2352, srcH = 1080
        ))
    }

    @Test
    fun `配置序列化往返不丢点位与参数`() {
        val original = buildProfile()
        val restored = ClickProfile.fromJson(original.toJson())

        assertEquals(original.name, restored.name)
        assertEquals(RunMode.ONCE, restored.runMode)
        assertEquals(3, restored.cycleCount)
        assertEquals(250L, restored.loopIntervalDelayMs)
        assertEquals(6, restored.clickRandomOffsetPx)
        assertEquals(40L, restored.randomDelayMs)
        assertEquals(true, restored.panelCollapsed)
        assertEquals(false, restored.snapToEdge)
        assertEquals(false, restored.pointsVisible)
        assertEquals(ChannelMode.FORCE_ROOT, restored.channelMode)

        assertEquals(1, restored.points.size)
        val p = restored.points.first()
        assertEquals(PointActionType.SWIPE, p.type)
        assertEquals(100f, p.x1, 0.001f)
        assertEquals(200f, p.y1, 0.001f)
        assertEquals(300f, p.x2, 0.001f)
        assertEquals(400f, p.y2, 0.001f)
        assertEquals(180L, p.delayMs)
        assertEquals(320L, p.touchDurationMs)
        assertEquals(2, p.repeatCount)
        assertEquals(4, p.randomOffsetPx)
        assertEquals(20L, p.randomDelayMs)
        assertEquals(PointCoords.TAG_LANDSCAPE, p.orientation)
        assertEquals(2352, p.srcW)
        assertEquals(1080, p.srcH)
    }
}
