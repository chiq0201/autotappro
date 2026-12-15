package com.aitap.autotappro

import com.aitap.autotappro.model.ClickProfile
import com.aitap.autotappro.model.MAX_POINTS
import com.aitap.autotappro.model.RunMode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 配置存档回归测试：上限截断、旧档重复次数保留、畸形 JSON 容错、缺键兜底。
 */
class ClickProfileTest {

    private fun pointJson(id: Int, repeat: Int? = null): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", "CLICK")
        put("x1", 100.0); put("y1", 200.0)
        put("x2", 100.0); put("y2", 200.0)
        if (repeat != null) put("repeatCount", repeat)
    }

    @Test
    fun `默认运行模式为循环到停止且单轮次数为 1`() {
        val profile = ClickProfile()
        assertEquals(RunMode.LOOP_UNTIL_STOP, profile.runMode)
        assertEquals(1, profile.cycleCount)
    }

    @Test
    fun `存档超出上限时截断到 MAX_POINTS`() {
        val arr = JSONArray()
        repeat(MAX_POINTS + 1) { i -> arr.put(pointJson(i + 1)) }
        val root = JSONObject().put("points", arr)

        val profile = ClickProfile.fromJson(root)
        assertEquals(MAX_POINTS, profile.points.size)
    }

    @Test
    fun `旧存档已存的重复次数保留不被改写`() {
        val arr = JSONArray().put(pointJson(1, repeat = 5))
        val root = JSONObject().put("points", arr)

        val profile = ClickProfile.fromJson(root)
        assertEquals(5, profile.points.first().repeatCount)
    }

    @Test
    fun `缺 repeatCount 时兜底为 1`() {
        val arr = JSONArray().put(pointJson(1, repeat = null))
        val root = JSONObject().put("points", arr)

        val profile = ClickProfile.fromJson(root)
        assertEquals(1, profile.points.first().repeatCount)
    }

    @Test
    fun `非法类型回退为点击且不拖垮整份配置`() {
        val bad = JSONObject().apply { put("id", 2); put("type", "NOT_A_TYPE") }
        val arr = JSONArray().put(pointJson(1)).put(bad)
        val root = JSONObject().put("points", arr)

        val profile = ClickProfile.fromJson(root)
        // 未知类型按既有容错回退 CLICK，合法点位仍保留；整份配置不崩溃。
        assertEquals(2, profile.points.size)
        assertEquals(1, profile.points.first().id)
    }

    @Test
    fun `空点位数组载入为空配置不崩溃`() {
        val profile = ClickProfile.fromJson(JSONObject().put("points", JSONArray()))
        assertTrue(profile.points.isEmpty())
    }
}
