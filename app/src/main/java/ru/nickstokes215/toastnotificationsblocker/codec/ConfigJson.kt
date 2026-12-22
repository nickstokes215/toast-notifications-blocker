package ru.nickstokes215.toastnotificationsblocker.codec

import org.json.JSONArray
import org.json.JSONObject
import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RuleRole
import java.util.UUID

object ConfigJson {
    fun empty(token: String = newToken(), now: Long = System.currentTimeMillis()): BlockerConfig {
        return BlockerConfig(
            schema = 1,
            version = 1L,
            updatedAt = now,
            logLimit = 200,
            token = token,
            verbose = false,
            whitelist = emptyList(),
            appBlocks = emptyList(),
            rules = emptyList(),
        )
    }

    fun newToken(): String = UUID.randomUUID().toString().replace("-", "")

    fun parse(raw: String, keepToken: String? = null): BlockerConfig {
        val root = JSONObject(raw)
        val rulesJson = root.optJSONArray("rules") ?: JSONArray()
        val rules = ArrayList<Rule>(rulesJson.length())
        for (i in 0 until rulesJson.length()) {
            val item = rulesJson.optJSONObject(i) ?: continue
            rules.add(parseRule(item))
        }
        val token = root.optString("token").ifBlank { keepToken ?: newToken() }
        val whitelist = jsonStringList(root.optJSONArray("whitelist"))
        val appBlocks = jsonStringList(root.optJSONArray("appBlocks"))
        return BlockerConfig(
            schema = root.optInt("schema", 1),
            version = root.optLong("version", 1L),
            updatedAt = root.optLong("updatedAt", System.currentTimeMillis()),
            logLimit = root.optInt("logLimit", 200).coerceIn(20, 2000),
            token = token,
            verbose = root.optBoolean("verbose", false),
            whitelist = whitelist,
            appBlocks = appBlocks,
            rules = rules,
        )
    }

    fun toJson(config: BlockerConfig): String {
        val root = JSONObject()
        root.put("schema", config.schema)
        root.put("version", config.version)
        root.put("updatedAt", config.updatedAt)
        root.put("logLimit", config.logLimit)
        root.put("token", config.token)
        root.put("verbose", config.verbose)
        root.put("whitelist", JSONArray(config.whitelist))
        root.put("appBlocks", JSONArray(config.appBlocks))
        val rules = JSONArray()
        for (rule in config.rules) {
            rules.put(ruleToJson(rule))
        }
        root.put("rules", rules)
        return root.toString()
    }

    private fun parseRule(item: JSONObject): Rule {
        return Rule(
            id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
            enabled = item.optBoolean("enabled", true),
            name = item.optString("name"),
            packageName = item.optString("packageName").takeIf { it.isNotBlank() && it != "null" },
            mode = runCatching { MatchMode.valueOf(item.optString("mode", "CONTAINS")) }.getOrDefault(MatchMode.CONTAINS),
            pattern = item.optString("pattern"),
            ignoreCase = item.optBoolean("ignoreCase", true),
            action = runCatching { RuleAction.valueOf(item.optString("action", "BLOCK")) }.getOrDefault(RuleAction.BLOCK),
            replacement = item.optString("replacement"),
            role = runCatching { RuleRole.valueOf(item.optString("role", "FILTER")) }.getOrDefault(RuleRole.FILTER),
            priority = item.optInt("priority", 0),
            createdAt = item.optLong("createdAt", System.currentTimeMillis()),
        )
    }

    private fun ruleToJson(rule: Rule): JSONObject {
        val o = JSONObject()
        o.put("id", rule.id)
        o.put("enabled", rule.enabled)
        o.put("name", rule.name)
        if (rule.packageName == null) o.put("packageName", JSONObject.NULL) else o.put("packageName", rule.packageName)
        o.put("mode", rule.mode.name)
        o.put("pattern", rule.pattern)
        o.put("ignoreCase", rule.ignoreCase)
        o.put("action", rule.action.name)
        o.put("replacement", rule.replacement)
        o.put("role", rule.role.name)
        o.put("priority", rule.priority)
        o.put("createdAt", rule.createdAt)
        return o
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }
}
