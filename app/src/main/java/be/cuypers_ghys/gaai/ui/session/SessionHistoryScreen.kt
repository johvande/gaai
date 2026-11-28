/*
 * Project Gaai: one app to control the Nexxtender chargers.
 * Copyright © 2024, Frank HJ Cuypers
 * Copyright © 2026, Johan Vandewalle
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU Affero General Public License as published by the Free Software Foundation,
 * either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License along with this program.
 * If not, see <http://www.gnu.org/licenses/>.
 */

package be.cuypers_ghys.gaai.ui.session

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import be.cuypers_ghys.gaai.R
import be.cuypers_ghys.gaai.data.SessionCsvWriter
import be.cuypers_ghys.gaai.ui.AppViewModelProvider
import be.cuypers_ghys.gaai.ui.GaaiTopAppBar
import be.cuypers_ghys.gaai.ui.navigation.NavigationDestination
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

object SessionHistoryDestination : NavigationDestination {
  override val route = "session_history"
  override val titleRes = R.string.session_history_title
  const val DEVICE_SN_ARG = "deviceSn"
  val routeWithArgs = "$route/{$DEVICE_SN_ARG}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionHistoryScreen(
  onNavigateUp: () -> Unit,
  viewModel: SessionHistoryViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val priceState by viewModel.priceUiState.collectAsStateWithLifecycle()
  var showSettings by rememberSaveable { mutableStateOf(false) }
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val emptyExportMessage = stringResource(R.string.session_history_export_empty)
  val failedExportMessage = stringResource(R.string.session_history_export_failed)
  val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    scope.launch {
      when (val result = viewModel.exportCsv { context.contentResolver.openOutputStream(uri) }) {
        is CsvExportResult.Failed -> snackbarHostState.showSnackbar(failedExportMessage)
        is CsvExportResult.Written -> if (result.sessionCount == 0) {
          snackbarHostState.showSnackbar(emptyExportMessage)
        }
      }
    }
  }
  BackHandler(showSettings) { showSettings = false }
  Scaffold(
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      GaaiTopAppBar(
        title = stringResource(if (showSettings) R.string.price_settings_title else SessionHistoryDestination.titleRes),
        canNavigateUp = true,
        navigateUp = { if (showSettings) showSettings = false else onNavigateUp() },
        actions = {
          if (!showSettings) {
            IconButton(onClick = { createCsv.launch(SessionCsvWriter.fileName(ZonedDateTime.now())) }) {
              Icon(Icons.Filled.FileDownload, contentDescription = stringResource(R.string.session_history_export))
            }
            IconButton(onClick = { showSettings = true }) {
              Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.price_settings_title))
            }
          }
        },
      )
    }
  ) { innerPadding ->
    if (showSettings) {
      Column(Modifier.padding(innerPadding).padding(16.dp).fillMaxWidth()) {
        OutlinedTextField(
          value = priceState.draft,
          onValueChange = viewModel::onPriceDraftChange,
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.price_per_kwh_label)) },
          supportingText = {
            Text(stringResource(if (priceState.error) R.string.price_per_kwh_invalid else R.string.price_per_kwh_default_hint))
          },
          isError = priceState.error,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
        )
        Button(onClick = viewModel::savePrice, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
          Text(stringResource(R.string.save_action))
        }
        TextButton(onClick = viewModel::resetPriceToDefault, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.price_per_kwh_reset))
        }
      }
    } else {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(innerPadding).fillMaxSize(),
      ) {
        Text(
          text = stringResource(
            R.string.session_history_header, uiState.sessionCount, uiState.totalEnergyKwh, uiState.totalCostEur,
          ),
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(8.dp),
        )
        if (uiState.rows.isEmpty()) {
          Text(
            text = stringResource(R.string.session_history_empty),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
          )
        } else {
          LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(uiState.rows, key = { it.id }) { row ->
              Card(
                modifier = Modifier.padding(8.dp).fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
              ) {
                Column(Modifier.padding(8.dp)) {
                  Text(row.date, style = MaterialTheme.typography.titleMedium)
                  Text("${row.startTime} – ${row.stopTime}    ${row.duration}")
                  Text(row.energyKwh)
                  Text(row.costEur)
                }
              }
            }
          }
        }
      }
    }
  }
}
