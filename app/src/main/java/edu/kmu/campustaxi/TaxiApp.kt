package edu.kmu.campustaxi
import android.app.Application
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class TaxiApp : Application() {
    private val activeBookingMigration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `ActiveBooking` (`owner` TEXT NOT NULL, `id` TEXT NOT NULL, `requestJson` TEXT NOT NULL, PRIMARY KEY(`owner`))")
            db.execSQL("INSERT INTO `ActiveBooking` (`owner`, `id`, `requestJson`) SELECT `owner`, `id`, `requestJson` FROM `Pending`")
            db.execSQL("DROP TABLE `Pending`")
        }
    }
    private val submissionMigration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE ActiveBooking ADD COLUMN submitted INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE ActiveBooking ADD COLUMN cancellationRequested INTEGER NOT NULL DEFAULT 0")
        }
    }
    var configError: String? = null
    lateinit var auth: FirebaseAuth
    lateinit var cloud: Cloud
    lateinit var db: TaxiDatabase
    override fun onCreate() {
        super.onCreate()
        db = Room.databaseBuilder(this, TaxiDatabase::class.java, "campus-taxi.db")
            .addMigrations(activeBookingMigration, submissionMigration).build()
        getSharedPreferences("campus_ui", MODE_PRIVATE).edit().remove("driver_note").apply()
        if (listOf(BuildConfig.API_KEY, BuildConfig.APP_ID, BuildConfig.PROJECT_ID,
                BuildConfig.DATABASE_URL).any { it.isBlank() || it.contains("replace-with") }) {
            configError = "Fill in firebase.properties and rebuild."
            return
        }
        try {
            val app = FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
                .setApiKey(BuildConfig.API_KEY).setApplicationId(BuildConfig.APP_ID)
                .setProjectId(BuildConfig.PROJECT_ID).setDatabaseUrl(BuildConfig.DATABASE_URL)
                .build())
            auth = FirebaseAuth.getInstance(app)
            assignLegacySettingsOwner(auth.currentUser?.uid)
            cloud = Cloud(auth, FirebaseDatabase.getInstance(app), BuildConfig.DATABASE_URL)
        } catch (e: Exception) {
            configError = "Check firebase.properties and rebuild."
        }
    }
}
