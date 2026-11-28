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

import be.cuypers_ghys.gaai.util.toHex
import kotlin.coroutines.cancellation.CancellationException

enum class IngestResult {
  Stored,
  Duplicate,
  ParseFailed,
  StoreFailed,
}

/**
 * Parses one CDR byte array, maps it to a [ChargingSession], and inserts it if new.
 * Acknowledge the charger only after [IngestResult.Stored] or [IngestResult.Duplicate].
 */
class CdrRecordIngest(
  private val chargingSessionRepository: ChargingSessionRepository,
) {
  suspend fun ingest(deviceSn: String, record: ByteArray, nowEpochSec: Long): IngestResult {
    val parsed = CDRRecordParser.parse(record) ?: return IngestResult.ParseFailed
    val session = parsed.toChargingSession(deviceSn, record.toHex(), nowEpochSec)
      ?: return IngestResult.ParseFailed
    return try {
      if (chargingSessionRepository.insertIfNew(session)) IngestResult.Stored else IngestResult.Duplicate
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      IngestResult.StoreFailed
    }
  }

  /**
   * Same as [ingest], then runs [acknowledge] only for [IngestResult.Stored] or [IngestResult.Duplicate].
   * The ViewModel is too tied to BLE to unit-test this order, so the ack is a lambda.
   */
  suspend fun ingest(
    deviceSn: String,
    record: ByteArray,
    nowEpochSec: Long,
    acknowledge: suspend () -> Unit,
  ): IngestResult {
    val result = ingest(deviceSn, record, nowEpochSec)
    if (result == IngestResult.Stored || result == IngestResult.Duplicate) {
      acknowledge()
    }
    return result
  }
}
