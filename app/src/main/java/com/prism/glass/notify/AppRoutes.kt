package com.prism.glass.notify

object AppRoutes {
    class App(val pkg: String, val label: String, val type: Int)

    val APPS = listOf(
        App("com.whatsapp", "WhatsApp", 5), App("com.whatsapp.w4b", "WhatsApp Business", 5),
        App("com.google.android.gm", "Gmail", 19), App("com.instagram.android", "Instagram", 8),
        App("com.facebook.katana", "Facebook", 7), App("com.facebook.orca", "Messenger", 10),
        App("org.telegram.messenger", "Telegram", 15), App("com.twitter.android", "X", 9),
        App("com.snapchat.android", "Snapchat", 13), App("com.linkedin.android", "LinkedIn", 16),
        App("com.google.android.apps.messaging", "Messages", 3), App("com.samsung.android.messaging", "Messages", 3),
        App("com.google.android.calendar", "Calendar", 2), App("com.google.android.dialer", "Phone", 1),
        App("com.android.dialer", "Phone", 1), App("com.samsung.android.dialer", "Phone", 1),
    )

    fun find(pkg: String): App? = APPS.firstOrNull { it.pkg == pkg }
    const val OTHER = 18
}
