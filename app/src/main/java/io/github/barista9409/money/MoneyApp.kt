package io.github.barista9409.money

import android.app.Application
import io.github.barista9409.money.update.UpdateWorker

class MoneyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UpdateWorker.createChannel(this)
        UpdateWorker.schedule(this)
    }
}
