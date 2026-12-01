package com.example.folio.data.network

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.folio.FolioApplication
import kotlinx.coroutines.CancellationException

class WidgetPeriodicRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? FolioApplication ?: return Result.failure()
        return try {
            app.marketRefreshOperation.refresh()
            val fastIntervalMinutes = inputData.getInt(
                FAST_REFRESH_INTERVAL_MINUTES_KEY,
                0,
            )
            if (fastIntervalMinutes > 0) {
                app.enqueueNextFastWidgetRefresh(fastIntervalMinutes)
            }
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val FAST_REFRESH_INTERVAL_MINUTES_KEY = "fast_refresh_interval_minutes"
    }
}
