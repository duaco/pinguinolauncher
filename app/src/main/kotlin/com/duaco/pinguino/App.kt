package com.duaco.pinguino

import android.app.Application
import android.appwidget.AppWidgetHost
import android.os.Handler
import android.os.Looper

class App : Application() {
    override fun onCreate() {
        super.onCreate(); me = this
        store = Store(this); language = store.lang
        repo = Repo(this)
        casa = Casa(this)
        ventas = Ventas(this)
        sudoku = Sudoku(this)
        updates = Updates(this)
        host = AppWidgetHost(this, HOST_ID)
        audio = getSystemService(android.media.AudioManager::class.java)
        WidgetFlow.sweep()
        repo.start()
    }

    companion object {
        const val HOST_ID = 0x0D0A
        lateinit var me: App
        lateinit var store: Store
        lateinit var repo: Repo
        lateinit var casa: Casa
        lateinit var ventas: Ventas
        lateinit var sudoku: Sudoku
        /** Se leen del disco la primera vez que hacen falta. */
        val notas by lazy { Notas(me) }
        lateinit var updates: Updates
        /** La pantalla de inicio, si está viva. */
        var live: java.lang.ref.WeakReference<HomeActivity>? = null
        /** Un atajo pedido desde fuera; lo cumple el inicio al aparecer. */
        var pending: String? = null
        val undo = Undo()
        lateinit var host: AppWidgetHost
        lateinit var audio: android.media.AudioManager
        val main = Handler(Looper.getMainLooper())
    }
}
