import { ROADMAP, type DashboardSummary } from '@universal-ai/core';
import { queryOne, type Db } from '../db/client';
import { listAudit } from '../db/audit';
import type { Env } from '../env';
import { budgetSnapshot } from './budget.service';
import { buildIntegrations } from './integrations.service';

async function countRows(db: Db, sql: string, params: unknown[] = []): Promise<number> {
  const row = await queryOne<{ count: number }>(db, sql, params);
  return Number(row?.count ?? 0);
}

/**
 * Everything on the dashboard is derived from real rows. Where a data source
 * does not exist yet the value is an honest zero or null — never an estimate.
 */
export async function collectDashboard(params: {
  db: Db;
  env: Env;
  now: Date;
}): Promise<DashboardSummary> {
  const { db, env, now } = params;
  const [snapshot, activity] = await Promise.all([
    budgetSnapshot(db, now),
    listAudit(db, { limit: 8 }),
  ]);

  const [agents, teams, tasksRunning, tasksQueued, approvalsPending, memoryItems] =
    await Promise.all([
      countRows(db, `SELECT COUNT(*) AS count FROM agents WHERE status != 'archived'`),
      countRows(db, `SELECT COUNT(*) AS count FROM teams WHERE status != 'archived'`),
      countRows(db, `SELECT COUNT(*) AS count FROM tasks WHERE status = 'running'`),
      countRows(db, `SELECT COUNT(*) AS count FROM tasks WHERE status = 'queued'`),
      countRows(db, `SELECT COUNT(*) AS count FROM approvals WHERE status = 'pending'`),
      countRows(db, `SELECT COUNT(*) AS count FROM memories`),
    ]);

  const providerConfigured = Boolean(env.GEMINI_API_KEY?.trim());
  const currentPhase = ROADMAP.find((phase) => phase.status !== 'complete') ?? ROADMAP[ROADMAP.length - 1]!;

  return {
    generatedAt: now.toISOString(),
    agents: {
      total: agents,
      note: agents === 0 ? 'No custom agents yet. Create your first from the Android app (Phase 2).' : 'Agents are stored in D1 and scoped to your account.',
    },
    teams: {
      total: teams,
      note: teams === 0 ? 'No agent teams yet. Teams arrive with orchestration in Phase 3.' : 'Teams group agents with roles for orchestration.',
    },
    tasks: {
      running: tasksRunning,
      queued: tasksQueued,
      note: 'Task execution runs as resumable bounded jobs (Phase 3). No task runs yet.',
    },
    approvals: {
      pending: approvalsPending,
      note: approvalsPending === 0 ? 'Nothing awaits your approval. The approval centre goes live with agent execution in Phase 2+.' : 'Approvals are created by agents at runtime.',
    },
    memory: {
      items: memoryItems,
      note: memoryItems === 0 ? 'No memories stored yet. Memory writes arrive with agent chat in Phase 2.' : 'Scoped user/agent/team/project memory in D1.',
    },
    aiUsage: {
      ...snapshot.view,
      monthToDateRequests: snapshot.monthRequestCount,
      providerConfigured,
      note: providerConfigured
        ? 'Gemini is configured. Usage reads real sums from usage_logs.'
        : 'GEMINI_API_KEY is not set, so no AI requests are made and spend is genuinely $0.00.',
    },
    activity,
    roadmap: {
      complete: ROADMAP.filter((phase) => phase.status === 'complete').length,
      total: ROADMAP.length,
      currentPhase: { title: currentPhase.title, status: currentPhase.status },
    },
    integrations: buildIntegrations(env),
  };
}
