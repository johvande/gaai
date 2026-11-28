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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import be.cuypers_ghys.gaai.R
import be.cuypers_ghys.gaai.ui.AppViewModelProvider
import be.cuypers_ghys.gaai.ui.GaaiTopAppBar
import be.cuypers_ghys.gaai.ui.navigation.NavigationDestination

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
  Scaffold(
    topBar = {
      GaaiTopAppBar(
        title = stringResource(SessionHistoryDestination.titleRes),
        canNavigateUp = true,
        navigateUp = onNavigateUp,
      )
    }
  ) { innerPadding ->
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(innerPadding).fillMaxSize(),
    ) {
      Text(
        text = stringResource(R.string.session_history_header, uiState.sessionCount, uiState.totalEnergyKwh),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(8.dp),
      )
      if (uiState.rows.isEmpty()) {
        Text(
          text = stringResource(R.string.session_history_empty),
          textAlign = TextAlign.Center,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(16.dp),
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
              }
            }
          }
        }
      }
    }
  }
}
