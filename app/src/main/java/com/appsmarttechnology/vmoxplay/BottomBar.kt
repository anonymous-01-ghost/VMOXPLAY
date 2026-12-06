package com.appsmarttechnology.vmoxplay

import android.app.Activity
import android.content.Intent
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Barra inferior compartida: un botón por pantalla (Inicio, Películas…). */
object BottomBar {

    fun bind(activity: Activity, current: String) {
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
