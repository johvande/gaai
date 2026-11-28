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

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One charging session row mapped from a [CDRRecord]. Times and Wh are [Long]
 * because Room has no [UInt] support. [energyWh] and [durationSec] are derived once.
 */
@Entity(
  tableName = "charging_sessions",
  indices = [
    Index(
      value = ["deviceSn", "startEpochSec", "stopEpochSec", "startEnergyWh", "stopEnergyWh"],
      unique = true
    )
  ]
)
data class ChargingSession(
  @PrimaryKey(autoGenerate = true)
  val id: Int = 0,
  val deviceSn: String,
  val startEpochSec: Long,
  val stopEpochSec: Long,
  val startEnergyWh: Long,
  val stopEnergyWh: Long,
  val energyWh: Long,
  val durationSec: Long,
  val readAtEpochSec: Long,
  val rawHex: String,
)

/** @return null when stop is before start, or stop energy is below start energy. */
fun CDRRecord.toChargingSession(
  deviceSn: String,
  rawHex: String,
  nowEpochSec: Long,
): ChargingSession? {
  val startEpochSec = sessionStartTime.toLong()
  val stopEpochSec = sessionStopTime.toLong()
  val startEnergyWh = sessionStartEnergy.toLong()
  val stopEnergyWh = sessionStopEnergy.toLong()
  if (stopEpochSec < startEpochSec || stopEnergyWh < startEnergyWh) return null
  return ChargingSession(
    deviceSn = deviceSn,
    startEpochSec = startEpochSec,
    stopEpochSec = stopEpochSec,
    startEnergyWh = startEnergyWh,
    stopEnergyWh = stopEnergyWh,
    energyWh = stopEnergyWh - startEnergyWh,
    durationSec = stopEpochSec - startEpochSec,
    readAtEpochSec = nowEpochSec,
    rawHex = rawHex.lowercase(),
  )
}
