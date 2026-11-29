package com.universalai.agentbuilder.data.remote

import com.universalai.agentbuilder.data.remote.dto.DashboardSummaryDto
import com.universalai.agentbuilder.data.remote.dto.SystemStatusDto
import retrofit2.http.GET

interface ApiService {
    @GET("api/v1/health")
    suspend fun health(): Map<String, Any?>

    @GET("api/v1/system/status")
    suspend fun systemStatus(): SystemStatusDto

    @GET("api/v1/dashboard/summary")
    suspend fun dashboardSummary(): DashboardSummaryDto
}
