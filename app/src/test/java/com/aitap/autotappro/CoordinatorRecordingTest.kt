package com.aitap.autotappro.core

import com.aitap.autotappro.model.MAX_POINTS
import com.aitap.autotappro.model.PointActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 录制 100 步边界专项测试（纯 JVM，协调器在无主线程 Looper 环境同步执行）。
 * 覆盖：录到 99、第 100 个成功、第 101 个被拦截、计数不超实际数、停止返回准确数量、配置仍为 100 点。
 */
class CoordinatorRecordingTest {

    @Before
    fun reset() {
        ClickerCoordinator.stopRecording()
        ClickerCoordinator.clearPoints()
    }

    @Test
    fun `第 100 个点位可记录，第 101 个被拦截且计数保持 100`() {
        assertTrue(ClickerCoordinator.startRecording())

        // 0..99：共 99 个动作全部成功。
        repeat(MAX_POINTS - 1) { i ->
            val point = ClickerCoordinator.addRecordedAction(
                PointActionType.CLICK, 10f * i, 20f * i
            )
            assertNotNull(point)
        }
        assertEquals(MAX_POINTS - 1, ClickerCoordinator.recording.value.recordedCount)

        // 第 100 个点位成功。
        val hundredth = ClickerCoordinator.addRecordedAction(PointActionType.CLICK, 1f, 2f)
        assertNotNull(hundredth)
        assertEquals(MAX_POINTS, ClickerCoordinator.recording.value.recordedCount)

        // 第 101 个动作不进入列表，不计入计数；录制因达上限自动结束。
        val rejected = ClickerCoordinator.addRecordedAction(PointActionType.CLICK, 3f, 4f)
        assertNull(rejected)
        assertEquals(MAX_POINTS, ClickerCoordinator.recording.value.recordedCount)
        assertFalse(ClickerCoordinator.recording.value.isRecording)
        assertTrue(ClickerCoordinator.recording.value.reachedLimit)
        assertEquals(MAX_POINTS, ClickerCoordinator.profile.value.points.size)

        // 结束录制返回实际记录数量，配置仍只有 100 个点位。
        assertEquals(MAX_POINTS, ClickerCoordinator.stopRecording())
        assertEquals(MAX_POINTS, ClickerCoordinator.profile.value.points.size)
    }

    @Test
    fun `非录制态不记录任何动作`() {
        val point = ClickerCoordinator.addRecordedAction(PointActionType.CLICK, 1f, 2f)
        assertNull(point)
        assertEquals(0, ClickerCoordinator.profile.value.points.size)
    }
}
