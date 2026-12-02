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
import com.example.data.local.DatewiseDatabase
import com.example.data.local.LocalScheduleRepository
import com.example.data.local.WaitingKind
import com.example.data.local.WaitingStatus
import com.example.data.prefs.SecureKeyStore
import com.example.reminders.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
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
            val outcome = executeWithSingleRetry {
                when (item.waitingKind) {
                    WaitingKind.FLYER -> {
                        val path = item.flyerPath
                        if (path.isNullOrBlank()) {
                            ExtractionResult.NothingFound
                        } else {
                            flyerReader.readFlyer(path)
                        }
                    }
                    WaitingKind.MESSAGE -> {
                        val raw = item.rawText
                        if (raw.isNullOrBlank()) {
                            ExtractionResult.NothingFound
                        } else {
                            flyerReader.readMessage(raw)
                        }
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
                ExtractionResult.NothingFound -> {
                    // Keep in queue so the user can still delete or type it manually
                }
                is ExtractionResult.Error -> {
                    hadTransientFailure = true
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

    private suspend fun executeWithSingleRetry(
        block: suspend () -> ExtractionResult,
    ): ExtractionResult {
        var lastResult: ExtractionResult = ExtractionResult.Error("Temporary failure")
        repeat(2) {
            val outcome = try {
                block()
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                ExtractionResult.Error("Timed out")
            } catch (_: Exception) {
                ExtractionResult.Error("Temporary failure")
            }
            when (outcome) {
                is ExtractionResult.Success,
                ExtractionResult.NotConfigured,
                -> return outcome
                ExtractionResult.NothingFound,
                is ExtractionResult.Error,
                -> lastResult = outcome
            }
        }
        return lastResult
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
