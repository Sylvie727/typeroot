package dev.typeroot.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.typeroot.app.ui.MainViewModel
import dev.typeroot.app.ui.screens.HomeScreen
import dev.typeroot.app.ui.theme.TypeRootTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TypeRootTheme {
                HomeScreen(viewModel = viewModel)
            }
        }
    }
}
