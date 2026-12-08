package app.pdfaudio.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.pdfaudio.AppContainer
import app.pdfaudio.ui.document.DocumentScreen
import app.pdfaudio.ui.library.LibraryScreen
import app.pdfaudio.ui.library.LibraryViewModel
import app.pdfaudio.ui.player.PlayerScreen
import app.pdfaudio.ui.settings.SettingsScreen
import app.pdfaudio.ui.summary.SummaryScreen

@Composable
fun AppNav(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "library") {
        composable("library") {
            LibraryScreen(
                vm = viewModel { LibraryViewModel(container.documents, container.billing.isPro) { container.startBatchExport(it) } },
                onOpen = { nav.navigate("doc/$it") },
                onPlayer = { nav.navigate("player") },
                onSettings = { nav.navigate("settings") },
                onUpgrade = container.billing::launchPurchase,
            )
        }
        composable("doc/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            DocumentScreen(
                vm = viewModel { container.documentViewModel(id) },
                onBack = { nav.popBackStack() },
                onPlayer = { nav.navigate("player") },
                onSummarize = { range -> nav.navigate("summary/$id/${range.first}/${range.last}") },
            )
        }
        composable("summary/{id}/{first}/{last}") { entry ->
            val args = entry.arguments
            val id = args?.getString("id").orEmpty()
            val range = (args?.getString("first")?.toIntOrNull() ?: 0)..(args?.getString("last")?.toIntOrNull() ?: 0)
            SummaryScreen(
                vm = viewModel { container.summaryViewModel(id, range) },
                onBack = { nav.popBackStack() },
                onPlayer = { nav.navigate("player") },
                onUpgrade = container.billing::launchPurchase,
            )
        }
        composable("player") { PlayerScreen(container.player, container.settings, onBack = { nav.popBackStack() }) }
        composable("settings") { SettingsScreen(container.settings, container.voicePack, container.billing, onBack = { nav.popBackStack() }) }
    }
}
