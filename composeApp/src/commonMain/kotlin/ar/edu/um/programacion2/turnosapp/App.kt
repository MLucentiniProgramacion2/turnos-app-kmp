package ar.edu.um.programacion2.turnosapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
fun App(container: AppContainer) {
    CompositionLocalProvider(LocalAppContainer provides container) {
        MaterialTheme {
            Box(
                modifier = Modifier.fillMaxSize().safeContentPadding(),
                contentAlignment = Alignment.Center
            ) {
                Text("Turnos")
            }
        }
    }
}
