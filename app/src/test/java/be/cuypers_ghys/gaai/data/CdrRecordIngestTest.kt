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

import be.cuypers_ghys.gaai.util.modBus
import be.cuypers_ghys.gaai.util.toUint16LE
import be.cuypers_ghys.gaai.util.toUint32LE
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import no.nordicsemi.android.kotlin.ble.profile.common.CRC16
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DEVICE_SN = "2201-00001-AB"
private const val NOW_EPOCH_SEC = 1_800_000_000L

class CdrRecordIngestTest {

  @Test
  fun ingest_stored() = runTest {
    val repository = FakeChargingSessionRepository()
    val ingest = CdrRecordIngest(repository)
    val record = syntheticCdrBytes()

    val result = ingest.ingest(DEVICE_SN, record, NOW_EPOCH_SEC)

    assertEquals(IngestResult.Stored, result)
    assertEquals(1, repository.sessions.size)
    val session = repository.sessions[0]
    assertEquals(DEVICE_SN, session.deviceSn)
    assertEquals(1_700_000_000L, session.startEpochSec)
    assertEquals(1_700_003_600L, session.stopEpochSec)
    assertEquals(1_000L, session.startEnergyWh)
    assertEquals(12_500L, session.stopEnergyWh)
    assertEquals(NOW_EPOCH_SEC, session.readAtEpochSec)
  }

  @Test
  fun ingest_duplicate() = runTest {
    val repository = FakeChargingSessionRepository()
    val ingest = CdrRecordIngest(repository)
    val record = syntheticCdrBytes()

    assertEquals(IngestResult.Stored, ingest.ingest(DEVICE_SN, record, NOW_EPOCH_SEC))
    assertEquals(IngestResult.Duplicate, ingest.ingest(DEVICE_SN, record, NOW_EPOCH_SEC + 1))
    assertEquals(1, repository.sessions.size)
  }

  @Test
  fun ingest_parseFailed_badCrc() = runTest {
    val repository = FakeChargingSessionRepository()
    val ingest = CdrRecordIngest(repository)
    val record = syntheticCdrBytes()
    record[31] = (record[31].toInt() xor 0xFF).toByte()

    assertEquals(IngestResult.ParseFailed, ingest.ingest(DEVICE_SN, record, NOW_EPOCH_SEC))
    assertTrue(repository.sessions.isEmpty())
  }

  @Test
  fun ingest_parseFailed_wrongLength() = runTest {
    val repository = FakeChargingSessionRepository()
    val ingest = CdrRecordIngest(repository)

    assertEquals(IngestResult.ParseFailed, ingest.ingest(DEVICE_SN, ByteArray(31), NOW_EPOCH_SEC))
    assertEquals(IngestResult.ParseFailed, ingest.ingest(DEVICE_SN, ByteArray(33), NOW_EPOCH_SEC))
    assertTrue(repository.sessions.isEmpty())
  }

  @Test
  fun ingest_storeFailed() = runTest {
    val repository = FakeChargingSessionRepository(throwOnInsert = true)
    val ingest = CdrRecordIngest(repository)

    assertEquals(IngestResult.StoreFailed, ingest.ingest(DEVICE_SN, syntheticCdrBytes(), NOW_EPOCH_SEC))
    assertTrue(repository.sessions.isEmpty())
  }

  @Test
  fun ingestThenAcknowledge_insertsBeforeAck() = runTest {
    val repository = mockk<ChargingSessionRepository>()
    coEvery { repository.insertIfNew(any()) } returns true
    val acknowledge = mockk<CdrAcknowledge>(relaxed = true)
    val ingest = CdrRecordIngest(repository)

    val result = ingest.ingest(DEVICE_SN, syntheticCdrBytes(), NOW_EPOCH_SEC, acknowledge::invoke)

    assertEquals(IngestResult.Stored, result)
    coVerifyOrder {
      repository.insertIfNew(any())
      acknowledge.invoke()
    }
  }

  @Test
  fun ingestThenAcknowledge_duplicateIsAcknowledged() = runTest {
    val repository = mockk<ChargingSessionRepository>()
    coEvery { repository.insertIfNew(any()) } returns false
    val acknowledge = mockk<CdrAcknowledge>(relaxed = true)
    val ingest = CdrRecordIngest(repository)

    val result = ingest.ingest(DEVICE_SN, syntheticCdrBytes(), NOW_EPOCH_SEC, acknowledge::invoke)

    assertEquals(IngestResult.Duplicate, result)
    coVerifyOrder {
      repository.insertIfNew(any())
      acknowledge.invoke()
    }
  }

  @Test
  fun ingestThenAcknowledge_parseFailedDoesNotAck() = runTest {
    val repository = mockk<ChargingSessionRepository>(relaxed = true)
    val acknowledge = mockk<CdrAcknowledge>(relaxed = true)
    val ingest = CdrRecordIngest(repository)
    val record = syntheticCdrBytes()
    record[30] = (record[30].toInt() xor 0xFF).toByte()

    val result = ingest.ingest(DEVICE_SN, record, NOW_EPOCH_SEC, acknowledge::invoke)

    assertEquals(IngestResult.ParseFailed, result)
    coVerify(exactly = 0) { acknowledge.invoke() }
    coVerify(exactly = 0) { repository.insertIfNew(any()) }
  }

  @Test
  fun ingestThenAcknowledge_wrongLengthDoesNotAck() = runTest {
    val repository = mockk<ChargingSessionRepository>(relaxed = true)
    val acknowledge = mockk<CdrAcknowledge>(relaxed = true)
    val ingest = CdrRecordIngest(repository)

    val result = ingest.ingest(DEVICE_SN, ByteArray(16), NOW_EPOCH_SEC, acknowledge::invoke)

    assertEquals(IngestResult.ParseFailed, result)
    coVerify(exactly = 0) { acknowledge.invoke() }
    coVerify(exactly = 0) { repository.insertIfNew(any()) }
  }

  @Test
  fun ingestThenAcknowledge_storeFailedDoesNotAck() = runTest {
    val repository = FakeChargingSessionRepository(throwOnInsert = true)
    val acknowledge = mockk<CdrAcknowledge>(relaxed = true)
    val ingest = CdrRecordIngest(repository)

    val result = ingest.ingest(DEVICE_SN, syntheticCdrBytes(), NOW_EPOCH_SEC, acknowledge::invoke)

    assertEquals(IngestResult.StoreFailed, result)
    coVerify(exactly = 0) { acknowledge.invoke() }
    assertTrue(repository.sessions.isEmpty())
  }

  /** 32-byte synthetic CDR with a valid CRC-16/MODBUS over the first 30 bytes. */
  private fun syntheticCdrBytes(
    startEpochSec: UInt = 1_700_000_000u,
    startEnergyWh: UInt = 1_000u,
    stopEpochSec: UInt = 1_700_003_600u,
    stopEnergyWh: UInt = 12_500u,
  ): ByteArray {
    val record = ByteArray(32)
    record.toUint32LE(4, startEpochSec)
    record.toUint32LE(8, startEnergyWh)
    record.toUint32LE(20, stopEpochSec)
    record.toUint32LE(24, stopEnergyWh)
    val crc = CRC16.modBus(record, 0, 30).toUInt() and 0xFFFFu
    record.toUint16LE(30, crc)
    return record
  }

  private class FakeChargingSessionRepository(
    private val throwOnInsert: Boolean = false,
  ) : ChargingSessionRepository {
    val sessions = mutableListOf<ChargingSession>()

    override fun observeAll(): Flow<List<ChargingSession>> = MutableStateFlow(sessions.toList())

    override suspend fun insertIfNew(session: ChargingSession): Boolean {
      if (throwOnInsert) throw IllegalStateException("store failed")
      val duplicate = sessions.any {
        it.deviceSn == session.deviceSn &&
          it.startEpochSec == session.startEpochSec &&
          it.stopEpochSec == session.stopEpochSec &&
          it.startEnergyWh == session.startEnergyWh &&
          it.stopEnergyWh == session.stopEnergyWh
      }
      if (duplicate) return false
      sessions += session
      return true
    }
  }

  private interface CdrAcknowledge {
    suspend fun invoke()
  }
}
