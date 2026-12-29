package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AppContainer
import com.example.core.configureAppCheck
import com.example.ui.AppRoot
import com.example.ui.theme.TarjumanTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.ReaderViewModel
import com.example.viewmodel.SourcesViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val container = AppContainer(applicationContext)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(container) as T
                    modelClass.isAssignableFrom(SourcesViewModel::class.java) -> SourcesViewModel(container) as T
                    modelClass.isAssignableFrom(ReaderViewModel::class.java) -> ReaderViewModel(container) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }

        setContent {
            val mainVm: MainViewModel = viewModel(factory = factory)
            val sourcesVm: SourcesViewModel = viewModel(factory = factory)
            val readerVm: ReaderViewModel = viewModel(factory = factory)
            val prefs by mainVm.preferences.collectAsStateWithLifecycle()

            TarjumanTheme(themeMode = prefs.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp
                        AppRoot(
                            mainViewModel = mainVm,
                            sourcesViewModel = sourcesVm,
                            readerViewModel = readerVm,
                            useNavigationRail = useRail
                        )
                    }
                }
            }
        }
    }
}
