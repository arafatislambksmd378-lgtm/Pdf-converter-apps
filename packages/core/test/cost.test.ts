import { describe, expect, it } from 'vitest';
import { estimateAiCostCents, isValidCents } from '../src/cost';

describe('isValidCents', () => {
  it('accepts non-negative and negative integers within bounds', () => {
    expect(isValidCents(0)).toBe(true);
    expect(isValidCents(-250)).toBe(true);
    expect(isValidCents(123)).toBe(true);
  });

  it('rejects floats, NaN, infinity and out-of-range values', () => {
    expect(isValidCents(1.5)).toBe(false);
    expect(isValidCents(NaN)).toBe(false);
    expect(isValidCents(Infinity)).toBe(false);
    expect(isValidCents(10_000_000_01)).toBe(false);
    expect(isValidCents('5')).toBe(false);
  });
});

describe('estimateAiCostCents', () => {
  it('computes a deterministic cost from token counts', () => {
    // 100k input @ $0.075/1M (7.5c) + 50k output @ $0.30/1M (30c)
    const cost = estimateAiCostCents({
      inputTokens: 100_000,
      outputTokens: 50_000,
      inputPricePerMillionCents: 7.5,
      outputPricePerMillionCents: 30,
    });
    // 7.5*0.1 + 30*0.05 = 0.75 + 1.5 = 2.25 -> rounds to 2
    expect(cost).toBe(2);
  });

  it('returns 0 for free-tier pricing (zero price)', () => {
    expect(
      estimateAiCostCents({
        inputTokens: 1_000_000,
        outputTokens: 1_000_000,
        inputPricePerMillionCents: 0,
        outputPricePerMillionCents: 0,
      }),
    ).toBe(0);
  });

  it('returns 0 for invalid input rather than throwing', () => {
    expect(estimateAiCostCents({ inputTokens: -1, outputTokens: 0, inputPricePerMillionCents: 1, outputPricePerMillionCents: 1 })).toBe(0);
    expect(estimateAiCostCents({ inputTokens: NaN, outputTokens: 0, inputPricePerMillionCents: 1, outputPricePerMillionCents: 1 })).toBe(0);
    expect(estimateAiCostCents({ inputTokens: 0, outputTokens: 0, inputPricePerMillionCents: -1, outputPricePerMillionCents: 1 })).toBe(0);
    expect(estimateAiCostCents({ inputTokens: 2e9, outputTokens: 0, inputPricePerMillionCents: 1, outputPricePerMillionCents: 1 })).toBe(0);
  });
});
