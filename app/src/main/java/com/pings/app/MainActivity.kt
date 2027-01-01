package com.pings.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pings.app.ui.PingsApp
import com.pings.app.ui.PingsViewModel
import com.pings.app.ui.theme.PingsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PingsTheme {
                val vm: PingsViewModel = viewModel()
                PingsApp(vm)
            }
        }
    }
}
