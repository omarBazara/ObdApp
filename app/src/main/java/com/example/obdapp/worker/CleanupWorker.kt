package com.example.obdapp.worker

import android.content.Context
import androidx.work.*
import com.example.obdapp.data.ObdDatabase
import java.util.concurrent.TimeUnit

class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val days = inputData.getInt("days", 7)
        ObdDatabase.get(applicationContext).dao()
            .deleteOlder(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong()))
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, days: Int) {
            val request = PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS)
                .setInputData(workDataOf("days" to days)).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "obd_history_cleanup", ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }
    }
}
