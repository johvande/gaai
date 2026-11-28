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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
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
      assertEquals("12.35 kWh", state.totalEnergyKwh)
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

  private fun viewModel(repo: FakeChargingSessionRepository) = SessionHistoryViewModel(
    SavedStateHandle(mapOf(SessionHistoryDestination.DEVICE_SN_ARG to DEVICE_SN)),
    repo,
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
