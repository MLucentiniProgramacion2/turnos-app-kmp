package ar.edu.um.programacion2.turnosapp.account.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.core.ui.LoadingButton
import ar.edu.um.programacion2.turnosapp.main.LocalMainTabViewModels
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabOptions

/** Pestaña Cuenta: quién está conectado y "Cerrar sesión" (CU-03) y, debajo, el estado del catálogo (CU-11). */
object AccountTab : Tab {
    override val options: TabOptions
        @Composable
        get() {
            val icon = rememberVectorPainter(Icons.Default.AccountCircle)
            return remember { TabOptions(index = 2u, title = "Cuenta", icon = icon) }
        }

    @Composable
    override fun Content() {
        // Lo crea MainScreen, como el de Buscar (DPA-15). Igual pide la cuenta y el estado del catálogo cada vez que
        // aparece (DPA-16, CU-11).
        val viewModel = LocalMainTabViewModels.current.account
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        // Una vez por aparición, no en cada recomposición: LaunchedEffect(Unit) corre cuando la pestaña entra en la
        // composición (al elegirla, al volver a ella o al recrearse la actividad), y no cuando solo se redibuja.
        LaunchedEffect(Unit) { viewModel.onOpened() }

        AccountContent(
            state = state,
            onRetry = viewModel::onRetry,
            onLogout = viewModel::onLogout,
            onRefreshCatalogStatus = viewModel::onRefreshCatalogStatus,
        )
    }
}

@Composable
private fun AccountContent(
    state: AccountUiState,
    onRetry: () -> Unit,
    onLogout: () -> Unit,
    onRefreshCatalogStatus: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when {
            state.account != null -> {
                AccountCard(state.account)
                if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        state.errorMessage?.let { ErrorNotice(message = it, onRetry = onRetry) }

        // Siempre habilitado: cerrar sesión no depende de la cuenta (CU-03).
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
            Text("Cerrar sesión")
        }

        CatalogStatusSection(state = state, onRefresh = onRefreshCatalogStatus)
    }
}

/**
 * CU-11: el estado del catálogo, debajo de la cuenta y de "Cerrar sesión". Su error no tapa el resto de la pestaña
 * (2a). Los textos salen de [catalogStatusText]; acá solo se dibujan.
 */
@Composable
private fun CatalogStatusSection(state: AccountUiState, onRefresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Estado del catálogo", style = MaterialTheme.typography.titleMedium)
        val status = state.catalogStatus
        when {
            status != null -> CatalogStatusCard(catalogStatusText(status))
            state.isCatalogStatusLoading ->
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        state.catalogStatusError?.let { ErrorNotice(message = it, onRetry = onRefresh) }
        if (state.catalogStatusError == null) {
            LoadingButton(text = "Actualizar", loading = state.isCatalogStatusLoading, onClick = onRefresh)
        }
    }
}

@Composable
private fun CatalogStatusCard(text: CatalogStatusText) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text.summary, style = MaterialTheme.typography.titleMedium)
            text.checkedAt?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (text.syncing) {
                Text(
                    SYNCING_TEXT,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            text.published?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            text.lastSuccess?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            text.lastError?.let {
                // Vigente, en el color de error; ya resuelto, apagado (CU-11, paso 3).
                val color = if (text.lastErrorResolved) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                }
                Text(it, style = MaterialTheme.typography.bodyMedium, color = color)
            }
        }
    }
}

@Composable
private fun AccountCard(account: Account) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Usuario", style = MaterialTheme.typography.labelMedium)
            Text(account.login, style = MaterialTheme.typography.titleMedium)
            displayName(account)?.let { name ->
                Text("Nombre", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                Text(name, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
