import { afterEach, describe, expect, it, vi } from 'vitest';
import type { SystemConfigResponse, SystemStatusResponse } from '@universal-ai/core';
import { createOwnerSession, createTestContext, request } from './helpers';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('GET /api/v1/system/status', () => {
  it('is public and reports AI as unconfigured when no key exists', async () => {
    const ctx = createTestContext();
    const response = await request(ctx, '/api/v1/system/status');
    expect(response.status).toBe(200);
    const body = (await response.json()) as SystemStatusResponse;
    expect(body.ai).toMatchObject({ provider: 'gemini', configured: false, availability: 'unknown' });
    expect(body.features).toEqual({ ai: false, knowledge: false, workflows: false, teams: false });
    expect(JSON.stringify(body)).not.toContain('SETUP_TOKEN');
  });

  it('probes the real models endpoint when a key IS configured', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ models: [{ name: 'models/gemini-x' }] }), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      })),
    );
    const ctx = createTestContext({ GEMINI_API_KEY: 'test-key', GEMINI_DEFAULT_MODEL: 'gemini-x' });
    const response = await request(ctx, '/api/v1/system/status', { ip: '198.51.100.9' });
    const body = (await response.json()) as SystemStatusResponse;
    expect(body.ai.configured).toBe(true);
    expect(body.ai.availability).toBe('available');
    expect(body.features.ai).toBe(true);
  });
});

describe('GET /api/v1/system/config', () => {
  it('returns non-secret client configuration', async () => {
    const ctx = createTestContext();
    const response = await request(ctx, '/api/v1/system/config');
    expect(response.status).toBe(200);
    const body = (await response.json()) as SystemConfigResponse;
    expect(body.auth.bearerSupported).toBe(true);
    expect(body.ai.personalities).toContain('analytical');
    expect(body.ai.configured).toBe(false);
    const raw = JSON.stringify(body);
    expect(raw).not.toContain('key');
    expect(raw).not.toContain('secret');
  });
});

describe('bearer-token (Android) authentication', () => {
  it('login returns a bearer token that authenticates without a cookie', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    expect(session.token).toMatch(/^[A-Za-z0-9._~+/=-]{16,}$/);

    const response = await request(ctx, '/api/v1/auth/me', { bearer: session.token });
    expect(response.status).toBe(200);
  });

  it('skips CSRF for bearer requests but still enforces it for cookies', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);

    // Bearer: no CSRF header needed (non-ambient authority).
    const viaBearer = await request(ctx, '/api/v1/settings/budget', {
      method: 'PUT',
      bearer: session.token,
      body: { monthlyLimitCents: 400, dailyLimitCents: 40, warningThresholdPct: 80 },
    });
    expect(viaBearer.status).toBe(200);

    // Cookie: CSRF still required.
    const viaCookie = await request(ctx, '/api/v1/settings/budget', {
      method: 'PUT',
      cookie: session.cookie,
      body: { monthlyLimitCents: 300, dailyLimitCents: 30, warningThresholdPct: 80 },
    });
    expect(viaCookie.status).toBe(403);
  });

  it('rejects a forged bearer token', async () => {
    const ctx = createTestContext();
    const response = await request(ctx, '/api/v1/auth/me', { bearer: 'forged-bearer-token-123456' });
    expect(response.status).toBe(401);
  });

  it('logout revokes a bearer token', async () => {
    const ctx = createTestContext();
    const session = await createOwnerSession(ctx);
    const logout = await request(ctx, '/api/v1/auth/logout', { method: 'POST', bearer: session.token });
    expect(logout.status).toBe(200);
    const after = await request(ctx, '/api/v1/auth/me', { bearer: session.token });
    expect(after.status).toBe(401);
  });
});

describe('GET /api/v1/notifications', () => {
  it('requires auth and returns an honest empty list', async () => {
    const ctx = createTestContext();
    expect((await request(ctx, '/api/v1/notifications')).status).toBe(401);
    const session = await createOwnerSession(ctx);
    const response = await request(ctx, '/api/v1/notifications', { cookie: session.cookie });
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ items: [] });
  });
});
