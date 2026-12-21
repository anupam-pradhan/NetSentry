/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.netsentry.app.engine.Notifier
import com.netsentry.app.rules.Features
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Weekly privacy digest (Free): one quiet notification with the week's blocked count and trackers. */
class DigestJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        History.init(this)
        if (!Features.value.weeklyDigest) return false
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val (blocked, trackers, companies) = History.weekSummary()
                if (blocked > 0 || trackers > 0) Notifier.digest(this@DigestJob, blocked, trackers, companies)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    companion object {
        private const val JOB_ID = 7102
        private const val WEEK_MS = 7 * 24 * 3_600_000L

        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, DigestJob::class.java))
                .setPeriodic(WEEK_MS)
                .setPersisted(true)
                .build()
            runCatching { js.schedule(job) }
        }
    }
}
