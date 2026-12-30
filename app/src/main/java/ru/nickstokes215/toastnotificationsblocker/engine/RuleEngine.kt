package ru.nickstokes215.toastnotificationsblocker.engine

import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.Decision
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RulePreview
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
        if (source.paused) {
            return Decision(ToastStatus.PASSED, null, null, null)
        }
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
            RuleAction.LOG_ONLY -> Decision(ToastStatus.OBSERVED, null, rule.id, rule.name)
            RuleAction.REPLACE -> {
                if (body.isEmpty()) {
                    Decision(ToastStatus.BLOCKED, null, rule.id, rule.name)
                } else {
                    Decision(ToastStatus.REPLACED, spliceReplacement(compiled, body), rule.id, rule.name)
                }
            }
        }
    }
}

class CompiledRule(
    val rule: Rule,
    val regex: Regex?,
)

object RuleEngine {
    const val MAX_PATTERN = 300
    const val MAX_REGEX_TEXT = 2000

    fun compile(config: BlockerConfig): CompiledConfig {
        val compiled = config.rules.mapNotNull { rule ->
            if (!rule.enabled) return@mapNotNull null
            if (rule.pattern.isBlank() || rule.pattern.length > MAX_PATTERN) return@mapNotNull null
            val regex = if (rule.mode == MatchMode.REGEX) compileRegex(rule) else null
            if (rule.mode == MatchMode.REGEX && regex == null) return@mapNotNull null
            CompiledRule(rule, regex)
        }
        val order = compareByDescending<CompiledRule> { it.rule.priority }.thenBy { it.rule.createdAt }
        fun bucket(role: RuleRole, specific: Boolean) = compiled.filter { item ->
            item.rule.role == role && (item.rule.packageName != null) == specific
        }.sortedWith(order)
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

    /**
     * Проверка одного правила на примере текста (редактор, без пакета и белого списка).
     * Исключение при совпадении даёт PASSED; фильтр — BLOCKED / REPLACED / OBSERVED.
     */
    fun preview(rule: Rule, sample: String): RulePreview {
        if (rule.pattern.isBlank() || rule.pattern.length > MAX_PATTERN) {
            return RulePreview(matched = false, status = null, resultText = null)
        }
        val regex = if (rule.mode == MatchMode.REGEX) compileRegex(rule) else null
        if (rule.mode == MatchMode.REGEX && regex == null) {
            return RulePreview(matched = false, status = null, resultText = null)
        }
        val compiled = CompiledRule(rule, regex)
        if (!textMatches(compiled, sample)) {
            return RulePreview(matched = false, status = null, resultText = null)
        }
        if (rule.role == RuleRole.EXCEPTION) {
            return RulePreview(matched = true, status = ToastStatus.PASSED, resultText = sample)
        }
        return when (rule.action) {
            RuleAction.BLOCK -> RulePreview(matched = true, status = ToastStatus.BLOCKED, resultText = null)
            RuleAction.LOG_ONLY -> RulePreview(matched = true, status = ToastStatus.OBSERVED, resultText = sample)
            RuleAction.REPLACE -> {
                if (sample.isEmpty()) {
                    RulePreview(matched = true, status = ToastStatus.BLOCKED, resultText = null)
                } else {
                    RulePreview(
                        matched = true,
                        status = ToastStatus.REPLACED,
                        resultText = spliceReplacement(compiled, sample),
                    )
                }
            }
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

/**
 * Частичная замена текста тоста.
 * EQUALS — подставляет replacement целиком вместо всей строки.
 * CONTAINS / STARTS_WITH / ENDS_WITH — меняет только совпавший фрагмент, остальное сохраняет.
 * REGEX — Kotlin/Java Regex.replaceFirst: группы в шаблоне ($1, $2…) подставляются из replacement.
 * Пример: pattern = "Killed:\\s*(.*)", replacement = "Приложение закрыто: $1"
 *   "Killed: Chrome" → "Приложение закрыто: Chrome"
 * Заменяется только первое совпадение; при ошибке regex возвращается сам replacement.
 */
private fun spliceReplacement(compiled: CompiledRule, body: String): String {
    val rule = compiled.rule
    val pattern = rule.pattern
    val next = rule.replacement
    if (pattern.isEmpty()) return next
    return when (rule.mode) {
        MatchMode.EQUALS -> next
        MatchMode.CONTAINS -> replaceOnce(body, pattern, next, rule.ignoreCase)
        MatchMode.STARTS_WITH -> {
            if (!body.startsWith(pattern, rule.ignoreCase)) next
            else body.replaceRange(0, pattern.length, next)
        }
        MatchMode.ENDS_WITH -> {
            if (!body.endsWith(pattern, rule.ignoreCase)) next
            else body.replaceRange(body.length - pattern.length, body.length, next)
        }
        MatchMode.REGEX -> {
            val regex = compiled.regex ?: return next
            try {
                // replaceFirst поддерживает $1… из групп шаблона; это и есть частичная замена.
                regex.replaceFirst(body, next)
            } catch (_: Throwable) {
                next
            }
        }
    }
}

private fun replaceOnce(body: String, pattern: String, next: String, ignoreCase: Boolean): String {
    val index = body.indexOf(pattern, ignoreCase = ignoreCase)
    if (index < 0) return next
    return body.replaceRange(index, index + pattern.length, next)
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
