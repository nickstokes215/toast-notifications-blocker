package ru.nickstokes215.toastnotificationsblocker.model

enum class MatchMode {
    EQUALS,
    CONTAINS,
    STARTS_WITH,
    ENDS_WITH,
    REGEX,
}

enum class RuleAction {
    BLOCK,
    REPLACE,
    LOG_ONLY,
}

enum class RuleRole {
    FILTER,
    EXCEPTION,
}

enum class ToastKind {
    TEXT,
    CUSTOM_VIEW,
    CALLBACK,
    UNKNOWN,
}

enum class ToastStatus {
    BLOCKED,
    PASSED,
    REPLACED,
    OBSERVED,
}

data class Rule(
    val id: String,
    val enabled: Boolean,
    val name: String,
    val packageName: String?,
    val mode: MatchMode,
    val pattern: String,
    val ignoreCase: Boolean,
    val action: RuleAction,
    val replacement: String,
    val role: RuleRole,
    val priority: Int,
    val createdAt: Long,
    /** Произвольная метка для фильтра списка правил. Пустая — без группы. */
    val tag: String = "",
    /** Закреплено вверху списка правил. */
    val pinned: Boolean = false,
)

/** Черновик правила, открытый из журнала или FAB. */
data class RuleDraft(
    val rule: Rule,
    val sample: String = "",
    val isNew: Boolean = true,
)

data class BlockerConfig(
    val schema: Int,
    val version: Long,
    val updatedAt: Long,
    val logLimit: Int,
    val token: String,
    val verbose: Boolean,
    /** Не трогать тосты: хук пропускает всё и не пишет журнал. */
    val paused: Boolean = false,
    /** Склеивать одинаковые строки журнала в одну с числом повторов. */
    val collapseLog: Boolean = false,
    /** Копить число срабатываний каждого правила. */
    val countHits: Boolean = false,
    /** Поколение счётчиков. Увеличение сбрасывает числа в хуке. */
    val hitsEpoch: Long = 0L,
    /** Момент сброса счётчика конкретного правила. Хук обнуляет число, если его отметка старше. */
    val hitZeros: Map<String, Long> = emptyMap(),
    val whitelist: List<String>,
    val appBlocks: List<String>,
    val rules: List<Rule>,
)

data class Decision(
    val status: ToastStatus,
    val replacement: String?,
    val ruleId: String?,
    val ruleName: String?,
)

data class ToastEvent(
    val id: Long,
    val timestamp: Long,
    val packageName: String,
    val text: String,
    /** Текст после замены; только для status=REPLACED. */
    val resultText: String? = null,
    val kind: ToastKind,
    val status: ToastStatus,
    val ruleId: String?,
    val ruleName: String?,
)

/** Результат проверки одного правила на примере текста. */
data class RulePreview(
    val matched: Boolean,
    val status: ToastStatus?,
    val resultText: String?,
)
