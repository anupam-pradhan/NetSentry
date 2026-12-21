/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.app.job.JobParameters
import android.app.job.JobService
import com.netsentry.app.rules.Backup
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.Rules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Every 15 minutes: restart protection if it died (watchdog setting), then the daily auto-backup if due. */
class WatchdogJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Rules.init(this)
        if (Features.value.watchdog) Guard.restore(this, shield = true)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { Backup.autoBackupIfDue(this@WatchdogJob) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}
