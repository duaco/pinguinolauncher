package com.duaco.pinguino

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.PinItemRequest
import android.os.Bundle
import android.view.Gravity

/** "Agregar a la pantalla de inicio" pedido por otra app: un widget de Claude, un atajo web, un chat… */
class PinActivity : Activity() {
    private lateinit var flow: WidgetFlow

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        flow = WidgetFlow(this)
        val req = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        if (req == null || !req.isValid) return finish()
        val widget = req.requestType == PinItemRequest.REQUEST_TYPE_APPWIDGET
        val name = if (widget) req.getAppWidgetProviderInfo(this)?.loadLabel(packageManager) else req.shortcutInfo?.shortLabel?.toString()
        val ui = Ui(this, currentTheme(this))
        paintBars(window, ui.t)
        setContentView(ui.col(
            ui.label(if (widget) tr("nuevo widget", "new widget") else tr("nuevo atajo", "new shortcut"), ui.t.accent),
            ui.tv(name ?: tr("sin nombre", "unnamed"), 28f).apply { maxLines = 3; setPadding(0, ui.dp(10), 0, ui.dp(8)) },
            ui.tv(if (widget) tr("Irá arriba del panel.", "It goes at the top of the panel.") else tr("Irá a tus apps del inicio.", "It goes with your home apps."), 14f, ui.t.dim),
            ui.row(ui.block(tr("agregar", "add")) { accept(req, widget) }, ui.block(tr("cancelar", "cancel"), false) { finish() }.apply { layoutParams = lp(WRAP, WRAP, l = ui.dp(12)) })
                .apply { setPadding(0, ui.dp(28), 0, 0) },
        ).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(28), 0, ui.dp(28), 0); setBackgroundColor(ui.t.bg) })
    }

    private fun accept(req: PinItemRequest, widget: Boolean) {
        if (!req.isValid) return finish()
        if (!widget) {
            val s = req.shortcutInfo
            if (s != null && req.accept()) {
                val serial = getSystemService(android.os.UserManager::class.java).getSerialNumberForUser(s.userHandle)
                App.store.favs = App.store.favs.orEmpty() + "s:${s.`package`}/${s.id}#$serial"
                App.repo.reload()
            }
            return finish()
        }
        val info = req.getAppWidgetProviderInfo(this) ?: return finish()
        flow.start(info, false) { id ->
            if (id != null) {
                if (req.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) })) WidgetFlow.save(this, id)
                else App.host.deleteAppWidgetId(id)
            }
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) { super.onActivityResult(req, res, data); flow.onResult(req, res) }
}
