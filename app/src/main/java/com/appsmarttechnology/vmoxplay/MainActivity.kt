package com.appsmarttechnology.vmoxplay

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.appsmarttechnology.vmoxplay.ui.home.HomeScreen
import com.appsmarttechnology.vmoxplay.ui.theme.VMOXPLAYTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VMOXPLAYTheme {
                HomeScreen()
            }
        }
    }
}
