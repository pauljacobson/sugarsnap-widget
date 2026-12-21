package com.sugarsnap.widget.worker

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sugarsnap.widget.data.NightscoutClient
import com.sugarsnap.widget.data.SettingsStore
import com.sugarsnap.widget.widget.GlucoseKeys
import com.sugarsnap.widget.widget.GlucoseWidget
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class GlucoseFetchWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val manager = GlanceAppWidgetManager(applicationContext)
        val glanceIds = manager.getGlanceIds(GlucoseWidget::class.java)
        if (glanceIds.isEmpty()) {
            // No widgets are placed on the home screen; stop polling until one is added.
            return Result.success()
        }

        val settings = SettingsStore.get(applicationContext)
        val isConfigured = settings.nightscoutUrl.isNotBlank()
        if (!isConfigured) {
            glanceIds.forEach { glanceId ->
                updateAppWidgetState(applicationContext, glanceId) { prefs ->
                    prefs[GlucoseKeys.CONFIGURED] = false
                }
            }
            GlucoseWidget().updateAll(applicationContext)
            return Result.success()
        }

        try {
            val reading = NightscoutClient.fetchLatest(settings).getOrNull()

            glanceIds.forEach { glanceId ->
                updateAppWidgetState(applicationContext, glanceId) { prefs ->
                    prefs[GlucoseKeys.CONFIGURED] = true
                    if (reading != null) {
                        prefs[GlucoseKeys.SGV] = reading.sgv
                        prefs[GlucoseKeys.DIRECTION] = reading.direction
                        prefs[GlucoseKeys.TIMESTAMP] = reading.timestampMillis
                    }
                    prefs[GlucoseKeys.LOW] = settings.lowThreshold
                    prefs[GlucoseKeys.HIGH] = settings.highThreshold
                    prefs[GlucoseKeys.URGENT_HIGH] = settings.urgentHighThreshold
                }
            }

            // Always re-render so reading age ticks up and stale state activates during outages.
            GlucoseWidget().updateAll(applicationContext)
        } catch (cancelled: CancellationException) {
            // Never reschedule when the worker was explicitly cancelled (e.g. last widget removed).
            throw cancelled
        } catch (_: Exception) {
            // Keep existing value; stale indicator handles prolonged outages.
        }

        if (!isStopped) {
            scheduleNext(applicationContext)
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "glucose_poll"
        private const val POLL_INTERVAL_MINUTES = 5L

        /** Immediately polls Nightscout and replaces any pending scheduled poll. */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<GlucoseFetchWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        /**
         * Appends the next 5-minute poll after the currently running worker finishes.
         * Using APPEND_OR_REPLACE avoids cancelling the in-flight worker itself.
         */
        fun scheduleNext(context: Context) {
            val request = OneTimeWorkRequestBuilder<GlucoseFetchWorker>()
                .setInitialDelay(POLL_INTERVAL_MINUTES, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }

        /** Cancels polling when all widget instances are removed from the home screen. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
