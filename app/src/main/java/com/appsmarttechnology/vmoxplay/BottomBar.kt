package com.appsmarttechnology.vmoxplay

import android.app.Activity
import android.content.Intent
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Barra inferior compartida: un botón por pantalla (Inicio, Películas…). */
object BottomBar {

    fun bind(activity: Activity, current: String) {
        // La barra del sistema (gestos/botones) tapaba la barra de la app: se suma su alto.
        val bar = activity.findViewById<android.view.View>(R.id.bottomBar)
        val basePaddingBottom = bar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(bar) { view, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            ).bottom
            val navId = view.resources.getIdentifier("navigation_bar_height", "dimen", "android")
            val fallback = if (navId > 0) view.resources.getDimensionPixelSize(navId) else 0
            val extra = if (systemBars > 0) systemBars else fallback
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, basePaddingBottom + extra)
            insets
        }
        ViewCompat.requestApplyInsets(bar)

        val home = activity.findViewById<TextView>(R.id.tabHome)
        val movies = activity.findViewById<TextView>(R.id.tabMovies)
        val series = activity.findViewById<TextView>(R.id.tabSeries)
        val doramas = activity.findViewById<TextView>(R.id.tabDoramas)
        val animes = activity.findViewById<TextView>(R.id.tabAnimes)

        val accent = ContextCompat.getColor(activity, R.color.accent)
        val muted = ContextCompat.getColor(activity, R.color.text_muted)
        listOf(
            "home" to home,
            "movie" to movies,
            "serie" to series,
            "dorama" to doramas,
            "anime" to animes
        ).forEach { (kind, view) ->
            view.setTextColor(if (kind == current) accent else muted)
        }

        home.setOnClickListener {
            activity.startActivity(Intent(activity, HomeActivity::class.java))
            activity.finish()
        }
        movies.setOnClickListener { open(activity, current, "movie", "Películas") }
        series.setOnClickListener { open(activity, current, "serie", "Series") }
        doramas.setOnClickListener { open(activity, current, "dorama", "Doramas") }
        animes.setOnClickListener { open(activity, current, "anime", "Animes") }
    }

    private fun open(activity: Activity, current: String, kind: String, title: String) {
        if (current == kind) return
        activity.startActivity(
            Intent(activity, CatalogActivity::class.java)
                .putExtra(CatalogActivity.EXTRA_KIND, kind)
                .putExtra(CatalogActivity.EXTRA_TITLE, title)
        )
        activity.finish()
    }
}
