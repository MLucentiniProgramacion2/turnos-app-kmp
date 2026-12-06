package ar.edu.um.programacion2.turnosapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import ar.edu.um.programacion2.turnosapp.core.config.ApiConfig

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val container = (application as TurnosApplication).container
        setContent {
            App(container)
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    val container = remember {
        AppContainer(ApiConfig(turnosBaseUrl = "http://localhost:8080", catalogoBaseUrl = "http://localhost:8081"))
    }
    App(container)
}
