package edu.kmu.campustaxi
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
@Entity(primaryKeys = ["owner", "id"])
data class HistoryRow(val owner: String, val id: String, val requestJson: String,
    val tripJson: String, val paid: Boolean = false, val savedAt: Long = 0)
@Entity
data class ActiveBooking(
    @PrimaryKey val owner: String,
    val id: String,
    val requestJson: String,
    @ColumnInfo(defaultValue = "1") val submitted: Boolean = true,
    @ColumnInfo(defaultValue = "0") val cancellationRequested: Boolean = false
)
@Dao
interface TaxiDao {
    @Query("SELECT * FROM HistoryRow WHERE owner=:uid ORDER BY savedAt DESC")
    fun history(uid: String): Flow<List<HistoryRow>>
    @Query("SELECT * FROM HistoryRow WHERE owner=:uid AND id=:id")
    suspend fun find(uid: String, id: String): HistoryRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(row: HistoryRow)
    @Query("UPDATE HistoryRow SET paid=1 WHERE owner=:uid AND id=:id")
    suspend fun pay(uid: String, id: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertActive(booking: ActiveBooking): Long
    @Query("SELECT * FROM ActiveBooking WHERE owner=:uid") suspend fun active(uid: String): ActiveBooking?
    @Query("UPDATE ActiveBooking SET submitted=1 WHERE owner=:uid AND id=:id")
    suspend fun confirmBooking(uid: String, id: String)
    @Query("UPDATE ActiveBooking SET cancellationRequested=1 WHERE owner=:uid AND id=:id")
    suspend fun recordCancellationRequest(uid: String, id: String)
    @Query("DELETE FROM ActiveBooking WHERE owner=:uid AND id=:id")
    suspend fun clearActive(uid: String, id: String)
}
@Database(entities = [HistoryRow::class, ActiveBooking::class], version = 3, exportSchema = false)
abstract class TaxiDatabase : RoomDatabase() { abstract fun dao(): TaxiDao }
private val Context.settings by preferencesDataStore("settings")
private const val LEGACY_SETTINGS_OWNER = "legacy_settings_owner"
private const val LEGACY_SETTINGS_IMPORTED = "legacy_settings_imported"
private val legacyLargeText = booleanPreferencesKey("large_text")
private fun largeTextKey(uid: String) = booleanPreferencesKey("large_text_$uid")

private val Context.legacyUiPreferences
    get() = getSharedPreferences("campus_ui", Context.MODE_PRIVATE)

// Legacy settings have no owner. Keep them with the session already signed in at upgrade.
internal fun Context.assignLegacySettingsOwner(signedInUid: String?) {
    val legacy = legacyUiPreferences
    if (!legacy.contains(LEGACY_SETTINGS_OWNER)) {
        legacy.edit().putString(LEGACY_SETTINGS_OWNER, signedInUid.orEmpty()).apply()
    }
}

internal fun Context.riderPreferences(uid: String): SharedPreferences {
    val prefs = getSharedPreferences("rider_settings_${Uri.encode(uid)}", Context.MODE_PRIVATE)
    val legacy = legacyUiPreferences
    if (legacy.getString(LEGACY_SETTINGS_OWNER, null) == uid &&
        !prefs.getBoolean(LEGACY_SETTINGS_IMPORTED, false)) {
        val edit = prefs.edit()
        for ((key, value) in legacy.all) {
            if (prefs.contains(key)) continue
            when {
                key == "payment_method" && value is String -> edit.putString(key, value)
                key == "pickup_date" && value is Long -> edit.putLong(key, value)
                key in setOf("pickup_hour", "pickup_minute") && value is Int -> edit.putInt(key, value)
                (key == "destination_confirmed" || key.startsWith("preference_")) && value is Boolean ->
                    edit.putBoolean(key, value)
            }
        }
        edit.putBoolean(LEGACY_SETTINGS_IMPORTED, true).apply()
    }
    return prefs
}

fun Context.largeText(uid: String): Flow<Boolean> {
    val key = largeTextKey(uid)
    val ownsLegacySetting = legacyUiPreferences.getString(LEGACY_SETTINGS_OWNER, null) == uid
    return settings.data.map { values ->
        values[key] ?: (ownsLegacySetting && values[legacyLargeText] == true)
    }
}

suspend fun Context.saveLargeText(uid: String, enabled: Boolean) {
    settings.edit { it[largeTextKey(uid)] = enabled }
}

val paymentMethods = listOf("Demo wallet", "Cash simulation")
var SharedPreferences.paymentMethod: String
    get() = getString("payment_method", null)?.takeIf { it in paymentMethods } ?: paymentMethods.first()
    set(value) {
        if (value in paymentMethods) edit().putString("payment_method", value).apply()
    }
