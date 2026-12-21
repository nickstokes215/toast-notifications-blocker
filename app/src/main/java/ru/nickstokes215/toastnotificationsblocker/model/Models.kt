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
)

data class BlockerConfig(
    val schema: Int,
    val version: Long,
    val updatedAt: Long,
    val logLimit: Int,
    val token: String,
    val verbose: Boolean,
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
    val kind: ToastKind,
    val status: ToastStatus,
    val ruleId: String?,
    val ruleName: String?,
)
