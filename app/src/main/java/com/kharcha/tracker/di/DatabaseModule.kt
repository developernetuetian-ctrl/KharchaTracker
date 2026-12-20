package com.kharcha.tracker.di

import android.content.Context
import androidx.room.Room
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.Migrations
import com.kharcha.tracker.data.security.DbKeyProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext ctx: Context, keys: DbKeyProvider): AppDatabase {
        System.loadLibrary("sqlcipher")
        return Room.databaseBuilder(ctx, AppDatabase::class.java, "kharcha.db")
            .openHelperFactory(SupportOpenHelperFactory(keys.passphrase()))
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE) // single connection: needed by BackupService ATTACH
            .addMigrations(*Migrations.ALL)
            .build()
    }
}
