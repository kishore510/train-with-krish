package dev.krishnabuilds.fitness.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.data.db.WaterDao
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()

    @Provides fun profileDao(db: AppDatabase): ProfileDao = db.profileDao()
    @Provides fun waterDao(db: AppDatabase): WaterDao = db.waterDao()
    @Provides fun journalDao(db: AppDatabase): JournalDao = db.journalDao()

    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    /** Injected so tests can pin "now". */
    @Provides @Singleton
    fun clock(): Clock = Clock.systemDefaultZone()
}
