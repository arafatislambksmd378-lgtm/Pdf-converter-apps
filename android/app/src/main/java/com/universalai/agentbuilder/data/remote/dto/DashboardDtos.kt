package com.universalai.agentbuilder.data.remote.dto

/** Mirrors GET /api/v1/dashboard/summary. All fields tolerant: backend may add fields without app updates. */
data class DashboardSummaryDto(
    val generatedAt: String? = null,
    val agents: CountsBlock? = null,
    val teams: CountsBlock? = null,
    val tasks: TasksBlock? = null,
    val approvals: CountsBlock? = null,
    val memory: CountsBlock? = null,
    val aiUsage: AiUsageBlock? = null,
    val activity: List<ActivityItemDto>? = null,
)

data class CountsBlock(
    val total: Int? = null,
    val pending: Int? = null,
    val items: Int? = null,
    val note: String? = null,
)

data class TasksBlock(
    val running: Int? = null,
    val queued: Int? = null,
    val note: String? = null,
)

data class AiUsageBlock(
    val monthlyLimitCents: Int? = null,
    val dailyLimitCents: Int? = null,
    val warningThresholdPct: Int? = null,
    val monthToDateCents: Int? = null,
    val todayCents: Int? = null,
    val remainingCents: Int? = null,
    val utilizationPct: Int? = null,
    val mode: String? = null,
    val monthToDateRequests: Int? = null,
    val providerConfigured: Boolean? = null,
    val note: String? = null,
)

data class ActivityItemDto(
    val id: String? = null,
    val createdAt: String? = null,
    val action: String? = null,
    val summary: String? = null,
)

data class SystemStatusDto(
    val status: String? = null,
    val environment: String? = null,
    val ai: AiAvailability? = null,
)

data class AiAvailability(
    val provider: String? = null,
    val configured: Boolean? = null,
    val availability: String? = null,
    val note: String? = null,
)
