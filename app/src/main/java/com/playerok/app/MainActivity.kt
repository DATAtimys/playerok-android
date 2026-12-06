package com.playerok.app

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    companion object {
        // Страница, которая открывается при запуске приложения
        private const val START_URL = "https://playerok.com/profile/TmSHOP1/products"

        // Сайт открывается именно в Google Chrome (если он установлен)
        private const val CHROME_PACKAGE = "com.android.chrome"
    }

    private var tabRequested = false
    private var leftForTab = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.openButton).setOnClickListener { openSite() }

        // Сразу открываем сайт в Chrome внутри приложения
        if (savedInstanceState == null) openSite()
    }

    private fun openSite() {
        val colors = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(ContextCompat.getColor(this, R.color.playerok_blue))
            .setNavigationBarColor(ContextCompat.getColor(this, R.color.playerok_blue))
            .build()

        val tab = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colors)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()

        val uri = Uri.parse(START_URL)
        tabRequested = true
        try {
            // Сначала пробуем именно Chrome
            tab.intent.setPackage(CHROME_PACKAGE)
            tab.launchUrl(this, uri)
        } catch (e: Exception) {
            try {
                // Chrome не найден — берём браузер по умолчанию
                tab.intent.setPackage(null)
                tab.launchUrl(this, uri)
            } catch (e2: Exception) {
                tabRequested = false
                findViewById<TextView>(R.id.messageText).apply {
                    text = getString(R.string.no_browser)
                    visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (tabRequested) leftForTab = true
    }

    override fun onRestart() {
        super.onRestart()
        // Вкладку закрыли (крестик или «Назад») — закрываем и приложение
        if (leftForTab) {
            leftForTab = false
            tabRequested = false
            finish()
        }
    }
}
