package dev.thegreat.nearwake

import android.app.job.JobParameters
import android.app.job.JobService

/** Periodic re-registration of the wake scan (see Arm.scheduleRearm). */
class RearmJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Arm.arm(this)
        return false
    }

    override fun onStopJob(params: JobParameters?) = false
}
