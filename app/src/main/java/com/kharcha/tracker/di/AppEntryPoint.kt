package com.kharcha.tracker.di

import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.BackupService
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.notify.TxNotifier
import com.kharcha.tracker.sms.SmsIngestor
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** For non-injectable callers: WorkManager workers and instrumented tests. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppEntryPoint {
    fun db(): AppDatabase
    fun prefs(): AppPrefs
    fun notifier(): TxNotifier
    fun ingestor(): SmsIngestor
    fun backup(): BackupService
}
