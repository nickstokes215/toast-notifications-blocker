package ru.nickstokes215.toastnotificationsblocker

object Ids {
    const val PACKAGE = "ru.nickstokes215.toastnotificationsblocker"
    const val PREFS = "toast_blocker_config"
    const val KEY_JSON = "config_json"
    const val KEY_VERSION = "version"
    const val SYSTEM_DIR = "/data/system/toast_blocker"
    const val CONFIG_FILE = "/data/system/toast_blocker/config.json"
    const val LOG_FILE = "/data/system/toast_blocker/log.json"
    const val HITS_FILE = "/data/system/toast_blocker/hits.json"
    const val AUTHORITY = "ru.nickstokes215.toastnotificationsblocker.config"
    const val ACTION_LOG = "ru.nickstokes215.toastnotificationsblocker.action.LOG_EVENT"
    const val ACTION_DUMP = "ru.nickstokes215.toastnotificationsblocker.action.LOG_DUMP"
    const val ACTION_REQUEST_DUMP = "ru.nickstokes215.toastnotificationsblocker.action.REQUEST_LOG_DUMP"
    const val HEARTBEAT = "toast_blocker_heartbeat"
    const val DIAG = "toast_blocker_diag"
    const val LOG_NAME = "toast_log.json"
    /** Фиксированный путь резервной копии конфига на общей памяти. */
    const val BACKUP_FILE = "/sdcard/Backup/ToastNotificationsBlocker.json"
}
