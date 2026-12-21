package com.toastblocker

import android.app.Application
import com.toastblocker.store.Repository

class ToastBlockerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (getProcessName() != packageName) return
        Repository.get(this)
    }
}
