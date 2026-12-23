package ru.nickstokes215.toastnotificationsblocker.engine

import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.Decision
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RuleRole
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus

/**
 * Порядок: белый список пакетов → текстовые исключения (сначала пакет, потом глобальные)
 * → полная блокировка пакета → фильтры пакета → глобальные фильтры → пропуск.
 * Пустой шаблон не совпадает ни с чем. Кривой regex пропускается, а не роняет процесс.
 */
class CompiledConfig internal constructor(
    val source: BlockerConfig,
    private val exceptionSpecific: List<CompiledRule>,
    private val exceptionGlobal: List<CompiledRule>,
    private val filterSpecific: List<CompiledRule>,
    private val filterGlobal: List<CompiledRule>,
) {
    val whitelist: Set<String> = source.whitelist.map { it.lowercase() }.toSet()
    val blockedApps: Set<String> = source.appBlocks.map { it.lowercase() }.toSet()

    fun decide(packageName: String, text: String?): Decision {
        val pkg = packageName.ifBlank { "unknown" }
        if (isListed(whitelist, pkg)) {
            return Decision(ToastStatus.PASSED, null, null, "whitelist")
        }
        val body = text.orEmpty()
        matchIn(exceptionSpecific, pkg, body)?.let { rule ->
            return Decision(ToastStatus.PASSED, null, rule.rule.id, rule.rule.name)
        }
        matchIn(exceptionGlobal, pkg, body)?.let { rule ->
            return Decision(ToastStatus.PASSED, null, rule.rule.id, rule.rule.name)
        }
        if (isListed(blockedApps, pkg)) {
            return Decision(ToastStatus.BLOCKED, null, null, "app_block")
        }
        matchIn(filterSpecific, pkg, body)?.let { return actionOf(it, body) }
        matchIn(filterGlobal, pkg, body)?.let { return actionOf(it, body) }
        return Decision(ToastStatus.PASSED, null, null, null)
    }

    private fun matchIn(rules: List<CompiledRule>, pkg: String, text: String): CompiledRule? {
        for (rule in rules) {
            if (!packageMatches(rule.rule, pkg)) continue
            if (textMatches(rule, text)) return rule
        }
        return null
    }

    private fun actionOf(compiled: CompiledRule, body: String): Decision {
        val rule = compiled.rule
        return when (rule.action) {
            RuleAction.BLOCK -> Decision(ToastStatus.BLOCKED, null, rule.id, rule.name)
            RuleAction.REPLACE -> {
                val replacement = rule.replacement.orEmpty()
                Decision(ToastStatus.REPLACED, replacement, rule.id, rule.name)
            }
        }
    }
}

private data class CompiledRule(
    val rule: Rule,
    val regex: Regex?,
)

object RuleEngine {
    const val MAX_PATTERN = 512
    const val MAX_REGEX_TEXT = 4096

    fun compile(config: BlockerConfig): CompiledConfig {
        val order = compareBy<CompiledRule> { it.rule.priority }.thenBy { it.rule.id }
        fun bucket(role: RuleRole, specific: Boolean): List<CompiledRule> {
            return config.rules
                .filter { it.role == role && (it.packageName != null) == specific }
                .map { CompiledRule(it, if (it.mode == MatchMode.REGEX) compileRegex(it) else null) }
                .sortedWith(order)
        }
        return CompiledConfig(
            source = config,
            exceptionSpecific = bucket(RuleRole.EXCEPTION, true),
            exceptionGlobal = bucket(RuleRole.EXCEPTION, false),
            filterSpecific = bucket(RuleRole.FILTER, true),
            filterGlobal = bucket(RuleRole.FILTER, false),
        )
    }

    fun validateRegex(pattern: String): String? {
        if (pattern.length > MAX_PATTERN) return "too_long"
        return try {
            Regex(pattern)
            null
        } catch (t: Throwable) {
            t.message?.ifBlank { null } ?: "bad_regex"
        }
    }

    private fun compileRegex(rule: Rule): Regex? {
        return try {
            val options = if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            Regex(rule.pattern, options)
        } catch (_: Throwable) {
            null
        }
    }
}

private fun packageMatches(rule: Rule, pkg: String): Boolean {
    val expected = rule.packageName ?: return true
    if (expected.equals(pkg, ignoreCase = true)) return true
    return rule.role == RuleRole.EXCEPTION && sameSystemSurface(expected, pkg)
}

private fun isSystemSurface(name: String): Boolean {
    val value = name.lowercase()
    return value == "android" || value == "com.android.systemui" || value == "com.oplus.systemui"
}

private fun sameSystemSurface(left: String, right: String): Boolean {
    return isSystemSurface(left) && isSystemSurface(right)
}

private fun isListed(names: Set<String>, pkg: String): Boolean {
    val value = pkg.lowercase()
    if (value in names) return true
    if (!isSystemSurface(value)) return false
    return names.any { isSystemSurface(it) }
}

private fun textMatches(compiled: CompiledRule, text: String): Boolean {
    val rule = compiled.rule
    val pattern = rule.pattern
    if (pattern.isEmpty()) return false
    return when (rule.mode) {
        MatchMode.EQUALS -> text.equals(pattern, rule.ignoreCase)
        MatchMode.CONTAINS -> text.contains(pattern, rule.ignoreCase)
        MatchMode.STARTS_WITH -> text.startsWith(pattern, rule.ignoreCase)
        MatchMode.ENDS_WITH -> text.endsWith(pattern, rule.ignoreCase)
        MatchMode.REGEX -> {
            val regex = compiled.regex ?: return false
            if (text.length > RuleEngine.MAX_REGEX_TEXT) return false
            try {
                regex.containsMatchIn(text)
            } catch (_: Throwable) {
                false
            }
        }
    }
}
