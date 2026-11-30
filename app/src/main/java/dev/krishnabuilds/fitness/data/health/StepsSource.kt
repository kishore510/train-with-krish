package dev.krishnabuilds.fitness.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.Period
import javax.inject.Inject
import javax.inject.Singleton

/** Daily step totals from somewhere outside the app. Every call is safe when there is none. */
interface StepsSource {
    /** Health Connect is on this phone and up to date. */
    fun isAvailable(): Boolean

    /** The person let the app read steps. */
    suspend fun hasPermission(): Boolean

    /** Steps per day over [from]..[to] (both included), or null when they can't be read. */
    suspend fun dailySteps(from: LocalDate, to: LocalDate): Map<LocalDate, Long>?
}

/**
 * Reads steps from Health Connect, where Samsung Health, Fitbit, Google Fit, Garmin and
 * the phone itself share them. Totals come from Health Connect's own aggregate, which
 * counts a walk once when a phone and a watch both recorded it.
 */
@Singleton
class HealthConnectSteps @Inject constructor(@ApplicationContext private val context: Context) : StepsSource {

    override fun isAvailable(): Boolean = try {
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    } catch (e: Exception) {
        false
    }

    override suspend fun hasPermission(): Boolean {
        if (!isAvailable()) return false
        return try {
            HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(PERMISSIONS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun dailySteps(from: LocalDate, to: LocalDate): Map<LocalDate, Long>? {
        if (!isAvailable()) return null
        return try {
            HealthConnectClient.getOrCreate(context).aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    // Local times, so a "day" is the phone's day wherever the steps were taken.
                    timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                ),
            ).associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Permission taken back, Health Connect busy or rate-limited: show nothing, not an error.
            null
        }
    }

    companion object {
        val PERMISSIONS: Set<String> = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    }
}
