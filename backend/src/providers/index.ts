/** Provider factory + the budget guard for AI spend (free-first, hard stop). */

import { estimateAiCostCents, evaluateBudget, type BudgetDecision } from '@universal-ai/core';
import type { Db } from '../db/client';
import type { Env } from '../env';
import { getBudgetConfig, periodBoundaries, sumUsage } from '../db/settings';
import { newId } from '../lib/crypto';
import { execute } from '../db/client';
import { GeminiProvider } from './gemini';
import type { AiProvider } from './types';

export * from './types';
export { GeminiProvider };

/** Returns null when no provider is configured. Callers must treat null as
 *  "AI is unavailable", never as "call some other provider". */
export function getProvider(env: Env): AiProvider | null {
  const provider = new GeminiProvider({
    apiKey: env.GEMINI_API_KEY,
    defaultModel: env.GEMINI_DEFAULT_MODEL,
  });
  return provider.isConfigured() ? provider : null;
}

export interface BudgetGuardInput {
  db: Db;
  freeRequestsRemaining?: number | null;
  /** Cost estimate of the call about to run, in cents. */
  requestedCents?: number;
  now?: Date;
}

/**
 * Evaluate the owner-configured budget against month/day spend so far.
 * If the decision is not `allowed`, the AI call must NOT happen — there is no
 * paid fallback and no override path.
 */
export async function assertWithinBudget(input: BudgetGuardInput): Promise<BudgetDecision> {
  const now = input.now ?? new Date();
  const [config, bounds] = [await getBudgetConfig(input.db), periodBoundaries(now)];
  const [monthly, daily] = await Promise.all([
    sumUsage(input.db, { fromIso: bounds.monthStartIso, toIso: bounds.nextMonthStartIso }),
    sumUsage(input.db, { fromIso: bounds.dayStartIso, toIso: bounds.nextDayStartIso }),
  ]);
  return evaluateBudget({
    policy: config,
    monthlySpentCents: monthly.costCents,
    dailySpentCents: daily.costCents,
    requestedCents: input.requestedCents ?? 0,
    freeRequestsRemaining: input.freeRequestsRemaining ?? null,
  });
}

/** Non-secret pricing hints in integer cents per 1M tokens. Defaults are 0 (free tier). */
export function aiPriceHints(env: Env): { inputPricePerMillionCents: number; outputPricePerMillionCents: number } {
  const input = Number(env.GEMINI_INPUT_PRICE_PER_M_CENTS ?? '0');
  const output = Number(env.GEMINI_OUTPUT_PRICE_PER_M_CENTS ?? '0');
  return {
    inputPricePerMillionCents: Number.isFinite(input) && input >= 0 ? Math.round(input) : 0,
    outputPricePerMillionCents: Number.isFinite(output) && output >= 0 ? Math.round(output) : 0,
  };
}

export interface RecordUsageInput {
  userId: string | null;
  agentId?: string | null;
  teamId?: string | null;
  taskId?: string | null;
  provider: string;
  model: string;
  inputTokens: number;
  outputTokens: number;
}

/** Write a real usage_logs row. Called only after a real provider response. */
export async function recordUsage(db: Db, env: Env, input: RecordUsageInput): Promise<void> {
  const prices = aiPriceHints(env);
  const cost = estimateAiCostCents({
    inputTokens: input.inputTokens,
    outputTokens: input.outputTokens,
    ...prices,
  });
  await execute(
    db,
    `INSERT INTO usage_logs (id, user_id, agent_id, team_id, provider, model, task_id, request_count, input_tokens, output_tokens, cost_usd_cents, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?)`,
    [
      newId('use'),
      input.userId,
      input.agentId ?? null,
      input.teamId ?? null,
      input.provider,
      input.model,
      input.taskId ?? null,
      input.inputTokens,
      input.outputTokens,
      cost,
      new Date().toISOString(),
    ],
  );
}
