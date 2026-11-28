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

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Default CREG Brussels Q4/2026 reimbursement rate, EUR per kWh.
 * Source: https://www.creg.be/nl/consumenten/prijzen-en-tarieven/tarief-voor-terugbetaling-thuisladen-bedrijfswagens
 */
const val DEFAULT_PRICE_PER_KWH_EUR = "0.3688"

private val PRICE_PATTERN = Regex("""^\d+(\.\d{1,4})?$""")

fun parsePricePerKwhEur(raw: String): BigDecimal? {
  val normalized = raw.trim().replace(',', '.')
  if (!PRICE_PATTERN.matches(normalized)) return null
  val value = normalized.toBigDecimal()
  return value.takeIf { it > BigDecimal.ZERO }
}

fun sessionCostEur(energyWh: Long, pricePerKwhEur: BigDecimal): BigDecimal =
  BigDecimal.valueOf(energyWh).multiply(pricePerKwhEur)
    .divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP)

fun formatCostEur(cost: BigDecimal, locale: Locale): String {
  val formatter = DecimalFormat("0.00", DecimalFormatSymbols(locale))
  formatter.roundingMode = RoundingMode.UNNECESSARY
  return formatter.format(cost) + " EUR"
}

interface PriceSettingsRepository {
  val pricePerKwhEur: Flow<String>
  suspend fun setPricePerKwhEur(value: String)
}

/**
 * One string key in SharedPreferences. Smaller than DataStore Preferences: no new library,
 * and the project already depends only on the Android SDK for this.
 */
class SharedPreferencesPriceSettingsRepository(context: Context) : PriceSettingsRepository {
  private val prefs = context.applicationContext.getSharedPreferences("gaai_settings", Context.MODE_PRIVATE)
  private val state = MutableStateFlow(
    prefs.getString("pricePerKwhEur", DEFAULT_PRICE_PER_KWH_EUR) ?: DEFAULT_PRICE_PER_KWH_EUR
  )
  override val pricePerKwhEur: Flow<String> = state.asStateFlow()
  override suspend fun setPricePerKwhEur(value: String) {
    prefs.edit().putString("pricePerKwhEur", value).apply()
    state.value = value
  }
}
