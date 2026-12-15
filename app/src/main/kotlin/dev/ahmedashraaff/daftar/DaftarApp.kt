package dev.ahmedashraaff.daftar

import android.app.Application
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DaftarApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Opened on first use, off the main thread. Throws if the stored key cannot open it. */
    val database by lazy { DaftarDatabase.open(this) }
    val ledger by lazy { Ledger(database) }

    override fun onCreate() {
        super.onCreate()
        CatchUpWorker.runNow(this)
        CatchUpWorker.runDaily(this)
    }
}
