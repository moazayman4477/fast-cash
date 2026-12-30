package com.cashquick.ussd.update

import android.app.job.JobParameters
import android.app.job.JobService
import com.cashquick.ussd.analytics.PostHogClient
import java.util.concurrent.Executors

class UpdateCheckJobService : JobService() {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FastCash-UpdateJob").apply { isDaemon = true }
    }

    @Volatile
    private var cancelled = false

    override fun onStartJob(params: JobParameters?): Boolean {
        cancelled = false
        executor.execute {
            try {
                if (!cancelled) {
                    PostHogClient.flushBlocking(applicationContext)
                }
                if (!cancelled) {
                    UpdateManager.checkBlocking(applicationContext, force = false)
                }
            } finally {
                if (!cancelled && params != null) {
                    jobFinished(params, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        cancelled = true
        return true
    }
}
