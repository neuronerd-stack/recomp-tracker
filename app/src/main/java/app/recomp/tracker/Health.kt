package app.recomp.tracker

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.recomp.core.HealthDay
import app.recomp.core.WeightEntry
import java.time.Duration
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId

/**
 * Reads what MyFitnessPal (nutrition), Renpho Health (weight, body fat) and Zepp
 * (steps, sleep, swims) write into Android Health Connect. Read-only: this app never writes there.
 */
object Health {
    val permissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(NutritionRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
    )
    const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    private val SWIM_TYPES = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER,
    )

    fun available(ctx: Context) = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE

    fun client(ctx: Context): HealthConnectClient? = if (available(ctx)) HealthConnectClient.getOrCreate(ctx) else null

    suspend fun granted(ctx: Context): Set<String> =
        client(ctx)?.permissionController?.getGrantedPermissions() ?: emptySet()

    data class SyncResult(val today: HealthDay, val stepsByDay: Map<LocalDate, Long>, val weights: List<WeightEntry>)

    /** Reads today's numbers, the last 14 days of steps, and up to a year of weigh-ins. */
    suspend fun sync(ctx: Context, today: LocalDate, since: LocalDate): SyncResult? {
        val c = client(ctx) ?: return null
        val have = c.permissionController.getGrantedPermissions()
        if (have.isEmpty()) return null
        val zone = ZoneId.systemDefault()
        val dayStart = today.atStartOfDay(zone).toInstant()
        val now = java.time.Instant.now()
        val todayRange = TimeRangeFilter.between(dayStart, now)
        fun has(p: String) = p in have

        var steps: Long? = null
        val stepsByDay = mutableMapOf<LocalDate, Long>()
        if (has(HealthPermission.getReadPermission(StepsRecord::class))) {
            val groups = c.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(today.minusDays(13).atStartOfDay(), today.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                )
            )
            for (g in groups) {
                val n = g.result[StepsRecord.COUNT_TOTAL] ?: continue
                stepsByDay[g.startTime.toLocalDate()] = n
            }
            steps = stepsByDay[today] ?: 0L
        }

        var protein: Double? = null
        var calories: Double? = null
        if (has(HealthPermission.getReadPermission(NutritionRecord::class))) {
            val r = c.aggregate(AggregateRequest(setOf(NutritionRecord.PROTEIN_TOTAL, NutritionRecord.ENERGY_TOTAL), todayRange))
            protein = r[NutritionRecord.PROTEIN_TOTAL]?.inGrams
            calories = r[NutritionRecord.ENERGY_TOTAL]?.inKilocalories
        }

        val weights = mutableListOf<WeightEntry>()
        if (has(HealthPermission.getReadPermission(WeightRecord::class))) {
            val from = since.minusDays(7).atStartOfDay(zone).toInstant()
            val fat = if (has(HealthPermission.getReadPermission(BodyFatRecord::class)))
                readAll(c, BodyFatRecord::class, TimeRangeFilter.between(from, now))
                    .associate { it.time.atZone(zone).toLocalDate() to it.percentage.value } else emptyMap()
            val recs = readAll(c, WeightRecord::class, TimeRangeFilter.between(from, now))
            // One reading per day: the earliest (the morning weigh-in).
            recs.groupBy { it.time.atZone(zone).toLocalDate() }.forEach { (d, xs) ->
                val first = xs.minBy { it.time }
                val src = sourceName(first.metadata.dataOrigin.packageName)
                weights += WeightEntry(d, first.weight.inPounds, fat[d], src)
            }
        }

        var sleep: Long? = null
        if (has(HealthPermission.getReadPermission(SleepSessionRecord::class))) {
            val from = today.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
            val to = today.atTime(14, 0).atZone(zone).toInstant()
            val r = readAll(c, SleepSessionRecord::class, TimeRangeFilter.between(from, minOf(to, now)))
            if (r.isNotEmpty()) sleep = r.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
        }

        var swim: Long? = null
        if (has(HealthPermission.getReadPermission(ExerciseSessionRecord::class))) {
            val r = readAll(c, ExerciseSessionRecord::class, todayRange).filter { it.exerciseType in SWIM_TYPES }
            if (r.isNotEmpty()) swim = r.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
        }

        val todayWeight = weights.firstOrNull { it.date == today }
        return SyncResult(
            HealthDay(steps, protein, calories, todayWeight?.lb, todayWeight?.bodyFatPct, sleep, swim),
            stepsByDay, weights,
        )
    }

    private suspend fun <T : androidx.health.connect.client.records.Record> readAll(
        c: HealthConnectClient, type: kotlin.reflect.KClass<T>, range: TimeRangeFilter,
    ): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val resp = c.readRecords(ReadRecordsRequest(type, range, pageToken = token))
            out += resp.records
            token = resp.pageToken
        } while (token != null)
        return out
    }

    fun sourceName(pkg: String): String = when {
        pkg.contains("renpho", true) -> "Renpho"
        pkg.contains("zepp", true) || pkg.contains("huami", true) || pkg.contains("amazfit", true) -> "Zepp"
        pkg.contains("myfitnesspal", true) -> "MyFitnessPal"
        pkg.contains("google", true) -> "Google Health"
        else -> "Health Connect"
    }

    /** Pulls everything and saves it; used by the app and the background worker. */
    suspend fun syncAndStore(ctx: Context): Boolean {
        val today = LocalDate.now()
        val st = Store.load(ctx) ?: return false
        val r = runCatching { sync(ctx, today, st.settings.startDate) }.getOrNull() ?: return false
        Store.saveHealth(ctx, Store.HealthCache(today, r.today, r.stepsByDay, System.currentTimeMillis()))
        if (r.weights.isNotEmpty()) {
            val fresh = Store.load(ctx) ?: st
            val byDate = fresh.weights.associateBy { it.date }.toMutableMap()
            r.weights.forEach { w -> if (byDate[w.date]?.source != "Logged") byDate[w.date] = w }
            Store.save(ctx, fresh.copy(weights = byDate.values.sortedBy { it.date }))
        }
        return true
    }
}
