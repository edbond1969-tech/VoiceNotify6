package ru.ebond.voicenotify

data class AppInfo(
    val packageName: String,
    val appName: String,
    var isChecked: Boolean,
    var selectedContactsOnly: Boolean = false
)