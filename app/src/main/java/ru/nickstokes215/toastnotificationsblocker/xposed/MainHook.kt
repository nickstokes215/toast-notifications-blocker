package ru.nickstokes215.toastnotificationsblocker.xposed

import android.content.Context
import android.os.Binder
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.model.Decision
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus

class MainHook : IXposedHookZygoteInit, IXposedHookLoadPackage {

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam?) {
        // nothing heavy here
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            "android" -> {
                hookNotificationManagerService(lpparam)
                hookToastShow(lpparam)
            }
            "com.android.systemui", "com.oplus.systemui" -> {
                hookSystemUiShowToast(lpparam)
                try {
                    val ctx = XposedHelpers.callStaticMethod(
                        XposedHelpers.findClass("android.app.ActivityThread", lpparam.classLoader),
                        "currentApplication",
                    ) as? Context
                    HookRuntime.setSystemContext(ctx)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun hookNotificationManagerService(lpparam: XC_LoadPackage.LoadPackageParam) {
        val candidates = listOf(
            "com.android.server.notification.NotificationManagerService",
            "com.android.server.notification.NotificationManagerService\$BinderService",
        )
        for (name in candidates) {
            try {
                val clazz = XposedHelpers.findClass(name, lpparam.classLoader)
                for (method in clazz.declaredMethods) {
                    if (method.name.contains("enqueueToast", ignoreCase = true) ||
                        method.name.contains("enqueue", ignoreCase = true) &&
                        method.parameterTypes.any { it.name.contains("Toast") }
                    ) {
                        XposedBridge.hookMethod(method, object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                try {
                                    val pkg = extractPackage(param.args) ?: return
                                    val text = extractText(param.args)
                                    val decision = HookRuntime.decide(pkg, text)
                                    HookRuntime.logEvent(pkg, text, decision)
                                    when (decision.status) {
                                        ToastStatus.BLOCKED -> {
                                            param.result = if (method.returnType == Boolean::class.javaPrimitiveType) false else null
                                        }
                                        ToastStatus.REPLACED -> {
                                            replaceTextArg(param.args, decision.replacement)
                                        }
                                        else -> {}
                                    }
                                } catch (t: Throwable) {
                                    XposedBridge.log(t)
                                }
                            }
                        })
                        XposedBridge.log("TNB: hooked NMS $name.${method.name}")
                    }
                }
            } catch (_: Throwable) {
            }
        }
        // Oplus / Color variants
        for (name in oplusNmsNames()) {
            try {
                val clazz = XposedHelpers.findClass(name, lpparam.classLoader)
                for (method in clazz.declaredMethods) {
                    if (method.name.contains("enqueue", ignoreCase = true)) {
                        XposedBridge.hookMethod(method, object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                try {
                                    val pkg = extractPackage(param.args) ?: return
                                    val text = extractText(param.args)
                                    val decision = HookRuntime.decide(pkg, text)
                                    HookRuntime.logEvent(pkg, text, decision)
                                    if (decision.status == ToastStatus.BLOCKED) {
                                        param.result = if (method.returnType == Boolean::class.javaPrimitiveType) false else null
                                    } else if (decision.status == ToastStatus.REPLACED) {
                                        replaceTextArg(param.args, decision.replacement)
                                    }
                                } catch (t: Throwable) {
                                    XposedBridge.log(t)
                                }
                            }
                        })
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun hookToastShow(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val toastClass = XposedHelpers.findClass("android.widget.Toast", lpparam.classLoader)
            XposedHelpers.findAndHookMethod(
                toastClass,
                "show",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val toast = param.thisObject as? Toast ?: return
                            val pkg = try {
                                val ctx = XposedHelpers.getObjectField(toast, "mContext") as? Context
                                ctx?.packageName
                            } catch (_: Throwable) {
                                null
                            } ?: Binder.getCallingUid().toString()
                            val text = try {
                                val tn = XposedHelpers.getObjectField(toast, "mTN")
                                val next = XposedHelpers.getObjectField(tn, "mNextView")
                                // fallback to getText if available
                                XposedHelpers.callMethod(toast, "getText")?.toString()
                            } catch (_: Throwable) {
                                null
                            }
                            val decision = HookRuntime.decide(pkg, text)
                            HookRuntime.logEvent(pkg, text, decision)
                            if (decision.status == ToastStatus.BLOCKED) {
                                param.result = null
                            }
                        } catch (t: Throwable) {
                            XposedBridge.log(t)
                        }
                    }
                },
            )
            XposedBridge.log("TNB: hooked Toast.show")
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }

    private fun hookSystemUiShowToast(lpparam: XC_LoadPackage.LoadPackageParam) {
        val names = listOf(
            "com.android.systemui.toast.ToastUI",
            "com.android.systemui.statusbar.policy.ToastController",
            "com.oplus.systemui.toast.OplusToastUI",
        )
        for (name in names) {
            try {
                val clazz = XposedHelpers.findClass(name, lpparam.classLoader)
                for (method in clazz.declaredMethods) {
                    if (!method.name.contains("show", ignoreCase = true) &&
                        !method.name.contains("display", ignoreCase = true)
                    ) continue
                    XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            try {
                                val pkg = extractPackage(param.args) ?: "com.android.systemui"
                                val text = extractText(param.args)
                                // Even with null text: still decide (app-block can hide empty toasts)
                                val decision = HookRuntime.decide(pkg, text)
                                HookRuntime.logEvent(pkg, text, decision)
                                if (decision.status == ToastStatus.BLOCKED) {
                                    param.result = null
                                } else if (decision.status == ToastStatus.REPLACED && decision.replacement != null) {
                                    replaceTextArg(param.args, decision.replacement)
                                }
                            } catch (t: Throwable) {
                                XposedBridge.log(t)
                            }
                        }
                    })
                    XposedBridge.log("TNB: hooked SystemUI $name.${method.name}")
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun extractPackage(args: Array<Any?>?): String? {
        if (args == null) return null
        for (a in args) {
            when (a) {
                is String -> if (a.contains('.') && !a.contains(' ')) return a
                is Context -> return a.packageName
            }
        }
        // Binder calling package as fallback
        return try {
            val uid = Binder.getCallingUid()
            // cannot resolve without context; leave unknown
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractText(args: Array<Any?>?): String? {
        if (args == null) return null
        for (a in args) {
            when (a) {
                is CharSequence -> return a.toString()
                is String -> if (!a.contains('.')) return a
            }
        }
        return null
    }

    private fun replaceTextArg(args: Array<Any?>?, replacement: String?) {
        if (args == null || replacement == null) return
        for (i in args.indices) {
            val a = args[i]
            if (a is CharSequence || a is String) {
                args[i] = replacement
                return
            }
        }
    }

    private fun oplusNmsNames(): List<String> = listOf(
        "com.android.server.notification.OplusNotificationManagerService",
        "com.oplus.server.notification.OplusNotificationManagerService",
        "com.color.server.notification.ColorNotificationManagerService",
    )
}
