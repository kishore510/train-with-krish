package dev.krishnabuilds.fitness.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.work.WorkManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.krishnabuilds.fitness.ai.ApiSchemas
import dev.krishnabuilds.fitness.ai.CheckInWriter
import dev.krishnabuilds.fitness.ai.HttpPlanClient
import dev.krishnabuilds.fitness.ai.MealPlanGenerator
import dev.krishnabuilds.fitness.ai.NutritionistAi
import dev.krishnabuilds.fitness.ai.PlanClient
import dev.krishnabuilds.fitness.ai.ProxyInviteClient
import dev.krishnabuilds.fitness.ai.WorkoutPlanGenerator
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.notify.CheckInWeeklyReviewSource
import dev.krishnabuilds.fitness.notify.WeeklyReviewSource
import dev.krishnabuilds.fitness.data.db.BodyMeasurementDao
import dev.krishnabuilds.fitness.data.db.CycleDao
import dev.krishnabuilds.fitness.data.db.CheckInDao
import dev.krishnabuilds.fitness.data.db.DietTemplateDao
import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.db.MealDao
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.data.db.ProgressPhotoDao
import dev.krishnabuilds.fitness.data.db.ReminderDao
import dev.krishnabuilds.fitness.data.db.WaterDao
import dev.krishnabuilds.fitness.data.db.WorkoutDao
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.repo.ExerciseLibraryProvider
import dev.krishnabuilds.fitness.data.health.HealthConnectSteps
import dev.krishnabuilds.fitness.data.health.StepsSource
import dev.krishnabuilds.fitness.data.prefs.KeystoreTokenCipher
import dev.krishnabuilds.fitness.data.prefs.TokenCipher
import kotlinx.coroutines.Dispatchers
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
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
    @Provides fun mealDao(db: AppDatabase): MealDao = db.mealDao()
    @Provides fun dietTemplateDao(db: AppDatabase): DietTemplateDao = db.dietTemplateDao()
    @Provides fun workoutDao(db: AppDatabase): WorkoutDao = db.workoutDao()
    @Provides fun reminderDao(db: AppDatabase): ReminderDao = db.reminderDao()
    @Provides fun progressPhotoDao(db: AppDatabase): ProgressPhotoDao = db.progressPhotoDao()
    @Provides fun checkInDao(db: AppDatabase): CheckInDao = db.checkInDao()
    @Provides fun bodyMeasurementDao(db: AppDatabase): BodyMeasurementDao = db.bodyMeasurementDao()
    @Provides fun cycleDao(db: AppDatabase): CycleDao = db.cycleDao()

    @Provides @Singleton
    fun planClient(
        @ApplicationContext context: Context,
        settings: AiSettingsStore,
        exercises: ExerciseLibraryProvider,
    ): PlanClient {
        // Own-key mode builds the same JSON Schemas the Worker does, from the bundled files.
        val schemas = ApiSchemas(
            read = { path -> context.assets.open(path).bufferedReader().use { it.readText() } },
            exerciseIds = { exercises.library.all.map { it.id } },
        )
        return HttpPlanClient(settings::credentials, Dispatchers.IO, schemas, settings.limiter)
    }

    @Provides @Singleton
    fun proxyInviteClient(settings: AiSettingsStore): ProxyInviteClient = ProxyInviteClient(settings::proxyCredentials, Dispatchers.IO)

    @Provides fun mealPlanGenerator(client: PlanClient): MealPlanGenerator = MealPlanGenerator(client)

    @Provides fun nutritionistAi(client: PlanClient): NutritionistAi = NutritionistAi(client)

    @Provides fun workoutPlanGenerator(client: PlanClient): WorkoutPlanGenerator = WorkoutPlanGenerator(client)

    @Provides fun checkInWriter(client: PlanClient): CheckInWriter = CheckInWriter(client)

    @Provides fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)

    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    /** Injected so tests can pin "now". Reads the phone's time zone on every call, so
     *  a time zone change (travel) takes effect without restarting the app. */
    @Provides @Singleton
    fun clock(): Clock = SystemZoneClock
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun tokenCipher(impl: KeystoreTokenCipher): TokenCipher
    @Binds abstract fun weeklyReview(impl: CheckInWeeklyReviewSource): WeeklyReviewSource
    @Binds abstract fun steps(impl: HealthConnectSteps): StepsSource
}

private object SystemZoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
    override fun millis(): Long = System.currentTimeMillis()
}
