package ru.nickstokes215.toastnotificationsblocker

import android.app.Application
import ru.nickstokes215.toastnotificationsblocker.store.Repository

class ToastBlockerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (getProcessName() != packageName) return
        Repository.get(this)
    }
}
