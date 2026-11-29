package com.universalai.agentbuilder.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Database
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Memory Management — reference screen; backing store arrives in Phase 2 with agent chat. */
@Composable
fun MemoryManagementScreen(onBack: () -> Unit, modifier: Modifier = Modifier) = FoundationScreen(
    title = "Memory",
    icon = Icons.Rounded.Memory,
    headline = "Agent memory",
    body = "Durable, user-scoped memories with source attribution and per-entry delete will be backed by the memories table and written by agents in Phase 2. Until then this screen is scaffolding.",
    onBack = onBack,
    modifier = modifier,
)

/** Knowledge Base — R2-backed documents; retrieval arrives with RAG in Phase 4. */
@Composable
fun KnowledgeBaseScreen(onBack: () -> Unit, modifier: Modifier = Modifier) = FoundationScreen(
    title = "Knowledge Base",
    icon = Icons.Rounded.MenuBook,
    headline = "Knowledge base",
    body = "Documents are stored in R2 with owner-scoped metadata in D1. Ingestion, chunking and retrieval arrive in Phase 4; this screen locks the upload and empty-state patterns.",
    onBack = onBack,
    modifier = modifier,
)

/** Tools & Integrations — tool registry foundation; calls are permission-gated. */
@Composable
fun ToolsIntegrationsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) = FoundationScreen(
    title = "Tools & Integrations",
    icon = Icons.Rounded.Bolt,
    headline = "Tool registry",
    body = "Every tool call is permission-checked server-side (Level 2 standard, Level 3 always needs fresh approval). No tools ship enabled in Phase 1; the registry and audit trail land in Phases 2–4.",
    onBack = onBack,
    modifier = modifier,
)

/** Code Workspace — review/diff surface foundation; arrives with the code agent in Phase 4. */
@Composable
fun CodeWorkspaceScreen(onBack: () -> Unit, modifier: Modifier = Modifier) = FoundationScreen(
    title = "Code Workspace",
    icon = Icons.Rounded.Code,
    headline = "Code workspace",
    body = "Side-by-side diffs, review comments and approved apply-patches are delivered with the coding agent workflow in Phase 4. The editor surface and review controls are locked here.",
    onBack = onBack,
    modifier = modifier,
)
