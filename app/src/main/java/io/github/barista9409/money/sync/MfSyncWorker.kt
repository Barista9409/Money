package io.github.barista9409.money.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.barista9409.money.MainActivity
import io.github.barista9409.money.R
import io.github.barista9409.money.Settings
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 半日に1回、マネーフォワードから同期する。ログインが切れていたら知らせる */
class MfSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val s = Settings(applicationContext)
        if (!s.mfAutoSync || s.token.isBlank()) return Result.success()
        return try {
            MfSync.run(applicationContext)
            Result.success()
        } catch (_: MfClient.LoginRequired) {
            Settings(applicationContext).lastMfResult = "失敗：ログインが切れています"
            notifyLogin(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e // 途中で止められただけ（電波が切れたなど）。失敗とは書かず、あとで続きをやり直す
        } catch (e: Exception) {
            Settings(applicationContext).lastMfResult = "失敗：${MfSync.errorText(e)}"
            // つながらないだけなら、10分・20分・40分…と間を空けて、5時間ほどやり直す
            if (runAttemptCount < (if (e is IOException) 5 else 2)) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val NAME = "mf-sync"
        const val CHANNEL = "mf-sync"

        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (!Settings(context).mfAutoSync) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<MfSyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "マネーフォワードとの同期", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }

        fun notifyLogin(context: Context) {
            val intent = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("マネーフォワードに再ログインしてください")
                .setContentText("ログインが切れたため、同期できませんでした")
                .setContentIntent(pi).setAutoCancel(true).build()
            runCatching { NotificationManagerCompat.from(context).notify(2, n) }
        }
    }
}
