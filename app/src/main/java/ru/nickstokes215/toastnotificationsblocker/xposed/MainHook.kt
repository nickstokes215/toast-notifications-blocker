package ru.nickstokes215.toastnotificationsblocker.xposed

import android.content.Context
import android.view.View
import ru.nickstokes215.toastnotificationsblocker.model.ToastKind
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

class MainHook : IXposedHookZygoteInit, IXposedHookLoadPackage {
    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        guard("zygote") {
            hookToastShow(null)
            XposedBridge.log("ToastBlocker: zygote Toast.show")
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        guard("load:${lpparam.packageName}") {
            if (lpparam.packageName == "android") {
                hookSystemServer(lpparam.classLoader)
            } else if (lpparam.packageName == "com.android.systemui") {
                hookSystemUi(lpparam.classLoader)
                hookToastShow(lpparam.classLoader)
            } else {
                hookToastShow(lpparam.classLoader)
            }
        }
    }

    private fun hookSystemServer(classLoader: ClassLoader) {
        var count = 0
        for (name in NMS_CANDIDATES) {
            val clazz = XposedHelpers.findClassIfExists(name, classLoader) ?: continue
            count += hookEnqueueMethods(clazz)
            XposedBridge.log("ToastBlocker: class $name methods=$count")
        }
        HookRuntime.captureSystemContext()
        HookRuntime.noteHooks(count, toastHooked.get())
        if (count == 0) {
            XposedBridge.log("ToastBlocker: NotificationManagerService enqueue* не найден")
        }
    }

    private fun hookEnqueueMethods(clazz: Class<*>): Int {
        var count = 0
        val seen = HashSet<String>()
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val names = current.declaredMethods.map { it.name }.toSet()
            for (name in names) {
                if (!isEnqueueToastName(name)) continue
                if (!seen.add("${current.name}#$name")) continue
                try {
                    val unhooks = XposedBridge.hookAllMethods(current, name, nmsHook)
                    count += unhooks.size
                    if (unhooks.isNotEmpty()) {
                        XposedBridge.log("ToastBlocker: hookAllMethods ${current.name}#$name x${unhooks.size}")
                    }
                } catch (t: Throwable) {
                    XposedBridge.log(t)
                }
            }
            current = current.superclass
        }
        return count
    }

    private fun hookSystemUi(classLoader: ClassLoader) {
        var count = 0
        for (name in SYSTEM_UI_TOAST) {
            val clazz = XposedHelpers.findClassIfExists(name, classLoader) ?: continue
            try {
                val hooks = XposedBridge.hookAllMethods(clazz, "showToast", systemUiHook)
                count += hooks.size
                if (hooks.isNotEmpty()) {
                    XposedBridge.log("ToastBlocker: $name#showToast x${hooks.size}")
                }
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
        if (count == 0) XposedBridge.log("ToastBlocker: SystemUI showToast не найден")
    }

    private val systemUiHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                val parsed = ToastArgParser.parse(param.args)
                val text = parsed.text ?: return
                val pkg = parsed.packageName ?: "com.android.systemui"
                val decision = HookRuntime.current().decide(pkg, text)
                if (decision.status == ToastStatus.PASSED) return
                var status = decision.status
                when (decision.status) {
                    ToastStatus.BLOCKED -> HookRuntime.cancel(param)
                    ToastStatus.REPLACED -> {
                        val applied = applyReplacement(param, parsed.textArgIndex, decision.replacement.orEmpty())
                        if (!applied) {
                            HookRuntime.cancel(param)
                            status = ToastStatus.BLOCKED
                        }
                    }
                    ToastStatus.OBSERVED, ToastStatus.PASSED -> Unit
                }
                HookRuntime.publish(
                    packageName = pkg,
                    text = text,
                    kind = ToastKind.TEXT,
                    status = status,
                    ruleId = decision.ruleId,
                    ruleName = decision.ruleName,
                    resultText = if (status == ToastStatus.REPLACED) decision.replacement else null,
                )
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private fun toastText(toast: Any): String {
        val fromGetter = try {
            XposedHelpers.callMethod(toast, "getText") as? CharSequence
        } catch (_: Throwable) {
            null
        }
        if (!fromGetter.isNullOrBlank()) return fromGetter.toString()
        return try {
            (XposedHelpers.getObjectField(toast, "mText") as? CharSequence)?.toString().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun contextPackage(toast: Any): String? {
        val context = try {
            XposedHelpers.callMethod(toast, "getContext") as? Context
        } catch (_: Throwable) {
            try {
                XposedHelpers.getObjectField(toast, "mContext") as? Context
            } catch (_: Throwable) {
                null
            }
        }
        return context?.packageName
    }

    private fun hookToastShow(classLoader: ClassLoader?) {
        val clazz = XposedHelpers.findClassIfExists("android.widget.Toast", classLoader) ?: return
        try {
            val hooks = XposedBridge.hookAllMethods(clazz, "show", toastShowHook)
            if (hooks.isNotEmpty()) toastHooked.set(true)
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }

    private val nmsHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val depth = try {
                XposedHelpers.incrementMethodDepth(DEPTH_NMS)
            } catch (t: Throwable) {
                XposedBridge.log(t)
                return
            }
            try {
                handleNms(param, depth)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val depth = XposedHelpers.decrementMethodDepth(DEPTH_NMS)
                if (depth <= 0) frames.remove()
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private val toastShowHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                handleToastShow(param)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private fun handleNms(param: XC_MethodHook.MethodHookParam, depth: Int) {
        val thisObject = param.thisObject
        if (thisObject != null) {
            val ctx = try {
                XposedHelpers.callMethod(thisObject, "getContext") as? Context
            } catch (_: Throwable) {
                null
            }
            HookRuntime.ensureContext(ctx)
        } else {
            HookRuntime.captureSystemContext()
        }
        val parsed = ToastArgParser.parse(param.args)
        val frame = frameState()
        if (depth > 1 && frame.decided && (parsed.text.isNullOrBlank() || frame.sawText)) {
            return
        }
        val pkg = parsed.packageName ?: frame.packageName ?: return
        frame.packageName = pkg
        if (!parsed.text.isNullOrBlank()) frame.sawText = true
        val config = HookRuntime.current()
        val decision = config.decide(pkg, parsed.text)
        val hasText = !parsed.text.isNullOrBlank()
        val meaningful = hasText ||
            decision.status == ToastStatus.BLOCKED ||
            decision.status == ToastStatus.REPLACED ||
            decision.status == ToastStatus.OBSERVED
        if (!meaningful) return
        var status = decision.status
        when (decision.status) {
            ToastStatus.BLOCKED -> HookRuntime.cancel(param)
            ToastStatus.REPLACED -> {
                val applied = applyReplacement(param, parsed.textArgIndex, decision.replacement.orEmpty())
                if (!applied) {
                    HookRuntime.cancel(param)
                    status = ToastStatus.BLOCKED
                }
            }
            ToastStatus.PASSED, ToastStatus.OBSERVED -> Unit
        }
        frame.decided = true
        if (parsed.kind == ToastKind.CALLBACK && !hasText && status == ToastStatus.PASSED) return
        HookRuntime.publish(
            packageName = pkg,
            text = parsed.text.orEmpty(),
            kind = parsed.kind,
            status = status,
            ruleId = decision.ruleId,
            ruleName = decision.ruleName,
            resultText = if (status == ToastStatus.REPLACED) decision.replacement else null,
        )
    }

    private fun handleToastShow(param: XC_MethodHook.MethodHookParam) {
        val toast = param.thisObject ?: return
        if (XposedHelpers.getAdditionalInstanceField(toast, HANDLED) == true) return
        val view = try {
            XposedHelpers.callMethod(toast, "getView") as? View
        } catch (_: Throwable) {
            null
        }
        if (view == null) {
            val text = toastText(toast)
            if (text.isBlank()) return
            val pkg = contextPackage(toast) ?: return
            XposedHelpers.setAdditionalInstanceField(toast, HANDLED, true)
            val decision = HookRuntime.current().decide(pkg, text)
            var status = decision.status
            when (decision.status) {
                ToastStatus.BLOCKED -> HookRuntime.cancel(param)
                ToastStatus.REPLACED -> {
                    val replacement = decision.replacement.orEmpty()
                    val applied = try {
                        XposedHelpers.setObjectField(toast, "mText", replacement)
                        true
                    } catch (_: Throwable) {
                        false
                    }
                    if (!applied) {
                        HookRuntime.cancel(param)
                        status = ToastStatus.BLOCKED
                    }
                }
                ToastStatus.PASSED, ToastStatus.OBSERVED -> Unit
            }
            HookRuntime.publish(
                packageName = pkg,
                text = text,
                kind = ToastKind.TEXT,
                status = status,
                ruleId = decision.ruleId,
                ruleName = decision.ruleName,
                resultText = if (status == ToastStatus.REPLACED) decision.replacement else null,
            )
            return
        }
        XposedHelpers.setAdditionalInstanceField(toast, HANDLED, true)
        val context = try {
            XposedHelpers.callMethod(toast, "getContext") as? Context
        } catch (_: Throwable) {
            try {
                XposedHelpers.getObjectField(toast, "mContext") as? Context
            } catch (_: Throwable) {
                null
            }
        }
        val pkg = context?.packageName ?: return
        val text = ToastArgParser.collectViewText(view).ifBlank {
            try {
                (XposedHelpers.getObjectField(toast, "mText") as? CharSequence)?.toString()
            } catch (_: Throwable) {
                null
            }
        }.orEmpty()
        val decision = HookRuntime.current().decide(pkg, text)
        var status = decision.status
        when (decision.status) {
            ToastStatus.BLOCKED -> HookRuntime.cancel(param)
            ToastStatus.REPLACED -> {
                val replacement = decision.replacement.orEmpty()
                val applied = ToastArgParser.replaceViewText(view, replacement)
                if (!applied) {
                    HookRuntime.cancel(param)
                    status = ToastStatus.BLOCKED
                }
            }
            ToastStatus.PASSED, ToastStatus.OBSERVED -> Unit
        }
        HookRuntime.publish(
            packageName = pkg,
            text = text,
            kind = ToastKind.CUSTOM_VIEW,
            status = status,
            ruleId = decision.ruleId,
            ruleName = decision.ruleName,
            resultText = if (status == ToastStatus.REPLACED) decision.replacement else null,
        )
    }

    private fun applyReplacement(
        param: XC_MethodHook.MethodHookParam,
        textArgIndex: Int,
        replacement: String,
    ): Boolean {
        if (textArgIndex >= 0 && param.args != null && textArgIndex < param.args.size) {
            param.args[textArgIndex] = replacement
            return true
        }
        return false
    }

    private fun frameState(): Frame {
        val existing = frames.get()
        if (existing != null) return existing
        val created = Frame()
        frames.set(created)
        return created
    }

    private class Frame {
        var packageName: String? = null
        var sawText: Boolean = false
        var decided: Boolean = false
    }

    private fun isEnqueueToastName(name: String): Boolean {
        if (name.startsWith("cancel") || name.startsWith("get") || name.startsWith("set")) return false
        val enqueue = name.contains("enqueue", ignoreCase = true)
        val toast = name.contains("Toast", ignoreCase = true) || name.contains("toast")
        return enqueue && toast
    }

    private fun guard(where: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            try {
                XposedBridge.log("ToastBlocker crash @$where")
                XposedBridge.log(t)
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val DEPTH_NMS = "toast_blocker_nms"
        private const val HANDLED = "tb_toast"
        private val frames = ThreadLocal<Frame>()
        private val toastHooked = AtomicBoolean(false)

        private val SYSTEM_UI_TOAST = listOf(
            "com.android.systemui.toast.ToastUI",
            "com.oplus.systemui.toast.OplusToastUI",
            "com.oplusos.systemui.toast.OplusToastUI",
            "com.coloros.systemui.toast.ColorToastUI",
        )

        private val NMS_CANDIDATES = listOf(
            "com.android.server.notification.NotificationManagerService",
            "com.oplus.server.notification.OplusNotificationManagerService",
            "com.coloros.server.notification.ColorNotificationManagerService",
            "com.color.server.notification.ColorNotificationManagerService",
        )
    }
}
