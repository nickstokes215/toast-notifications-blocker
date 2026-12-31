package ru.nickstokes215.toastnotificationsblocker.codec

import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RuleRole
import ru.nickstokes215.toastnotificationsblocker.model.ToastEvent
import ru.nickstokes215.toastnotificationsblocker.model.ToastKind
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import org.json.JSONArray
import org.json.JSONObject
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
        return BlockerConfig(
            schema = root.optInt("schema", 1),
            version = root.optLong("version", 0L),
            updatedAt = root.optLong("updatedAt", 0L),
            logLimit = root.optInt("logLimit", 200).coerceIn(20, 1000),
            token = token,
            verbose = root.optBoolean("verbose", false),
            paused = root.optBoolean("paused", false),
            collapseLog = root.optBoolean("collapseLog", false),
            countHits = root.optBoolean("countHits", false),
            hitsEpoch = root.optLong("hitsEpoch", 0L),
            hitZeros = readLongMap(root.optJSONObject("hitZeros")),
            whitelist = readStrings(root.optJSONArray("whitelist")),
            appBlocks = readStrings(root.optJSONArray("appBlocks")),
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
        root.put("paused", config.paused)
        root.put("collapseLog", config.collapseLog)
        root.put("countHits", config.countHits)
        root.put("hitsEpoch", config.hitsEpoch)
        root.put("hitZeros", longMapToJson(config.hitZeros))
        root.put("whitelist", JSONArray(config.whitelist))
        root.put("appBlocks", JSONArray(config.appBlocks))
        val rules = JSONArray()
        for (rule in config.rules) rules.put(ruleToJson(rule))
        root.put("rules", rules)
        return root.toString()
    }

    fun hitsToJson(hits: Map<String, Long>): String {
        val root = JSONObject()
        for ((id, count) in hits) {
            if (id.isNotBlank() && count > 0L) root.put(id, count)
        }
        return root.toString()
    }

    fun parseHits(raw: String): Map<String, Long> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "{}") return emptyMap()
        val root = JSONObject(trimmed)
        val out = HashMap<String, Long>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.startsWith("_")) continue
            val count = root.optLong(key, 0L)
            if (key.isNotBlank() && count > 0L) out[key] = count
        }
        return out
    }

    fun hitsEpochOf(raw: String): Long {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return 0L
        return try {
            JSONObject(trimmed).optLong("_epoch", 0L)
        } catch (_: Throwable) {
            0L
        }
    }

    fun eventToJson(event: ToastEvent): JSONObject {
        val obj = JSONObject()
        obj.put("id", event.id)
        obj.put("timestamp", event.timestamp)
        obj.put("packageName", event.packageName)
        obj.put("text", event.text)
        if (event.resultText != null) obj.put("resultText", event.resultText)
        obj.put("kind", event.kind.name)
        obj.put("status", event.status.name)
        obj.put("ruleId", event.ruleId ?: JSONObject.NULL)
        obj.put("ruleName", event.ruleName ?: JSONObject.NULL)
        return obj
    }

    fun eventsToJson(events: List<ToastEvent>): String {
        val array = JSONArray()
        for (event in events) array.put(eventToJson(event))
        return array.toString()
    }

    fun parseEvents(raw: String): List<ToastEvent> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = JSONArray(trimmed)
        val out = ArrayList<ToastEvent>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            out.add(parseEvent(item))
        }
        return out
    }

    fun parseEvent(item: JSONObject): ToastEvent {
        return ToastEvent(
            id = item.optLong("id"),
            timestamp = item.optLong("timestamp"),
            packageName = item.optString("packageName"),
            text = item.optString("text"),
            resultText = nullable(item, "resultText"),
            kind = enumOr(ToastKind.entries.toTypedArray(), item.optString("kind"), ToastKind.UNKNOWN),
            status = enumOr(ToastStatus.entries.toTypedArray(), item.optString("status"), ToastStatus.PASSED),
            ruleId = nullable(item, "ruleId"),
            ruleName = nullable(item, "ruleName"),
        )
    }

    private fun parseRule(item: JSONObject): Rule {
        val pkg = nullable(item, "packageName")
        return Rule(
            id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
            enabled = item.optBoolean("enabled", true),
            name = item.optString("name").ifBlank { "Rule" },
            packageName = pkg,
            mode = enumOr(MatchMode.entries.toTypedArray(), item.optString("mode"), MatchMode.CONTAINS),
            pattern = item.optString("pattern"),
            ignoreCase = item.optBoolean("ignoreCase", true),
            action = enumOr(RuleAction.entries.toTypedArray(), item.optString("action"), RuleAction.BLOCK),
            replacement = item.optString("replacement"),
            role = enumOr(RuleRole.entries.toTypedArray(), item.optString("role"), RuleRole.FILTER),
            priority = item.optInt("priority", 0),
            createdAt = item.optLong("createdAt", 0L),
            tag = item.optString("tag").trim(),
            pinned = item.optBoolean("pinned", false),
        )
    }

    private fun ruleToJson(rule: Rule): JSONObject {
        val obj = JSONObject()
        obj.put("id", rule.id)
        obj.put("enabled", rule.enabled)
        obj.put("name", rule.name)
        obj.put("packageName", rule.packageName ?: JSONObject.NULL)
        obj.put("mode", rule.mode.name)
        obj.put("pattern", rule.pattern)
        obj.put("ignoreCase", rule.ignoreCase)
        obj.put("action", rule.action.name)
        obj.put("replacement", rule.replacement)
        obj.put("role", rule.role.name)
        obj.put("priority", rule.priority)
        obj.put("createdAt", rule.createdAt)
        obj.put("tag", rule.tag)
        obj.put("pinned", rule.pinned)
        return obj
    }

    fun parseHitZeros(raw: String): Map<String, Long> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return emptyMap()
        return try {
            readLongMap(JSONObject(trimmed).optJSONObject("_zeros"))
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun readLongMap(obj: JSONObject?): Map<String, Long> {
        if (obj == null) return emptyMap()
        val out = HashMap<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.optLong(key, 0L)
            if (key.isNotBlank() && value > 0L) out[key] = value
        }
        return out
    }

    private fun longMapToJson(map: Map<String, Long>): JSONObject {
        val obj = JSONObject()
        for ((key, value) in map) {
            if (key.isNotBlank() && value > 0L) obj.put(key, value)
        }
        return obj
    }

    private fun nullable(item: JSONObject, key: String): String? {
        if (!item.has(key) || item.isNull(key)) return null
        return item.optString(key).trim().ifBlank { null }
    }

    private fun readStrings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val value = array.optString(i).trim()
            if (value.isNotEmpty()) out.add(value)
        }
        return out.toList()
    }

    private fun <T : Enum<T>> enumOr(values: Array<T>, name: String?, fallback: T): T {
        if (name.isNullOrBlank()) return fallback
        return values.firstOrNull { it.name == name } ?: fallback
    }
}
