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

interface ChargingSessionRepository {
  fun observeAll(): Flow<List<ChargingSession>>

  /** @return true when a row was inserted, false when the unique key already exists. */
  suspend fun insertIfNew(session: ChargingSession): Boolean
}

class OfflineChargingSessionRepository(
  private val chargingSessionDao: ChargingSessionDao,
) : ChargingSessionRepository {
  override fun observeAll(): Flow<List<ChargingSession>> = chargingSessionDao.observeAll()

  override suspend fun insertIfNew(session: ChargingSession): Boolean =
    chargingSessionDao.insertIfNew(session)
}
