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

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

private const val DEVICE_SN = "2201-00001-AB"

class ChargingSessionMapperTest {
  @Test
  fun mapsSyntheticRecord() {
    val session = record(1_700_000_000u, 1_000u, 1_700_003_600u, 12_500u)
      .toChargingSession(DEVICE_SN, "AABBCC", 1_800_000_000L)!!
    assertEquals(DEVICE_SN, session.deviceSn)
    assertEquals(1_700_000_000L, session.startEpochSec)
    assertEquals(1_700_003_600L, session.stopEpochSec)
    assertEquals(1_000L, session.startEnergyWh)
    assertEquals(12_500L, session.stopEnergyWh)
    assertEquals(11_500L, session.energyWh)
    assertEquals(3_600L, session.durationSec)
    assertEquals(1_800_000_000L, session.readAtEpochSec)
    assertEquals("aabbcc", session.rawHex)
  }

  @Test
  fun nullWhenStopBeforeStart() {
    assertNull(record(1_700_003_600u, 1_000u, 1_700_000_000u, 12_500u).toChargingSession(DEVICE_SN, "aa", 1L))
  }

  @Test
  fun nullWhenStopEnergyBelowStartEnergy() {
    assertNull(record(1_700_000_000u, 12_500u, 1_700_003_600u, 1_000u).toChargingSession(DEVICE_SN, "aa", 1L))
  }

  @Test
  fun zeroLengthSessionIsKept() {
    val session = record(1_700_000_000u, 4_000u, 1_700_000_000u, 4_000u).toChargingSession(DEVICE_SN, "aa", 1L)!!
    assertEquals(0L, session.energyWh)
    assertEquals(0L, session.durationSec)
  }

  @Test
  fun longMathAroundUintUpperRange() {
    val session = record(0xFFFFFFF0u, 0xFFFFFFF0u, UInt.MAX_VALUE, UInt.MAX_VALUE)
      .toChargingSession(DEVICE_SN, "aa", 1L)!!
    assertEquals(15L, session.durationSec)
    assertEquals(15L, session.energyWh)
    assertEquals(4_294_967_295L, session.stopEpochSec)
    assertEquals(4_294_967_295L, session.stopEnergyWh)
  }

  private fun record(start: UInt, startEnergy: UInt, stop: UInt, stopEnergy: UInt) =
    CDRRecord(0, start, startEnergy, 0u, 0u, stop, stopEnergy, 0)
}

class OfflineChargingSessionRepositoryTest {
  private lateinit var repository: OfflineChargingSessionRepository

  @BeforeEach
  fun setup() {
    repository = OfflineChargingSessionRepository(FakeChargingSessionDao())
  }

  @Test
  fun insertIfNewIsIdempotent() = runTest {
    val session = session()
    assertTrue(repository.insertIfNew(session))
    assertFalse(repository.insertIfNew(session.copy(id = 0, readAtEpochSec = 99L, rawHex = "ff")))
    val stored = repository.observeAll().first()
    assertEquals(1, stored.size)
    assertEquals(session.rawHex, stored[0].rawHex)
  }

  @Test
  fun differentStopStoresBoth() = runTest {
    assertTrue(repository.insertIfNew(session(stopEpochSec = 1_700_003_600L)))
    assertTrue(repository.insertIfNew(session(stopEpochSec = 1_700_007_200L, stopEnergyWh = 20_000L)))
    assertEquals(2, repository.observeAll().first().size)
  }

  @Test
  fun differentDeviceSnStoresBoth() = runTest {
    assertTrue(repository.insertIfNew(session(deviceSn = "2201-00001-AB")))
    assertTrue(repository.insertIfNew(session(deviceSn = "2201-00002-AB")))
    assertEquals(2, repository.observeAll().first().size)
  }

  @Test
  fun observeAllOrdersByStartDescending() = runTest {
    assertTrue(repository.insertIfNew(session(startEpochSec = 1_700_000_000L, stopEpochSec = 1_700_000_100L)))
    assertTrue(repository.insertIfNew(session(startEpochSec = 1_700_200_000L, stopEpochSec = 1_700_200_100L)))
    assertTrue(repository.insertIfNew(session(startEpochSec = 1_699_000_000L, stopEpochSec = 1_699_000_100L)))
    assertEquals(
      listOf(1_700_200_000L, 1_700_000_000L, 1_699_000_000L),
      repository.observeAll().first().map { it.startEpochSec },
    )
  }

  private fun session(
    deviceSn: String = DEVICE_SN,
    startEpochSec: Long = 1_700_000_000L,
    stopEpochSec: Long = 1_700_003_600L,
    startEnergyWh: Long = 1_000L,
    stopEnergyWh: Long = 12_500L,
    rawHex: String = "aa".repeat(32),
  ) = ChargingSession(
    deviceSn = deviceSn,
    startEpochSec = startEpochSec,
    stopEpochSec = stopEpochSec,
    startEnergyWh = startEnergyWh,
    stopEnergyWh = stopEnergyWh,
    energyWh = stopEnergyWh - startEnergyWh,
    durationSec = stopEpochSec - startEpochSec,
    readAtEpochSec = 1_800_000_000L,
    rawHex = rawHex,
  )
}

class GaaiDatabaseMigrationTest {
  @Test
  fun version4HasAutoMigrationPathFrom3() {
    val source = firstExisting(
      "src/main/java/be/cuypers_ghys/gaai/data/GaaiDatabase.kt",
      "app/src/main/java/be/cuypers_ghys/gaai/data/GaaiDatabase.kt",
    ).readText()
    assertTrue(source.contains("version = 4"))
    assertTrue(source.contains("AutoMigration(from = 3, to = 4)"))
    assertNotNull(
      Class.forName(
        "be.cuypers_ghys.gaai.data.GaaiDatabase_AutoMigration_3_4_Impl",
        false,
        javaClass.classLoader,
      )
    )
  }

  @Test
  fun schema4AddsSessionsAndKeepsDevicesCreateSql() {
    val schema3 = schemaFile(3).readText()
    val schema4 = schemaFile(4).readText()
    assertFalse(schema3.contains("charging_sessions"))
    assertTrue(schema4.contains("\"tableName\": \"charging_sessions\""))
    assertTrue(schema4.contains("CREATE UNIQUE INDEX"))
    assertEquals(createSqlLine(schema3, "devices"), createSqlLine(schema4, "devices"))
  }

  private fun schemaFile(version: Int) = firstExisting(
    "schemas/be.cuypers_ghys.gaai.data.GaaiDatabase/$version.json",
    "app/schemas/be.cuypers_ghys.gaai.data.GaaiDatabase/$version.json",
  )

  private fun firstExisting(vararg paths: String) = paths.map(::File).first { it.exists() }

  private fun createSqlLine(schema: String, tableName: String): String {
    val tableIndex = schema.indexOf("\"tableName\": \"$tableName\"")
    assertTrue(tableIndex >= 0, "missing table $tableName")
    return schema.substring(tableIndex).lineSequence().first { it.contains("\"createSql\"") }.trim()
  }
}
