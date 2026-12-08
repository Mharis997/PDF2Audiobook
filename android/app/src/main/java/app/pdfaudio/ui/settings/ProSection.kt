package app.pdfaudio.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfaudio.billing.BillingRepository
import kotlinx.coroutines.launch

@Composable
fun ProSection(billing: BillingRepository) {
    val pro by billing.isPro.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    Column {
        Text("PDF Audio Pro", style = MaterialTheme.typography.titleMedium)
        if (pro) {
            Text("Pro is active: up to 100 cloud summaries a month and batch export.")
        } else {
            Text("Get up to 100 cloud summaries a month and export several PDFs at once.")
            Row {
                Button(onClick = { activity?.let(billing::launchPurchase) }) { Text("Get Pro") }
                TextButton(onClick = { scope.launch { billing.restore() } }) { Text("Restore purchase") }
            }
        }
    }
}
