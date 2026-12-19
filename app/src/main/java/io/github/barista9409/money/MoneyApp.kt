package io.github.barista9409.money

import android.app.Application
import io.github.barista9409.money.sync.MfSyncWorker
import io.github.barista9409.money.update.UpdateWorker

class MoneyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UpdateWorker.createChannel(this)
        UpdateWorker.schedule(this)
        MfSyncWorker.createChannel(this)
        MfSyncWorker.schedule(this)
    }
}
