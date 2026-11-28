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

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import be.cuypers_ghys.gaai.data.ChargingSession
import be.cuypers_ghys.gaai.data.ChargingSessionRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SessionHistoryRow(
  val id: Int,
  val date: String,
  val startTime: String,
  val stopTime: String,
  val duration: String,
  val energyKwh: String,
)

data class SessionHistoryUiState(
  val rows: List<SessionHistoryRow> = emptyList(),
  val sessionCount: Int = 0,
  val totalEnergyKwh: String = "",
)

fun formatEnergyKwh(energyWh: Long, locale: Locale): String =
  String.format(locale, "%.2f kWh", energyWh / 1000.0)

fun formatDuration(durationSec: Long): String {
  val minutes = durationSec / 60
  return "%d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
}

fun formatSessionDate(epochSec: Long, zoneId: ZoneId): String =
  Instant.ofEpochSecond(epochSec).atZone(zoneId).format(DateTimeFormatter.ISO_LOCAL_DATE)

fun formatSessionTime(epochSec: Long, zoneId: ZoneId): String =
  Instant.ofEpochSecond(epochSec).atZone(zoneId).format(DateTimeFormatter.ofPattern("HH:mm"))

class SessionHistoryViewModel(
  savedStateHandle: SavedStateHandle,
  repository: ChargingSessionRepository,
  locale: Locale = Locale.getDefault(),
  zoneId: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
  private val deviceSn: String =
    checkNotNull(savedStateHandle[SessionHistoryDestination.DEVICE_SN_ARG])

  val uiState: StateFlow<SessionHistoryUiState> = repository.observeAll()
    .map { sessionsToUiState(it.filter { session -> session.deviceSn == deviceSn }, locale, zoneId) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), sessionsToUiState(emptyList(), locale, zoneId))
}

internal fun sessionsToUiState(
  sessions: List<ChargingSession>,
  locale: Locale,
  zoneId: ZoneId,
): SessionHistoryUiState {
  val rows = sessions.sortedByDescending { it.startEpochSec }.map { session ->
    SessionHistoryRow(
      id = session.id,
      date = formatSessionDate(session.startEpochSec, zoneId),
      startTime = formatSessionTime(session.startEpochSec, zoneId),
      stopTime = formatSessionTime(session.stopEpochSec, zoneId),
      duration = formatDuration(session.durationSec),
      energyKwh = formatEnergyKwh(session.energyWh, locale),
    )
  }
  return SessionHistoryUiState(rows, rows.size, formatEnergyKwh(sessions.sumOf { it.energyWh }, locale))
}
