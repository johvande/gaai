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

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object SessionCsvWriter {
  const val HEADER =
    "device_sn,start_utc,stop_utc,start_local,stop_local,duration_s,start_energy_wh,stop_energy_wh,energy_kwh,price_eur_per_kwh,cost_eur"

  private val FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
  private val THOUSAND = BigDecimal.valueOf(1000)

  fun fileName(dateTime: ZonedDateTime): String =
    "gaai_sessions_${dateTime.format(FILE_STAMP)}.csv"

  fun write(
    out: Appendable,
    sessions: List<ChargingSession>,
    pricePerKwhEur: BigDecimal,
    zoneId: ZoneId,
  ) {
    out.append(HEADER).append('\n')
    val priceField = csvField(pricePerKwhEur.toPlainString())
    sessions.sortedBy { it.startEpochSec }.forEach { session ->
      out.append(row(session, pricePerKwhEur, priceField, zoneId)).append('\n')
    }
  }

  private fun row(
    session: ChargingSession,
    pricePerKwhEur: BigDecimal,
    priceField: String,
    zoneId: ZoneId,
  ): String {
    val start = Instant.ofEpochSecond(session.startEpochSec)
    val stop = Instant.ofEpochSecond(session.stopEpochSec)
    val energyKwh = BigDecimal.valueOf(session.energyWh)
      .divide(THOUSAND, 3, RoundingMode.HALF_UP)
      .toPlainString()
    val cost = sessionCostEur(session.energyWh, pricePerKwhEur).toPlainString()
    return listOf(
      csvField(session.deviceSn),
      csvField(start.toString()),
      csvField(stop.toString()),
      csvField(start.atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)),
      csvField(stop.atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)),
      session.durationSec.toString(),
      session.startEnergyWh.toString(),
      session.stopEnergyWh.toString(),
      energyKwh,
      priceField,
      cost,
    ).joinToString(",")
  }
}

internal fun csvField(value: String): String {
  if (value.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return value
  return buildString(value.length + 2) {
    append('"')
    value.forEach { c ->
      if (c == '"') append('"')
      append(c)
    }
    append('"')
  }
}
