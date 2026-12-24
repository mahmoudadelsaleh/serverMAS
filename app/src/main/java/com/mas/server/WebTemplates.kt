package com.mas.server

object WebTemplates {
    fun loginPage(title: String, mode: ThemeMode, allowGuest: Boolean, err: String? = null) =
        """<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>$title</title></head><body><h2>$title</h2><form method="post" action="/login"><input name="username" required><input name="password" type="password" required><button>دخول</button></form></body></html>""".trimIndent()

    fun portalPage(title: String, mode: ThemeMode, user: String, items: List<MediaItem>) =
        """<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><title>$title</title></head><body><h3>$title (${mode.labelAr}) - $user</h3></body></html>""".trimIndent()
}