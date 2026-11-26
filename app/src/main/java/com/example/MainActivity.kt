package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.GpsPrecisionApp
import com.example.ui.viewmodel.GpsViewModel

class MainActivity : ComponentActivity() {

    private val gpsViewModel: GpsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GpsPrecisionApp(viewModel = gpsViewModel)
        }
    }
}
