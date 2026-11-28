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

package be.cuypers_ghys.gaai.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [ChargingSessionDao] that enforces the unique session key. */
class FakeChargingSessionDao : ChargingSessionDao {
  private val sessions = mutableListOf<ChargingSession>()
  private val state = MutableStateFlow<List<ChargingSession>>(emptyList())

  override fun observeAll(): Flow<List<ChargingSession>> = state

  override suspend fun insert(session: ChargingSession): Long {
    val duplicate = sessions.any {
      it.deviceSn == session.deviceSn &&
        it.startEpochSec == session.startEpochSec &&
        it.stopEpochSec == session.stopEpochSec &&
        it.startEnergyWh == session.startEnergyWh &&
        it.stopEnergyWh == session.stopEnergyWh
    }
    if (duplicate) return -1L
    val id = if (session.id != 0) session.id else (sessions.maxOfOrNull { it.id } ?: 0) + 1
    sessions += session.copy(id = id)
    state.value = sessions.sortedByDescending { it.startEpochSec }
    return id.toLong()
  }
}
