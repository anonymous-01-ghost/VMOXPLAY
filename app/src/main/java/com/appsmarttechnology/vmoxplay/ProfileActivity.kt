package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Pantalla de perfil: aquí viven Descargas y Mi lista. */
class ProfileActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        findViewById<TextView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnDownloads).setOnClickListener {
            openMain("downloads")
        }
        findViewById<TextView>(R.id.btnMyList).setOnClickListener {
            openMain("mylist")
        }
    }

    private fun openMain(tab: String) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(MainActivity.EXTRA_TAB, tab)
        )
    }
}
