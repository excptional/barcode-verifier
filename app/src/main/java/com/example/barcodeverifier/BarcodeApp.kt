package com.example.barcodeverifier

import android.app.Application
import androidx.room.Room
import com.example.barcodeverifier.data.AppDatabase
import com.example.barcodeverifier.data.Repository
import com.example.barcodeverifier.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Simple manual dependency container (no DI framework needed at this size). */
class AppContainer(val app: Application) {
    val db: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "barcode.db")
        .fallbackToDestructiveMigration()
        .build()
    val repo = Repository(db)
    val settings = Settings(app)
    val auth = com.example.barcodeverifier.data.AuthManager(app)
    /** For work that must outlive a screen, e.g. saving a finished session. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class BarcodeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
