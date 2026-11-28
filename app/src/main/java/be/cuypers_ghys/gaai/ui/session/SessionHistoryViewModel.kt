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
import be.cuypers_ghys.gaai.data.DEFAULT_PRICE_PER_KWH_EUR
import be.cuypers_ghys.gaai.data.PriceSettingsRepository
import be.cuypers_ghys.gaai.data.SessionCsvWriter
import be.cuypers_ghys.gaai.data.formatCostEur
import be.cuypers_ghys.gaai.data.parsePricePerKwhEur
import be.cuypers_ghys.gaai.data.sessionCostEur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.math.BigDecimal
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
  val costEur: String,
)

data class SessionHistoryUiState(
  val rows: List<SessionHistoryRow> = emptyList(),
  val sessionCount: Int = 0,
  val totalEnergyKwh: String = "",
  val totalCostEur: String = "",
)

data class PriceSettingsUiState(
  val draft: String = DEFAULT_PRICE_PER_KWH_EUR,
  val saved: String = DEFAULT_PRICE_PER_KWH_EUR,
  val error: Boolean = false,
)

sealed class CsvExportResult {
  data class Written(val sessionCount: Int) : CsvExportResult()
  data object Failed : CsvExportResult()
}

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
  private val repository: ChargingSessionRepository,
  private val priceSettingsRepository: PriceSettingsRepository,
  locale: Locale = Locale.getDefault(),
  zoneId: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
  private val deviceSn: String =
    checkNotNull(savedStateHandle[SessionHistoryDestination.DEVICE_SN_ARG])
  private val defaultPrice = parsePricePerKwhEur(DEFAULT_PRICE_PER_KWH_EUR)!!
  private val _priceUiState = MutableStateFlow(PriceSettingsUiState())
  val priceUiState = _priceUiState.asStateFlow()

  val uiState: StateFlow<SessionHistoryUiState> = combine(
    repository.observeAll(),
    priceSettingsRepository.pricePerKwhEur,
  ) { sessions, priceRaw ->
    val price = parsePricePerKwhEur(priceRaw) ?: defaultPrice
    sessionsToUiState(sessions.filter { it.deviceSn == deviceSn }, locale, zoneId, price)
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5_000),
    sessionsToUiState(emptyList(), locale, zoneId, defaultPrice),
  )

  init {
    viewModelScope.launch {
      priceSettingsRepository.pricePerKwhEur.collect { saved ->
        _priceUiState.update { it.copy(saved = saved, draft = saved, error = false) }
      }
    }
  }

  fun onPriceDraftChange(value: String) {
    _priceUiState.update { it.copy(draft = value, error = false) }
  }

  fun savePrice() {
    val parsed = parsePricePerKwhEur(_priceUiState.value.draft)
    if (parsed == null) {
      _priceUiState.update { it.copy(error = true) }
      return
    }
    viewModelScope.launch { priceSettingsRepository.setPricePerKwhEur(parsed.toPlainString()) }
  }

  fun resetPriceToDefault() {
    viewModelScope.launch { priceSettingsRepository.setPricePerKwhEur(DEFAULT_PRICE_PER_KWH_EUR) }
  }

  suspend fun writeCsv(out: Appendable, exportZoneId: ZoneId = ZoneId.systemDefault()): Int {
    val price = parsePricePerKwhEur(priceSettingsRepository.pricePerKwhEur.first()) ?: defaultPrice
    val sessions = repository.observeAll().first().filter { it.deviceSn == deviceSn }
    SessionCsvWriter.write(out, sessions, price, exportZoneId)
    return sessions.size
  }

  suspend fun exportCsv(
    exportZoneId: ZoneId = ZoneId.systemDefault(),
    openStream: () -> OutputStream?,
  ): CsvExportResult = withContext(Dispatchers.IO) {
    try {
      val stream = openStream() ?: return@withContext CsvExportResult.Failed
      CsvExportResult.Written(OutputStreamWriter(stream, Charsets.UTF_8).use { writeCsv(it, exportZoneId) })
    } catch (_: IOException) {
      CsvExportResult.Failed
    } catch (_: SecurityException) {
      CsvExportResult.Failed
    }
  }
}

internal fun sessionsToUiState(
  sessions: List<ChargingSession>,
  locale: Locale,
  zoneId: ZoneId,
  pricePerKwhEur: BigDecimal,
): SessionHistoryUiState {
  val sorted = sessions.sortedByDescending { it.startEpochSec }
  val rowCosts = sorted.map { sessionCostEur(it.energyWh, pricePerKwhEur) }
  val rows = sorted.zip(rowCosts) { session, cost ->
    SessionHistoryRow(
      id = session.id,
      date = formatSessionDate(session.startEpochSec, zoneId),
      startTime = formatSessionTime(session.startEpochSec, zoneId),
      stopTime = formatSessionTime(session.stopEpochSec, zoneId),
      duration = formatDuration(session.durationSec),
      energyKwh = formatEnergyKwh(session.energyWh, locale),
      costEur = formatCostEur(cost, locale),
    )
  }
  val totalWh = sessions.sumOf { it.energyWh }
  val totalCost = rowCosts.fold(BigDecimal.ZERO) { acc, cost -> acc.add(cost) }
  return SessionHistoryUiState(
    rows, rows.size, formatEnergyKwh(totalWh, locale),
    formatCostEur(totalCost, locale),
  )
}
