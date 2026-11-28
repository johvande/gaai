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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.Locale

class PricePerKwhTest {
  @Test
  fun cost_roundsHalfCentUp() {
    assertEquals(BigDecimal("0.01"), sessionCostEur(1_000L, BigDecimal("0.005")))
    assertEquals(BigDecimal("0.00"), sessionCostEur(1_000L, BigDecimal("0.004")))
    assertEquals(BigDecimal("3.69"), sessionCostEur(10_000L, BigDecimal("0.3688")))
  }

  @Test
  fun cost_zeroAndLargeValues() {
    assertEquals(BigDecimal("0.00"), sessionCostEur(0L, BigDecimal("0.3688")))
    assertEquals(BigDecimal("368800.00"), sessionCostEur(1_000_000_000L, BigDecimal("0.3688")))
  }

  @Test
  fun parse_acceptsCommaAndDotAndRejectsInvalid() {
    assertEquals(BigDecimal("0.3688"), parsePricePerKwhEur("0.3688"))
    assertEquals(BigDecimal("0.3688"), parsePricePerKwhEur("0,3688"))
    assertEquals(BigDecimal("0.3688"), parsePricePerKwhEur(" 0,3688 "))
    listOf("", " ", "0", "0.0", "0,0", "-0.1", "abc", "0.36880", "1.23456").forEach {
      assertNull(parsePricePerKwhEur(it), it)
    }
  }

  @Test
  fun format_usesLocaleDecimalSeparator() {
    val cost = sessionCostEur(10_000L, BigDecimal("0.3688"))
    assertEquals("3.69 EUR", formatCostEur(cost, Locale.US))
    assertEquals("3,69 EUR", formatCostEur(cost, Locale.forLanguageTag("nl-BE")))
  }
}
