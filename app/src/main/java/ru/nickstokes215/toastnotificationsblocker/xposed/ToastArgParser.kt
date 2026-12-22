package ru.nickstokes215.toastnotificationsblocker.xposed

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import ru.nickstokes215.toastnotificationsblocker.model.ToastKind
import java.lang.reflect.Modifier

object ToastArgParser {
    private val PACKAGE = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$""")
    private const val MAX_NODES = 48

    data class Parsed(
        val packageName: String?,
        val text: String?,
        val textArgIndex: Int,
        val kind: ToastKind,
    )

    fun looksLikePackage(value: String): Boolean {
        if (value == "android") return true
        if (value.length !in 3..180) return false
        if (value.any { it.isWhitespace() || it == '/' || it == ':' }) return false
        return PACKAGE.matches(value)
    }

    fun parse(args: Array<Any?>?): Parsed {
        if (args.isNullOrEmpty()) return Parsed(null, null, -1, ToastKind.UNKNOWN)
        var pkg: String? = null
        var text: String? = null
        var textIndex = -1
        var sawCallback = false
        for (index in args.indices) {
            val arg = args[index] ?: continue
            if (arg is CharSequence) {
                val value = arg.toString()
                if (pkg == null && looksLikePackage(value)) {
                    pkg = value
                    continue
                }
                if (text == null && value.isNotEmpty()) {
                    text = value
                    textIndex = index
                }
                continue
            }
            if (arg is Number || arg is Boolean) continue
            val typeName = arg.javaClass.name
            if (typeName.contains("ITransientNotification") && !typeName.contains("Callback")) {
                sawCallback = true
            }
        }
        if (text == null) {
            for (arg in args) {
                if (arg == null || arg is CharSequence || arg is Number || arg is Boolean) continue
                val extracted = extractText(arg)
                if (!extracted.isNullOrBlank()) {
                    text = extracted
                    break
                }
            }
        }
        val kind = when {
            sawCallback && text.isNullOrBlank() -> ToastKind.CALLBACK
            sawCallback -> ToastKind.CUSTOM_VIEW
            text != null -> ToastKind.TEXT
            else -> ToastKind.UNKNOWN
        }
        return Parsed(pkg, text, textIndex, kind)
    }

    fun collectViewText(root: View): String {
        val parts = ArrayList<String>(4)
        var seen = 0
        fun walk(view: View) {
            if (seen >= MAX_NODES) return
            seen++
            if (view is TextView) {
                val value = view.text?.toString()?.trim().orEmpty()
                if (value.isNotEmpty()) parts.add(value)
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i) ?: continue
                    walk(child)
                }
            }
        }
        walk(root)
        return parts.joinToString("\n")
    }

    fun replaceViewText(root: View, replacement: String): Boolean {
        var changed = false
        var seen = 0
        fun walk(view: View) {
            if (seen >= MAX_NODES) return
            seen++
            if (view is TextView && !view.text.isNullOrBlank()) {
                view.text = if (!changed) replacement else ""
                changed = true
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i) ?: continue
                    walk(child)
                }
            }
        }
        walk(root)
        return changed
    }

    private fun extractText(obj: Any): String? {
        val cls = obj.javaClass
        val name = cls.name
        if (name.startsWith("java.") || name.startsWith("android.os.")) return null
        val fields = try {
            cls.declaredFields
        } catch (_: Throwable) {
            return null
        }
        var fallback: String? = null
        for (field in fields) {
            if (Modifier.isStatic(field.modifiers)) continue
            val fieldName = field.name.lowercase()
            val named = fieldName.contains("text") ||
                fieldName.contains("message") ||
                fieldName.contains("title") ||
                fieldName.contains("content")
            val isChar = field.type == CharSequence::class.java || field.type == String::class.java
            if (!named && !isChar) continue
            try {
                field.isAccessible = true
                val value = field.get(obj) as? CharSequence ?: continue
                val text = value.toString()
                if (text.isBlank() || looksLikePackage(text)) continue
                if (named) return text
                if (fallback == null) fallback = text
            } catch (_: Throwable) {
            }
        }
        return fallback
    }
}
