import { describe, expect, it } from 'vitest';
import type {
  DashboardSummary,
  SettingsResponse,
  AgentsListResponse,
  TemplatesResponse,
  RoadmapResponse,
  ActivityResponse,
} from '@universal-ai/core';
import { createOwnerSession, createTestContext, request } from './helpers';

async function getJson<T>(response: Response): Promise<T> {
  expect(response.status, await response.clone().text()).toBe(200);
  return (await response.json()) as T;
}

describe('dashboard summary', () => {
  it('reports honest empty states instead of invented figures', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const summary = await getJson<DashboardSummary>(
      await request(ctx, '/api/v1/dashboard/summary', { cookie: session.cookie }),
    );

    expect(summary.agents.total).toBe(0);
    expect(summary.teams.total).toBe(0);
    expect(summary.tasks).toMatchObject({ running: 0, queued: 0 });
    expect(summary.approvals.pending).toBe(0);
    expect(summary.memory.items).toBe(0);
    expect(summary.aiUsage.monthToDateCents).toBe(0);
    expect(summary.aiUsage.monthlyLimitCents).toBe(500);
    expect(summary.aiUsage.providerConfigured).toBe(false);
    expect(summary.roadmap.total).toBe(6);
    expect(summary.roadmap.complete).toBe(0);
    expect(summary.roadmap.currentPhase.title).toBe('Foundation');
    expect(summary.integrations.find((entry) => entry.id === 'gemini')?.status).toBe(
      'requires_configuration',
    );
  });

  it('includes the real authentication activity of this session', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const summary = await getJson<DashboardSummary>(
      await request(ctx, '/api/v1/dashboard/summary', { cookie: session.cookie }),
    );
    expect(summary.activity.some((entry) => entry.action === 'auth.setup')).toBe(true);
  });
});

describe('settings', () => {
  it('exposes the budget, policy counts and integration truth', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const settings = await getJson<SettingsResponse>(
      await request(ctx, '/api/v1/settings', { cookie: session.cookie }),
    );
    expect(settings.budget).toMatchObject({
      monthlyLimitCents: 500,
      dailyLimitCents: 50,
      monthToDateCents: 0,
      mode: 'normal',
    });
    expect(settings.permissions.level1).toBeGreaterThan(0);
    expect(settings.permissions.level2).toBeGreaterThan(0);
    expect(settings.permissions.level3).toBeGreaterThan(0);
    expect(settings.permissions.granted).toBe(0);
    expect(settings.security.setupComplete).toBe(true);
    expect(settings.security.passwordIterations).toBeGreaterThanOrEqual(100_000);
    expect(settings.ai.configured).toBe(false);
  });

  it('persists a lowered budget and audits the change', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const update = await request(ctx, '/api/v1/settings/budget', {
      method: 'PUT',
      cookie: session.cookie,
      csrf: session.csrf,
      body: { monthlyLimitCents: 250, dailyLimitCents: 25, warningThresholdPct: 70 },
    });
    expect(update.status).toBe(200);

    const settings = await getJson<SettingsResponse>(
      await request(ctx, '/api/v1/settings', { cookie: session.cookie }),
    );
    expect(settings.budget).toMatchObject({
      monthlyLimitCents: 250,
      dailyLimitCents: 25,
      warningThresholdPct: 70,
    });
    expect(settings.budget.remainingCents).toBe(250);

    const activity = await getJson<ActivityResponse>(
      await request(ctx, '/api/v1/activity', { cookie: session.cookie }),
    );
    const entry = activity.items.find((item) => item.action === 'settings.budget.update');
    expect(entry?.outcome).toBe('success');
    expect(entry?.metadata).toMatchObject({ monthlyLimitCents: 250 });
  });

  it('cannot raise the ceiling above the authorised $5', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    for (const monthlyLimitCents of [501, 100000, -1]) {
      const response = await request(ctx, '/api/v1/settings/budget', {
        method: 'PUT',
        cookie: session.cookie,
        csrf: session.csrf,
        body: { monthlyLimitCents, dailyLimitCents: 50, warningThresholdPct: 80 },
      });
      expect(response.status, String(monthlyLimitCents)).toBe(400);
    }
    const settings = await getJson<SettingsResponse>(
      await request(ctx, '/api/v1/settings', { cookie: session.cookie }),
    );
    expect(settings.budget.monthlyLimitCents).toBe(500);
  });

  it('allows enabling a level-2 permission but never a level-3 one', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);

    const level2 = await request(ctx, '/api/v1/settings/permissions/write_memory', {
      method: 'PUT',
      cookie: session.cookie,
      csrf: session.csrf,
      body: { enabled: true },
    });
    expect(level2.status).toBe(200);

    const level3 = await request(ctx, '/api/v1/settings/permissions/delete_workspace_data', {
      method: 'PUT',
      cookie: session.cookie,
      csrf: session.csrf,
      body: { enabled: true },
    });
    expect(level3.status).toBe(400);

    const readOnly = await request(ctx, '/api/v1/settings/permissions/read_memory', {
      method: 'PUT',
      cookie: session.cookie,
      csrf: session.csrf,
      body: { enabled: true },
    });
    expect(readOnly.status).toBe(400);

    const unknown = await request(ctx, '/api/v1/settings/permissions/launch_rocket', {
      method: 'PUT',
      cookie: session.cookie,
      csrf: session.csrf,
      body: { enabled: true },
    });
    expect(unknown.status).toBe(400);

    const settings = await getJson<SettingsResponse>(
      await request(ctx, '/api/v1/settings', { cookie: session.cookie }),
    );
    expect(settings.permissions.granted).toBe(1);
  });

  it('can revoke a previously granted permission', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const grant = () =>
      request(ctx, '/api/v1/settings/permissions/call_registered_tool', {
        method: 'PUT',
        cookie: session.cookie,
        csrf: session.csrf,
        body: { enabled: true },
      });
    const revoke = () =>
      request(ctx, '/api/v1/settings/permissions/call_registered_tool', {
        method: 'PUT',
        cookie: session.cookie,
        csrf: session.csrf,
        body: { enabled: false },
      });
    await grant();
    expect(
      (await getJson<SettingsResponse>(await request(ctx, '/api/v1/settings', { cookie: session.cookie })))
        .permissions.granted,
    ).toBe(1);
    await revoke();
    expect(
      (await getJson<SettingsResponse>(await request(ctx, '/api/v1/settings', { cookie: session.cookie })))
        .permissions.granted,
    ).toBe(0);
  });
});

describe('agents endpoints', () => {
  it('lists the caller’s own agents — honestly empty for a fresh account', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const body = await getJson<AgentsListResponse>(
      await request(ctx, '/api/v1/agents', { cookie: session.cookie }),
    );
    expect(body.items).toEqual([]);
    expect(body.total).toBe(0);
    expect(body.limit).toBe(50);
  });

  it('serves curated starter templates without fabricated stats', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const body = await getJson<TemplatesResponse>(
      await request(ctx, '/api/v1/agents/templates', { cookie: session.cookie }),
    );
    expect(body.templates.length).toBeGreaterThanOrEqual(6);
    const raw = JSON.stringify(body.templates);
    expect(raw).not.toContain('rating');
    expect(raw).not.toContain('installs');
    expect(body.templates.every((t) => t.suggestedModel === 'provider_default')).toBe(true);
  });
});

describe('roadmap endpoint', () => {
  it('reflects the real phase state', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const body = await getJson<RoadmapResponse>(
      await request(ctx, '/api/v1/roadmap', { cookie: session.cookie }),
    );
    expect(body.summary).toMatchObject({ total: 6, complete: 0, inProgress: 1, planned: 5 });
    const foundation = body.phases.find((phase) => phase.id === 'foundation');
    expect(foundation?.status).toBe('in_progress');
    expect(foundation?.completed.length).toBeGreaterThan(0);
    const agentBuilder = body.phases.find((phase) => phase.id === 'agent_builder');
    expect(agentBuilder?.completed).toEqual([]);
  });
});

describe('activity feed', () => {
  it('paginates and validates the limit', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const body = await getJson<ActivityResponse>(
      await request(ctx, '/api/v1/activity?limit=1', { cookie: session.cookie }),
    );
    expect(body.items).toHaveLength(1);
    expect(body.nextBefore).toBeTruthy();

    const invalid = await request(ctx, '/api/v1/activity?limit=9999', { cookie: session.cookie });
    expect(invalid.status).toBe(400);
  });
});
