package com.example.workers

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.ai.ExtractedEventDraft
import com.example.data.ai.ExtractionResult
import com.example.data.ai.FlyerImageStore
import com.example.data.ai.GeminiApiFlyerReaderRepository
import com.example.data.ai.ReadingFailureReason
import com.example.data.local.DatewiseDatabase
import com.example.data.local.LocalScheduleRepository
import com.example.data.local.WaitingKind
import com.example.data.local.WaitingStatus
import com.example.data.prefs.SecureKeyStore
import com.example.reminders.ReminderScheduler
import java.util.concurrent.TimeUnit

/**
 * Background worker that processes offline-queued flyers and messages as soon as
 * network connectivity returns, then notifies the user when they are ready to check.
 */
class WaitingQueueWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val db = DatewiseDatabase.getInstance(applicationContext)
        val scheduleRepo = LocalScheduleRepository(db.eventDao(), db.waitingItemDao())
        val pending = scheduleRepo.getPendingWaiting()
        if (pending.isEmpty()) return Result.success()

        val imageStore = FlyerImageStore(applicationContext)
        val keyStore = SecureKeyStore(applicationContext)
        val flyerReader = GeminiApiFlyerReaderRepository(imageStore, keyStore)

        var newlyReady = 0
        var hadTransientFailure = false

        for (item in pending) {
            val outcome = when (item.waitingKind) {
                WaitingKind.FLYER -> {
                    val path = item.flyerPath
                    if (path.isNullOrBlank()) {
                        ExtractionResult.NothingFound()
                    } else {
                        flyerReader.readFlyer(path)
                    }
                }
                WaitingKind.MESSAGE -> {
                    val raw = item.rawText
                    if (raw.isNullOrBlank()) {
                        ExtractionResult.NothingFound()
                    } else {
                        flyerReader.readMessage(raw)
                    }
                }
            }

            when (outcome) {
                is ExtractionResult.Success -> {
                    if (outcome.events.isNotEmpty()) {
                        scheduleRepo.updateWaiting(
                            item.copy(
                                status = WaitingStatus.READY.name,
                                extractedPayload = ExtractedEventDraft.serializeList(outcome.events),
                            ),
                        )
                        newlyReady += 1
                    }
                }
                ExtractionResult.NotConfigured -> {
                    return Result.success()
                }
                is ExtractionResult.NothingFound -> {
                    // Keep in queue so the user can still delete or type it manually
                }
                is ExtractionResult.Failure -> {
                    when (outcome.reason) {
                        ReadingFailureReason.KEY_REJECTED,
                        ReadingFailureReason.MODEL_PROBLEM,
                        -> return Result.success()
                        ReadingFailureReason.NO_INTERNET,
                        ReadingFailureReason.GOOGLE_BUSY,
                        ReadingFailureReason.TOO_MANY_REQUESTS,
                        -> hadTransientFailure = true
                        ReadingFailureReason.UNREADABLE_REPLY,
                        ReadingFailureReason.NOTHING_FOUND,
                        -> Unit
                    }
                }
            }
        }

        if (newlyReady > 0) {
            ReminderScheduler(applicationContext).postReadyWaitingNotification(newlyReady)
        }

        return if (hadTransientFailure && runAttemptCount < 3) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}

object WaitingQueueScheduler {
    private const val UNIQUE_WORK_NAME = "datewise_waiting_queue_sync"

    fun enqueueWhenOnline(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<WaitingQueueWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
