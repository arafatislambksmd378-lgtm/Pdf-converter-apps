package com.universalai.agentbuilder.data.repository

import com.google.gson.Gson
import com.universalai.agentbuilder.data.local.CacheDao
import com.universalai.agentbuilder.data.local.CachedResponse
import com.universalai.agentbuilder.data.remote.ApiService
import com.universalai.agentbuilder.data.remote.dto.DashboardSummaryDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow

/** Outcome wrapper: live data, cached data with staleness marker, or a hard error. */
sealed interface DashboardResult {
    data class Live(val summary: DashboardSummaryDto) : DashboardResult
    data class Cached(val summary: DashboardSummaryDto, val fetchedAtEpochMs: Long) : DashboardResult
    data class Failure(val message: String) : DashboardResult
}

/**
 * Offline-friendly repository: emits cached content immediately (if any), then the network
 * result, then caches it. Never fabricates data — failures surface as Failure.
 */
class DashboardRepository(
    private val api: ApiService,
    private val cacheDao: CacheDao,
    private val gson: Gson,
) {
    fun summary(): Flow<DashboardResult> = flow {
        cacheDao.get(CACHE_KEY)?.let { entry ->
            runCatching { gson.fromJson(entry.json, DashboardSummaryDto::class.java) }
                .onSuccess { emit(DashboardResult.Cached(it, entry.fetchedAtEpochMs)) }
        }
        try {
            val fresh = api.dashboardSummary()
            cacheDao.put(CachedResponse(CACHE_KEY, gson.toJson(fresh), System.currentTimeMillis()))
            emit(DashboardResult.Live(fresh))
        } catch (t: Throwable) {
            // If we already emitted cached data, the UI stays usable; surface the failure too.
            emit(DashboardResult.Failure(t.message ?: "Could not reach the Universal AI API."))
        }
    }.catch { emit(DashboardResult.Failure(it.message ?: "Unexpected error")) }

    suspend fun cachedOnly(): DashboardResult {
        val entry = cacheDao.get(CACHE_KEY) ?: return DashboardResult.Failure("No cached data yet.")
        return runCatching { gson.fromJson(entry.json, DashboardSummaryDto::class.java) }
            .map { DashboardResult.Cached(it, entry.fetchedAtEpochMs) as DashboardResult }
            .getOrElse { DashboardResult.Failure("Cached data unreadable.") }
    }

    private companion object {
        const val CACHE_KEY = "dashboard_summary_v1"
    }
}
