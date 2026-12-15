package com.aitap.autotappro.core

import android.content.Context
import com.aitap.autotappro.model.ClickProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 点击配置本地存档：私有目录 `profiles/`，纯本地、无网络。
 * 每套配置一个 `<名称>.json`，`index.json` 记录名称数组；另存活动配置 id。
 */
class ProfileRepository(context: Context) {

    private val dir: File = File(context.filesDir, "profiles").apply { mkdirs() }
    private val indexFile: File = File(dir, "index.json")
    private val activeFile: File = File(dir, "active.json")

    /** 读取全部已存档配置（按名称排序）。 */
    fun loadAll(): List<ClickProfile> {
        if (!indexFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(indexFile.readText()) }.getOrElse { JSONArray() }
        val out = mutableListOf<ClickProfile>()
        for (i in 0 until arr.length()) {
            val name = sanitizeName(arr.getString(i))
            val f = File(dir, "$name.json")
            if (f.exists()) runCatching {
                out.add(ClickProfile.fromJson(JSONObject(f.readText())))
            }.onFailure { L.w("TapRepo", "load profile [$name] failed: ${it.message}") }
        }
        return out.sortedBy { it.name }
    }

    /** 按名称加载；不存在返回 null。 */
    fun load(name: String): ClickProfile? =
        runCatching {
            val f = File(dir, "${sanitizeName(name)}.json")
            if (!f.exists()) null else ClickProfile.fromJson(JSONObject(f.readText()))
        }.onFailure { L.w("TapRepo", "load [$name] failed: ${it.message}") }.getOrNull()

    /** 保存（覆盖同名），并记为活动配置。 */
    fun save(profile: ClickProfile) {
        val safeName = sanitizeName(profile.name)
        File(dir, "$safeName.json").writeText(profile.toJson().toString())
        activeFile.writeText(JSONObject().put("activeName", safeName).toString())
        refreshIndex()
    }

    /**
     * 另存为异名副本：深拷贝点位与参数，以 [newName] 落盘；同名时按覆盖保存处理。
     * 同名校验、异名副本、索引更新都在仓库层完成，UI 只调接口。
     * @return 落盘后的配置（名称已改为 newName）
     */
    fun saveAs(profile: ClickProfile, newName: String): ClickProfile {
        val safeName = sanitizeName(newName)
        val copy = profile.copy(
            name = safeName,
            points = profile.points.map { it.copy() }.toMutableList()
        )
        File(dir, "$safeName.json").writeText(copy.toJson().toString())
        activeFile.writeText(JSONObject().put("activeName", safeName).toString())
        refreshIndex()
        return copy
    }

    fun delete(name: String) {
        File(dir, "${sanitizeName(name)}.json").delete()
        refreshIndex()
        val active = runCatching { JSONObject(activeFile.readText()).optString("activeName") }.getOrNull()
        if (active == sanitizeName(name) && activeFile.exists()) activeFile.delete()
    }

    fun exists(name: String): Boolean = File(dir, "${sanitizeName(name)}.json").exists()

    /** 净化配置名作为落盘文件名：剥离路径分隔符 / 目录穿越 / 非法字符，避免越界写入。 */
    private fun sanitizeName(raw: String?): String {
        val cleaned = (raw ?: "")
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|\u0000-\u001f]"), "_")
            .replace("..", "_")
        return cleaned.ifBlank { "未命名配置" }.take(80)
    }

    /** 读取上次保存的活动配置；无则返回 null。 */
    fun loadActiveProfile(): ClickProfile? {
        val activeName = runCatching {
            if (!activeFile.exists()) null
            else JSONObject(activeFile.readText()).optString("activeName").ifBlank { null }
        }.getOrNull() ?: return null
        return load(activeName)
    }

    private fun refreshIndex() {
        val names = dir.listFiles { f -> f.extension == "json" && f.name != "index.json" && f.name != "active.json" }
            ?.map { it.nameWithoutExtension } ?: emptyList()
        indexFile.writeText(JSONArray(names).toString())
    }
}
