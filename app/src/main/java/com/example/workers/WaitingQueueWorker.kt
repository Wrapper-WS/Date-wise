package com.example.workers

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.ai.DatewiseAiConfig
import com.example.data.ai.ExtractedEventDraft
import com.example.data.ai.ExtractionResult
import com.example.data.ai.FlyerImageStore
import com.example.data.ai.GeminiApiFlyerReaderRepository
import com.example.data.ai.GeminiRequestCoordinator
import com.example.data.ai.ReadingFailureReason
import com.example.data.local.DatewiseDatabase
import com.example.data.local.LocalScheduleRepository
import com.example.data.local.WaitingKind
import com.example.data.local.WaitingStatus
import com.example.data.prefs.SecureKeyStore
import com.example.reminders.ReminderScheduler
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared single-pass processor for the offline waiting queue.
 * Runs at most one automatic pass when internet returns:
 * - Processes items one at a time with at least 6 seconds between items.
 * - Never runs while a rate-limit cooldown is active.
 * - Stops completely at the first 429 or fatal/offline error.
 * - Never retries in a loop.
 */
object WaitingQueueProcessor {
    private const val RECONNECT_DEBOUNCE_MS = 10_000L
    private val isRunning = AtomicBoolean(false)
    private val lastCompletedAtMs = AtomicLong(0L)

    suspend fun processOnceWhenOnline(appContext: Context) {
        val context = appContext.applicationContext
        val keyStore = SecureKeyStore(context)
        GeminiRequestCoordinator.initFromStore(keyStore)
        if (GeminiRequestCoordinator.remainingCooldownSeconds() > 0) return

        val now = System.currentTimeMillis()
        if (now - lastCompletedAtMs.get() < RECONNECT_DEBOUNCE_MS) return
        if (!isRunning.compareAndSet(false, true)) return

        try {
            val db = DatewiseDatabase.getInstance(context)
            val scheduleRepo = LocalScheduleRepository(db.eventDao(), db.waitingItemDao())
            val pending = scheduleRepo.getPendingWaiting()
            if (pending.isEmpty()) return

            val imageStore = FlyerImageStore(context)
            val flyerReader = GeminiApiFlyerReaderRepository(imageStore, keyStore)
            if (!flyerReader.hasEffectiveKey()) return

            var newlyReady = 0

            for ((index, item) in pending.withIndex()) {
                if (GeminiRequestCoordinator.remainingCooldownSeconds() > 0) {
                    break
                }
                if (index > 0) {
                    delay(DatewiseAiConfig.WAITING_ITEM_GAP_MS)
                    if (GeminiRequestCoordinator.remainingCooldownSeconds() > 0) {
                        break
                    }
                }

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
                    ExtractionResult.NotConfigured -> break
                    is ExtractionResult.NothingFound -> {
                        // Leave in queue so the user can delete or type it manually
                    }
                    is ExtractionResult.Failure -> {
                        when (outcome.reason) {
                            ReadingFailureReason.TOO_MANY_REQUESTS,
                            ReadingFailureReason.NO_FREE_ALLOWANCE,
                            ReadingFailureReason.KEY_REJECTED,
                            ReadingFailureReason.MODEL_PROBLEM,
                            ReadingFailureReason.NO_INTERNET,
                            -> break
                            ReadingFailureReason.GOOGLE_BUSY,
                            ReadingFailureReason.UNREADABLE_REPLY,
                            ReadingFailureReason.NOTHING_FOUND,
                            -> Unit
                        }
                    }
                }
            }

            if (newlyReady > 0) {
                ReminderScheduler(context).postReadyWaitingNotification(newlyReady)
            }
        } finally {
            lastCompletedAtMs.set(System.currentTimeMillis())
            isRunning.set(false)
        }
    }
}

/**
 * One-shot background worker that runs ONCE when internet returns for offline-queued items.
 * Never returns Result.retry() so it never loops or floods requests after a 429.
 */
class WaitingQueueWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        WaitingQueueProcessor.processOnceWhenOnline(applicationContext)
        return Result.success()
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
