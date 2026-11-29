/**
 * Cost primitives for AI usage metering.
 *
 * All money is represented as integer minor units ("cents") so no floating
 * point value ever reaches a stored financial figure. AI cost estimation is
 * deterministic: providers report token counts, code computes cost.
 */

export const MAX_CENTS = 10_000_000_00; // 10_000_000.00 — overflow guard
export const MAX_TOKENS = 1_000_000_000;

export function isValidCents(value: unknown): value is number {
  return (
    typeof value === 'number' &&
    Number.isInteger(value) &&
    Math.abs(value) <= MAX_CENTS
  );
}

export interface AiCostEstimateInput {
  inputTokens: number;
  outputTokens: number;
  /** Price per one million input tokens, in cents. Zero means free tier. */
  inputPricePerMillionCents: number;
  /** Price per one million output tokens, in cents. Zero means free tier. */
  outputPricePerMillionCents: number;
}

/** Convert provider token counts into a cost estimate at a known price. */
export function estimateAiCostCents(params: AiCostEstimateInput): number {
  const { inputTokens, outputTokens } = params;
  if (
    !Number.isFinite(inputTokens) ||
    !Number.isFinite(outputTokens) ||
    !Number.isFinite(params.inputPricePerMillionCents) ||
    !Number.isFinite(params.outputPricePerMillionCents) ||
    inputTokens < 0 ||
    outputTokens < 0 ||
    inputTokens > MAX_TOKENS ||
    outputTokens > MAX_TOKENS ||
    params.inputPricePerMillionCents < 0 ||
    params.outputPricePerMillionCents < 0
  ) {
    return 0;
  }
  const input = (inputTokens * params.inputPricePerMillionCents) / 1_000_000;
  const output = (outputTokens * params.outputPricePerMillionCents) / 1_000_000;
  return Math.round(input + output);
}
