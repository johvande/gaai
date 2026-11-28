/*
 * Project Gaai: one app to control the Nexxtender chargers.
 * Copyright © 2024-2026, Frank HJ Cuypers
 * Copyright © 2026 Johan Vandewalle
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
package be.cuypers_ghys.gaai.ui.device

import be.cuypers_ghys.gaai.ble.BleRepository
import be.cuypers_ghys.gaai.data.DevicesRepository
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * JUnit tests for [DeviceEntryViewModel] PN/SN trimming and validation.
 *
 * Fixtures are synthetic placeholders only (PN 12345-A1, SN 2201-00001-AB).
 */
class DeviceEntryViewModelTest {
  private lateinit var viewModel: DeviceEntryViewModel

  @BeforeEach
  fun setup() {
    viewModel = DeviceEntryViewModel(
      devicesRepository = mockk<DevicesRepository>(relaxed = true),
      bleRepository = mockk<BleRepository>(relaxed = true)
    )
  }

  @Test
  fun updateUiState_trimsLeadingAndTrailingWhitespaceAndValidates() {
    viewModel.updateUiState(
      DeviceDetails(pn = "  12345-A1  ", sn = "\t2201-00001-AB ")
    )

    val state = viewModel.deviceUiState
    assertEquals("12345-A1", state.deviceDetails.pn)
    assertEquals("2201-00001-AB", state.deviceDetails.sn)
    assertTrue(state.isPnValid)
    assertTrue(state.isSnValid)
    assertEquals(EntryState.ENTRY_VALID, state.entryState)
  }

  @Test
  fun updateUiState_innerSpacesStillFail() {
    viewModel.updateUiState(
      DeviceDetails(pn = "12345- A1", sn = "2201-00 001-AB")
    )

    val state = viewModel.deviceUiState
    assertFalse(state.isPnValid)
    assertFalse(state.isSnValid)
    assertEquals(EntryState.INPUTTING, state.entryState)
  }

  @Test
  fun updateUiState_combinedPnSnInOneFieldStillFails() {
    viewModel.updateUiState(
      DeviceDetails(
        pn = "12345-A1-2201-00001-AB",
        sn = "12345-A1-2201-00001-AB"
      )
    )

    val state = viewModel.deviceUiState
    assertFalse(state.isPnValid)
    assertFalse(state.isSnValid)
    assertEquals(EntryState.INPUTTING, state.entryState)
  }
}
