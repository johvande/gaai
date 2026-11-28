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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.StringWriter
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

private const val SN = "9999-00001-AA"
private val PRICE = BigDecimal("0.3688")
private val BRUSSELS = ZoneId.of("Europe/Brussels")
private val WINTER_START = Instant.parse("2026-01-15T22:05:00Z").epochSecond
private val WINTER_STOP = Instant.parse("2026-01-15T23:05:00Z").epochSecond
private val DST_START = Instant.parse("2026-03-29T00:30:00Z").epochSecond
private val DST_STOP = Instant.parse("2026-03-29T01:30:00Z").epochSecond

class SessionCsvWriterTest {
  @Test
  fun header_emptyListWritesHeaderOnly() {
    val csv = csv(emptyList())
    assertEquals(SessionCsvWriter.HEADER + "\n", csv)
    assertEquals(1, csv.lines().filter { it.isNotEmpty() }.size)
  }

  @Test
  fun oneRow_hasElevenColumnsAndIssueExampleLocalOffset() {
    val cols = csv(listOf(session(start = WINTER_START, stop = WINTER_STOP, startWh = 1_000, stopWh = 13_345)))
      .trimEnd().substringAfter('\n').split(',')
    assertEquals(11, cols.size)
    assertEquals(SN, cols[0])
    assertEquals("2026-01-15T22:05:00Z", cols[1])
    assertEquals("2026-01-15T23:05:00Z", cols[2])
    assertEquals("2026-01-15T23:05:00+01:00", cols[3])
    assertEquals("2026-01-16T00:05:00+01:00", cols[4])
    assertEquals("3600", cols[5])
    assertEquals("1000", cols[6])
    assertEquals("13345", cols[7])
    assertEquals("12.345", cols[8])
    assertEquals("0.3688", cols[9])
    assertEquals(sessionCostEur(12_345L, PRICE).toPlainString(), cols[10])
    assertEquals("4.55", cols[10])
  }

  @Test
  fun dstEdge_brusselsSpringForwardShowsPlusOneThenPlusTwo() {
    val cols = csv(listOf(session(start = DST_START, stop = DST_STOP, startWh = 0, stopWh = 1_000)))
      .trimEnd().substringAfter('\n').split(',')
    assertEquals("2026-03-29T00:30:00Z", cols[1])
    assertEquals("2026-03-29T01:30:00Z", cols[2])
    assertEquals("2026-03-29T01:30:00+01:00", cols[3])
    assertEquals("2026-03-29T03:30:00+02:00", cols[4])
  }

  @Test
  fun quoting_rfc4180QuotesCommaAndDoublesQuotes() {
    val row = csv(listOf(session(deviceSn = "9999,\"AA\""))).trimEnd().substringAfter('\n')
    assertEquals("\"9999,\"\"AA\"\"\"", row.substringBefore(",2026-01-15"))
  }

  @Test
  fun costRounding_matchesHistoryHalfUpToTwoDecimals() {
    fun costCol(energyWh: Long, price: String) =
      csv(listOf(session(startWh = 0, stopWh = energyWh)), BigDecimal(price))
        .trimEnd().substringAfter('\n').split(',')[10]
    assertEquals("0.01", costCol(1_000L, "0.005"))
    assertEquals("0.00", costCol(1_000L, "0.004"))
    assertEquals("3.69", costCol(10_000L, "0.3688"))
    assertEquals(sessionCostEur(10_000L, PRICE).toPlainString(), costCol(10_000L, "0.3688"))
  }

  @Test
  fun decimals_useDotEvenWhenDefaultLocaleUsesComma() {
    val previous = Locale.getDefault()
    Locale.setDefault(Locale.forLanguageTag("nl-BE"))
    try {
      val cols = csv(listOf(session(startWh = 0, stopWh = 10_000))).trimEnd().substringAfter('\n').split(',')
      assertEquals("10.000", cols[8])
      assertEquals("0.3688", cols[9])
      assertEquals("3.69", cols[10])
      assertFalse(cols[8].contains(','))
      assertFalse(cols[10].contains(','))
    } finally {
      Locale.setDefault(previous)
    }
  }

  @Test
  fun writesToWriterAndStringBuilder() {
    val sessions = listOf(session())
    val sb = StringBuilder()
    SessionCsvWriter.write(sb, sessions, PRICE, BRUSSELS)
    val sw = StringWriter()
    SessionCsvWriter.write(sw, sessions, PRICE, BRUSSELS)
    assertEquals(sb.toString(), sw.toString())
  }

  @Test
  fun fileName_usesStampWithoutSerialNumber() {
    val name = SessionCsvWriter.fileName(
      ZonedDateTime.of(2026, 1, 15, 23, 5, 0, 0, ZoneOffset.ofHours(1))
    )
    assertEquals("gaai_sessions_20260115_230500.csv", name)
    assertFalse(name.contains(SN))
  }

  @Test
  fun goldenString_syntheticSessionsOrderedByStart() {
    val laterFirst = listOf(
      session(id = 2, start = DST_START, stop = DST_STOP, startWh = 20_000, stopWh = 21_000),
      session(id = 1, start = WINTER_START, stop = WINTER_STOP, startWh = 1_000, stopWh = 13_345),
    )
    val expected = """
      device_sn,start_utc,stop_utc,start_local,stop_local,duration_s,start_energy_wh,stop_energy_wh,energy_kwh,price_eur_per_kwh,cost_eur
      9999-00001-AA,2026-01-15T22:05:00Z,2026-01-15T23:05:00Z,2026-01-15T23:05:00+01:00,2026-01-16T00:05:00+01:00,3600,1000,13345,12.345,0.3688,4.55
      9999-00001-AA,2026-03-29T00:30:00Z,2026-03-29T01:30:00Z,2026-03-29T01:30:00+01:00,2026-03-29T03:30:00+02:00,3600,20000,21000,1.000,0.3688,0.37
    """.trimIndent() + "\n"
    assertEquals(expected, csv(laterFirst))
  }

  private fun csv(
    sessions: List<ChargingSession>,
    price: BigDecimal = PRICE,
    zoneId: ZoneId = BRUSSELS,
  ): String {
    val out = StringBuilder()
    SessionCsvWriter.write(out, sessions, price, zoneId)
    return out.toString()
  }

  private fun session(
    id: Int = 1,
    deviceSn: String = SN,
    start: Long = WINTER_START,
    stop: Long = WINTER_STOP,
    startWh: Long = 1_000,
    stopWh: Long = 13_345,
  ) = ChargingSession(
    id, deviceSn, start, stop, startWh, stopWh, stopWh - startWh, stop - start, 1_800_000_000L, "aa"
  )
}
