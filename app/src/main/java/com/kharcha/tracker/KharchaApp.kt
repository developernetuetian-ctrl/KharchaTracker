package com.kharcha.tracker

import android.app.Application
import com.kharcha.tracker.data.DefaultsSeeder
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class KharchaApp : Application() {
    @Inject lateinit var seeder: DefaultsSeeder
    @Inject lateinit var notifier: com.kharcha.tracker.notify.TxNotifier

    override fun onCreate() {
        super.onCreate()
        notifier.createChannels()
        com.kharcha.tracker.work.Scheduler.scheduleScheduledExpenseCheck(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { seeder.seedIfEmpty() }
    }
}
