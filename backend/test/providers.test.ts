import { describe, expect, it } from 'vitest';
import { createTestContext } from './helpers';
import { GeminiProvider } from '../src/providers/gemini';
import { ProviderError } from '../src/providers/types';
import { assertWithinBudget, recordUsage } from '../src/providers';
import type { Db } from '../src/db/client';

const KEY = 'test-gemini-key-not-real';

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json' },
  });
}

function fakeFetch(impl: (url: string, init: RequestInit) => Promise<Response>): typeof fetch {
  return ((url: unknown, init?: unknown) => impl(String(url), (init ?? {}) as RequestInit)) as unknown as typeof fetch;
}

describe('GeminiProvider', () => {
  it('is not configured without an API key', async () => {
    const provider = new GeminiProvider({ apiKey: undefined, defaultModel: 'gemini-test' });
    expect(provider.isConfigured()).toBe(false);
    await expect(provider.generate({ userMessage: 'hi' })).rejects.toMatchObject({
      code: 'provider_not_configured',
    });
    const probe = await provider.availabilityCheck();
    expect(probe.availability).toBe('unknown');
  });

  it('sends the key as a header, never in the URL, and parses a successful response', async () => {
    const calls: Array<{ url: string; init: RequestInit }> = [];
    const provider = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-test',
      fetchImpl: fakeFetch(async (url, init) => {
        calls.push({ url, init });
        return jsonResponse(200, {
          candidates: [{ content: { parts: [{ text: 'Hello from Gemini' }] }, finishReason: 'STOP' }],
          usageMetadata: { promptTokenCount: 12, candidatesTokenCount: 7 },
        });
      }),
    });
    const result = await provider.generate({ userMessage: 'Say hello', systemPrompt: 'Be terse.' });
    expect(result.text).toBe('Hello from Gemini');
    expect(result.inputTokens).toBe(12);
    expect(result.outputTokens).toBe(7);
    expect(result.model).toBe('gemini-test');
    expect(calls).toHaveLength(1);
    expect(calls[0]!.url).not.toContain(KEY);
    expect((calls[0]!.init.headers as Record<string, string>)['x-goog-api-key']).toBe(KEY);
    // system instruction + bounded history are sent, nothing else
    const body = JSON.parse(String(calls[0]!.init.body));
    expect(body.systemInstruction.parts[0].text).toBe('Be terse.');
    expect(body.contents).toEqual([{ role: 'user', parts: [{ text: 'Say hello' }] }]);
  });

  it('maps 429 to quota_exhausted and NEVER retries into another model or provider', async () => {
    let callCount = 0;
    const provider = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-test',
      fetchImpl: fakeFetch(async () => {
        callCount += 1;
        return jsonResponse(429, { error: { message: 'quota' } });
      }),
    });
    const error = await provider.generate({ userMessage: 'hi' }).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ProviderError);
    expect((error as ProviderError).code).toBe('quota_exhausted');
    expect(callCount).toBe(1); // no retry, no fallback, no paid tier
  });

  it('maps 403 to provider_auth and 404 to model_unavailable', async () => {
    const authProvider = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-test',
      fetchImpl: fakeFetch(async () => jsonResponse(403, {})),
    });
    await expect(authProvider.generate({ userMessage: 'x' })).rejects.toMatchObject({ code: 'provider_auth' });

    const missingModel = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-does-not-exist',
      fetchImpl: fakeFetch(async () => jsonResponse(404, {})),
    });
    await expect(missingModel.generate({ userMessage: 'x' })).rejects.toMatchObject({ code: 'model_unavailable' });
  });

  it('rejects a non-JSON response when JSON was requested (no silent pass-through)', async () => {
    const provider = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-test',
      fetchImpl: fakeFetch(async () =>
        jsonResponse(200, {
          candidates: [{ content: { parts: [{ text: 'sure, here you go: {broken' }] }, finishReason: 'STOP' }],
        }),
      ),
    });
    await expect(provider.generate({ userMessage: 'x', responseFormat: 'json' })).rejects.toMatchObject({
      code: 'bad_response',
    });
  });

  it('reports availability based on the real models endpoint', async () => {
    const okProvider = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-test',
      fetchImpl: fakeFetch(async () => jsonResponse(200, { models: [{ name: 'models/gemini-test' }] })),
    });
    expect((await okProvider.availabilityCheck()).availability).toBe('available');

    const downProvider = new GeminiProvider({
      apiKey: KEY,
      defaultModel: 'gemini-test',
      fetchImpl: fakeFetch(async () => jsonResponse(500, {})),
    });
    expect((await downProvider.availabilityCheck()).availability).toBe('unavailable');
  });
});

describe('budget guard for AI calls', () => {
  it('allows a call inside the free/zero-usage budget', async () => {
    const ctx = createTestContext();
    const db = ctx.db as unknown as Db;
    const decision = await assertWithinBudget({ db, requestedCents: 0 });
    expect(decision.allowed).toBe(true);
    expect(decision.mode).toBe('normal');
  });

  it('hard-stops when the monthly ceiling is exhausted — regardless of provider', async () => {
    const ctx = createTestContext();
    ctx.db.db
      .prepare(
        `INSERT INTO usage_logs (id, provider, model, request_count, cost_usd_cents, created_at)
         VALUES ('u_test_1', 'gemini', 'gemini-test', 1, 500, strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))`,
      )
      .run();
    const db = ctx.db as unknown as Db;
    const decision = await assertWithinBudget({ db, requestedCents: 1 });
    expect(decision.allowed).toBe(false);
    expect(decision.mode).toBe('hard_stop');
    expect(decision.reasons.join(' ')).not.toContain('paid');
  });

  it('hard-stops when the provider reports free quota exhaustion', async () => {
    const ctx = createTestContext();
    const db = ctx.db as unknown as Db;
    const decision = await assertWithinBudget({ db, requestedCents: 0, freeRequestsRemaining: 0 });
    expect(decision.allowed).toBe(false);
    expect(decision.code).toBe('free_quota_exhausted');
  });
});

describe('recordUsage', () => {
  it('writes a real usage_logs row with deterministic cost from env price hints', async () => {
    const ctx = createTestContext({
      GEMINI_INPUT_PRICE_PER_M_CENTS: '7',
      GEMINI_OUTPUT_PRICE_PER_M_CENTS: '30',
    });
    const db = ctx.db as unknown as Db;
    await recordUsage(db, ctx.env, {
      userId: null,
      provider: 'gemini',
      model: 'gemini-test',
      inputTokens: 100_000,
      outputTokens: 50_000,
    });
    const row = ctx.db.db
      .prepare("SELECT provider, model, input_tokens, output_tokens, cost_usd_cents FROM usage_logs")
      .get() as { provider: string; model: string; input_tokens: number; output_tokens: number; cost_usd_cents: number };
    expect(row.provider).toBe('gemini');
    expect(row.input_tokens).toBe(100_000);
    // 100k * 7c/1M + 50k * 30c/1M = 0.7 + 1.5 = 2.2 -> 2
    expect(row.cost_usd_cents).toBe(2);
  });

  it('records $0.00 honestly for free-tier pricing', async () => {
    const ctx = createTestContext();
    const db = ctx.db as unknown as Db;
    await recordUsage(db, ctx.env, {
      userId: null,
      provider: 'gemini',
      model: 'gemini-test',
      inputTokens: 1_000_000,
      outputTokens: 1_000_000,
    });
    const row = ctx.db.db
      .prepare('SELECT cost_usd_cents FROM usage_logs')
      .get() as { cost_usd_cents: number };
    expect(row.cost_usd_cents).toBe(0);
  });
});
