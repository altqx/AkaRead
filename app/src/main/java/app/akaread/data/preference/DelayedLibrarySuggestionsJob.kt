package app.akaread.data.preference

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.akaread.ui.library.LibraryPresenter
import app.akaread.di.AppGraph
import java.util.concurrent.TimeUnit

class DelayedLibrarySuggestionsJob(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        val preferences = AppGraph.get().preferencesHelper
        if (preferences.showLibrarySearchSuggestions().isNotSet()) {
            val sourceManager = AppGraph.get().sourceManager
            sourceManager.awaitLoaded()
            preferences.showLibrarySearchSuggestions().set(true)
            LibraryPresenter.setSearchSuggestion(preferences, AppGraph.get().databaseHelper, sourceManager)
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "DelayedLibrarySuggestions"

        fun setupTask(
            context: Context,
            enabled: Boolean,
        ) {
            if (enabled) {
                val request =
                    OneTimeWorkRequestBuilder<DelayedLibrarySuggestionsJob>()
                        .setInitialDelay(1, TimeUnit.DAYS)
                        .addTag(TAG)
                        .build()

                WorkManager.getInstance(context).enqueueUniqueWork(TAG, ExistingWorkPolicy.KEEP, request)
            } else {
                WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
            }
        }
    }
}
