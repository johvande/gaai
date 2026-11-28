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
import app.cash.turbine.test
import be.cuypers_ghys.gaai.data.ChargingSession
import be.cuypers_ghys.gaai.data.ChargingSessionRepository
import be.cuypers_ghys.gaai.data.DEFAULT_PRICE_PER_KWH_EUR
import be.cuypers_ghys.gaai.data.PriceSettingsRepository
import be.cuypers_ghys.gaai.data.SessionCsvWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

private const val DEVICE_SN = "2201-00001-AB"

class SessionHistoryFormattersTest {
  private val epoch = Instant.parse("2023-11-14T23:30:00Z").epochSecond

  @Test
  fun energyKwh_enRoundsHalfUpToTwoDecimals() {
    assertEquals("12.35 kWh", formatEnergyKwh(12_345L, Locale.US))
    assertEquals("0.00 kWh", formatEnergyKwh(0L, Locale.US))
  }

  @Test
  fun energyKwh_nlBeUsesDecimalComma() {
    val nlBe = Locale.forLanguageTag("nl-BE")
    assertEquals("12,35 kWh", formatEnergyKwh(12_345L, nlBe))
    assertEquals("0,00 kWh", formatEnergyKwh(0L, nlBe))
  }

  @Test
  fun duration_isHoursColonMinutes() {
    assertEquals("1:30", formatDuration(5_400L))
    assertEquals("0:00", formatDuration(0L))
    assertEquals("1:00", formatDuration(3_600L))
  }

  @Test
  fun timeZone_utcVersusEuropeBrusselsForFixedEpoch() {
    val utc = ZoneOffset.UTC
    val brussels = ZoneId.of("Europe/Brussels")
    assertEquals("2023-11-14", formatSessionDate(epoch, utc))
    assertEquals("23:30", formatSessionTime(epoch, utc))
    assertEquals("2023-11-15", formatSessionDate(epoch, brussels))
    assertEquals("00:30", formatSessionTime(epoch, brussels))
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionHistoryViewModelTest {
  @BeforeEach
  fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterEach
  fun resetMainDispatcher() = Dispatchers.resetMain()

  @Test
  fun empty() = runTest {
    viewModel(FakeChargingSessionRepository()).uiState.test {
      val state = awaitItem()
      assertTrue(state.rows.isEmpty())
      assertEquals(0, state.sessionCount)
      assertEquals("0.00 kWh", state.totalEnergyKwh)
      assertEquals("0.00 EUR", state.totalCostEur)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun oneRow() = runTest {
    val repo = FakeChargingSessionRepository()
    viewModel(repo).uiState.test {
      awaitItem()
      repo.emit(listOf(session(1, start = 1_700_000_000L, stop = 1_700_005_400L, energyWh = 12_345L)))
      val state = awaitItem()
      assertEquals(1, state.sessionCount)
      assertEquals("2023-11-14", state.rows[0].date)
      assertEquals("22:13", state.rows[0].startTime)
      assertEquals("23:43", state.rows[0].stopTime)
      assertEquals("1:30", state.rows[0].duration)
      assertEquals("12.35 kWh", state.rows[0].energyKwh)
      assertEquals("4.55 EUR", state.rows[0].costEur)
      assertEquals("12.35 kWh", state.totalEnergyKwh)
      assertEquals("4.55 EUR", state.totalCostEur)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun orderingNewestFirstAndIgnoresOtherDevice() = runTest {
    val repo = FakeChargingSessionRepository()
    viewModel(repo).uiState.test {
      awaitItem()
      repo.emit(
        listOf(
          session(1, start = 1_700_000_000L, stop = 1_700_000_100L, energyWh = 1_000L),
          session(2, start = 1_700_200_000L, stop = 1_700_200_100L, energyWh = 2_000L),
          session(3, deviceSn = "2201-00002-AB", start = 1_700_400_000L, stop = 1_700_400_100L, energyWh = 9_000L),
          session(4, start = 1_699_000_000L, stop = 1_699_000_100L, energyWh = 3_000L),
        )
      )
      assertEquals(listOf(2, 1, 4), awaitItem().rows.map { it.id })
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun totalsUpdateWhenASessionIsInserted() = runTest {
    val repo = FakeChargingSessionRepository()
    viewModel(repo).uiState.test {
      awaitItem()
      repo.emit(listOf(session(1, energyWh = 10_000L)))
      val one = awaitItem()
      assertEquals(1, one.sessionCount)
      assertEquals("10.00 kWh", one.totalEnergyKwh)
      repo.emit(
        listOf(
          session(1, energyWh = 10_000L),
          session(2, start = 1_700_200_000L, stop = 1_700_200_100L, energyWh = 2_345L),
        )
      )
      val two = awaitItem()
      assertEquals(2, two.sessionCount)
      assertEquals("12.35 kWh", two.totalEnergyKwh)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun changingPriceUpdatesDisplayedCosts() = runTest {
    val sessions = FakeChargingSessionRepository()
    val prices = FakePriceSettingsRepository()
    viewModel(sessions, prices).uiState.test {
      awaitItem()
      sessions.emit(listOf(session(1, energyWh = 10_000L)))
      val defaultRate = awaitItem()
      assertEquals("3.69 EUR", defaultRate.rows[0].costEur)
      assertEquals("3.69 EUR", defaultRate.totalCostEur)
      prices.setPricePerKwhEur("0.4000")
      val updated = awaitItem()
      assertEquals("4.00 EUR", updated.rows[0].costEur)
      assertEquals("4.00 EUR", updated.totalCostEur)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun headerCost_isSumOfRoundedRowCosts() = runTest {
    val repo = FakeChargingSessionRepository()
    viewModel(repo).uiState.test {
      awaitItem()
      repo.emit(
        listOf(
          session(1, energyWh = 13L),
          session(2, start = 1_700_200_000L, stop = 1_700_200_100L, energyWh = 13L),
        )
      )
      val state = awaitItem()
      assertEquals(listOf("0.00 EUR", "0.00 EUR"), state.rows.map { it.costEur })
      assertEquals("0.00 EUR", state.totalCostEur)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun priceDefaultDraftIsCregBrusselsRate() = runTest {
    viewModel(FakeChargingSessionRepository()).priceUiState.test {
      val state = awaitItem()
      assertEquals("0.3688", state.draft)
      assertEquals("0.3688", state.saved)
      assertFalse(state.error)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun invalidPrice_setsErrorAndKeepsSavedValue() = runTest {
    val prices = FakePriceSettingsRepository()
    val vm = viewModel(FakeChargingSessionRepository(), prices)
    vm.priceUiState.test {
      awaitItem()
      listOf("", "0", "-1", "abc", "0.36880").forEach { raw ->
        vm.onPriceDraftChange(raw)
        awaitItem()
        vm.savePrice()
        val state = awaitItem()
        assertTrue(state.error, raw)
        assertEquals(raw, state.draft, raw)
        assertEquals("0.3688", state.saved, raw)
        assertEquals("0.3688", prices.pricePerKwhEur.first(), raw)
      }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun writeCsv_emptyHistoryIsHeaderOnly() = runTest {
    val out = StringBuilder()
    val count = viewModel(FakeChargingSessionRepository()).writeCsv(out, ZoneOffset.UTC)
    assertEquals(0, count)
    assertEquals(SessionCsvWriter.HEADER + "\n", out.toString())
  }

  @Test
  fun exportCsv_nullStreamIsFailure() = runTest {
    assertEquals(CsvExportResult.Failed, viewModel(FakeChargingSessionRepository()).exportCsv { null })
  }

  @Test
  fun exportCsv_openStreamIoExceptionIsFailure() = runTest {
    assertEquals(
      CsvExportResult.Failed,
      viewModel(FakeChargingSessionRepository()).exportCsv { throw IOException("denied") },
    )
  }

  @Test
  fun exportCsv_writeIoExceptionIsFailure() = runTest {
    val stream = object : OutputStream() {
      override fun write(b: Int) = throw IOException("full")
      override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("full")
    }
    assertEquals(CsvExportResult.Failed, viewModel(FakeChargingSessionRepository()).exportCsv { stream })
  }

  @Test
  fun exportCsv_writeSecurityExceptionIsFailure() = runTest {
    val stream = object : OutputStream() {
      override fun write(b: Int) = throw SecurityException("revoked")
      override fun write(b: ByteArray, off: Int, len: Int) = throw SecurityException("revoked")
    }
    assertEquals(CsvExportResult.Failed, viewModel(FakeChargingSessionRepository()).exportCsv { stream })
  }

  @Test
  fun exportCsv_writesHeaderOnlyForEmptyHistory() = runTest {
    val out = ByteArrayOutputStream()
    val result = viewModel(FakeChargingSessionRepository()).exportCsv { out }
    assertEquals(CsvExportResult.Written(0), result)
    assertEquals(SessionCsvWriter.HEADER + "\n", out.toString(Charsets.UTF_8))
  }

  @Test
  fun writeCsv_filtersOtherDeviceOrdersByStartAndUsesCurrentPrice() = runTest {
    val sessions = FakeChargingSessionRepository()
    val prices = FakePriceSettingsRepository()
    sessions.emit(
      listOf(
        session(2, start = 1_700_200_000L, stop = 1_700_200_100L, energyWh = 2_000L),
        session(3, deviceSn = "9999-00002-AA", start = 1_699_000_000L, stop = 1_699_000_100L, energyWh = 9_000L),
        session(1, start = 1_700_000_000L, stop = 1_700_000_100L, energyWh = 1_000L),
      )
    )
    prices.setPricePerKwhEur("0.4000")
    val out = StringBuilder()
    val count = viewModel(sessions, prices).writeCsv(out, ZoneOffset.UTC)
    val lines = out.toString().trimEnd().split('\n')
    assertEquals(2, count)
    assertEquals(listOf("1700000000", "1700200000"), lines.drop(1).map { it.split(',')[1].let { utc ->
      Instant.parse(utc).epochSecond.toString()
    } })
    assertFalse(out.contains("9999-00002-AA"))
    assertEquals(listOf("0.40", "0.80"), lines.drop(1).map { it.split(',')[10] })
  }

  @Test
  fun savePriceAcceptsCommaAndResetRestoresDefault() = runTest {
    val vm = viewModel(FakeChargingSessionRepository())
    vm.priceUiState.test {
      awaitItem()
      vm.onPriceDraftChange("0,4000")
      awaitItem()
      vm.savePrice()
      val saved = awaitItem()
      assertFalse(saved.error)
      assertEquals("0.4000", saved.saved)
      vm.resetPriceToDefault()
      val reset = awaitItem()
      assertEquals("0.3688", reset.saved)
      assertEquals("0.3688", reset.draft)
      assertFalse(reset.error)
      cancelAndIgnoreRemainingEvents()
    }
  }

  private fun viewModel(
    repo: FakeChargingSessionRepository,
    prices: FakePriceSettingsRepository = FakePriceSettingsRepository(),
  ) = SessionHistoryViewModel(
    SavedStateHandle(mapOf(SessionHistoryDestination.DEVICE_SN_ARG to DEVICE_SN)),
    repo,
    prices,
    locale = Locale.US,
    zoneId = ZoneOffset.UTC,
  )
}

private fun session(
  id: Int,
  deviceSn: String = DEVICE_SN,
  start: Long = 1_700_000_000L,
  stop: Long = 1_700_005_400L,
  energyWh: Long = 12_345L,
) = ChargingSession(
  id, deviceSn, start, stop, 0L, energyWh, energyWh, stop - start, 1_800_000_000L, "aa"
)

private class FakeChargingSessionRepository : ChargingSessionRepository {
  private val state = MutableStateFlow<List<ChargingSession>>(emptyList())
  override fun observeAll(): Flow<List<ChargingSession>> = state
  override suspend fun insertIfNew(session: ChargingSession) = true.also { state.value += session }
  fun emit(sessions: List<ChargingSession>) {
    state.value = sessions
  }
}

internal class FakePriceSettingsRepository(
  initial: String = DEFAULT_PRICE_PER_KWH_EUR,
) : PriceSettingsRepository {
  private val state = MutableStateFlow(initial)
  override val pricePerKwhEur: Flow<String> = state
  override suspend fun setPricePerKwhEur(value: String) {
    state.value = value
  }
}

class PriceSettingsRepositoryTest {
  @Test
  fun freshStore_emitsCregBrusselsDefaultAsString() = runTest {
    FakePriceSettingsRepository().pricePerKwhEur.test {
      assertEquals("0.3688", awaitItem())
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun setPrice_emitsStoredString() = runTest {
    val repository = FakePriceSettingsRepository()
    repository.pricePerKwhEur.test {
      assertEquals("0.3688", awaitItem())
      repository.setPricePerKwhEur("0.4000")
      assertEquals("0.4000", awaitItem())
      cancelAndIgnoreRemainingEvents()
    }
  }
}

