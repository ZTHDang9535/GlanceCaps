package io.github.odlaver.tepi

import android.view.View

// Apps whose own pop-ups would double Tepi's
class BannerApps : Page() {
    private var again = false

    override fun onResume() {
        super.onResume()
        if (again) rebuild()
        again = true
    }

    override fun build() {
        header(getString(R.string.banner_apps))
        val name = Banners.switchName(this)
        note(getString(R.string.banner_apps_intro, name))
        if (!Banners.exact) note(getString(R.string.banner_apps_oem, Oem.name, name))
        val (on, off) = Banners.apps(prefs).filter { AppFilter.allowed(prefs, it.pkg) }.partition { it.peek }
        if (on.isEmpty() && off.isEmpty()) { group().addView(small(getString(R.string.banner_apps_empty)).apply { setPadding(dpi(16f), dpi(18f), dpi(16f), dpi(18f)) }); return }
        for ((title, apps) in listOf(R.string.banner_still_on to on, R.string.banner_now_off to off)) {
            if (apps.isEmpty()) continue
            label(getString(title))
            val g = group()
            for (app in apps) {
                val detail = getString(if (!Banners.exact) R.string.banner_check else if (app.peek) R.string.banner_on else R.string.banner_off, name)
                row(g, appName(app.pkg), detail, button(getString(R.string.change), app === on.firstOrNull()) { Banners.open(this, app) }, lead = face(app.pkg), key = app.pkg)
            }
        }
    }

    private fun face(pkg: String) = View(this).apply { background = try { packageManager.getApplicationIcon(pkg) } catch (_: Exception) { IconDrawable(Icon.Chat, ink, dpi(34f), fill, dp(10f)) } }

    private fun appName(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }
}
