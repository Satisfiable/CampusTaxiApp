package edu.kmu.campustaxi
import android.content.Context
import android.content.SharedPreferences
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
data class ActiveBooking(@PrimaryKey val owner: String, val id: String, val requestJson: String)
@Dao
interface TaxiDao {
    @Query("SELECT * FROM HistoryRow WHERE owner=:uid ORDER BY savedAt DESC")
    fun history(uid: String): Flow<List<HistoryRow>>
    @Query("SELECT * FROM HistoryRow WHERE owner=:uid AND id=:id")
    suspend fun find(uid: String, id: String): HistoryRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(row: HistoryRow)
    @Query("UPDATE HistoryRow SET paid=1 WHERE owner=:uid AND id=:id")
    suspend fun pay(uid: String, id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveActive(booking: ActiveBooking)
    @Query("SELECT * FROM ActiveBooking WHERE owner=:uid") suspend fun active(uid: String): ActiveBooking?
    @Query("DELETE FROM ActiveBooking WHERE owner=:uid") suspend fun clearActive(uid: String)
}
@Database(entities = [HistoryRow::class, ActiveBooking::class], version = 2, exportSchema = false)
abstract class TaxiDatabase : RoomDatabase() { abstract fun dao(): TaxiDao }
val Context.settings by preferencesDataStore("settings")
private val LARGE_TEXT = booleanPreferencesKey("large_text")
fun Context.largeText() = settings.data.map { it[LARGE_TEXT] ?: false }
suspend fun Context.saveLargeText(enabled: Boolean) {
    settings.edit { it[LARGE_TEXT] = enabled }
}

val paymentMethods = listOf("Demo wallet", "Cash simulation")
var SharedPreferences.paymentMethod: String
    get() = getString("payment_method", null)?.takeIf { it in paymentMethods } ?: paymentMethods.first()
    set(value) {
        if (value in paymentMethods) edit().putString("payment_method", value).apply()
    }
