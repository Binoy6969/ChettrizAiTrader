package com.chettriz.aitrader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.chettriz.aitrader.ui.ChettrizTheme
import com.chettriz.aitrader.ui.TraderApp
import com.chettriz.aitrader.ui.TraderViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val traderViewModel = ViewModelProvider(this)[TraderViewModel::class.java]
        setContent {
            ChettrizTheme {
                TraderApp(traderViewModel)
            }
        }
    }
}
