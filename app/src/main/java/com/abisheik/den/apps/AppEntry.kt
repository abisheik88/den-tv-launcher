package com.abisheik.den.apps

/** A launchable app. [component] is a flattened ComponentName, so the model stays plain Kotlin for JVM tests. */
data class AppEntry(
    val packageName: String,
    val label: String,
    val component: String,
    val leanback: Boolean,
    val userInstalled: Boolean,
)
