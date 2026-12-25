package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.GpsPrecisionApp
import com.example.ui.viewmodel.GpsViewModel
import com.example.util.AppLocaleHelper

class MainActivity : ComponentActivity() {

    private val gpsViewModel: GpsViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GpsPrecisionApp(viewModel = gpsViewModel)
        }
    }
}
