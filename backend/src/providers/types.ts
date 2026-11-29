/**
 * Provider abstraction for AI model calls.
 *
 * Design rules (hard):
 *   1. The Android app NEVER talks to a provider directly. All AI traffic goes
 *      through the Worker, which authenticates the user and owns the keys.
 *   2. No silent fallback. If the configured provider or model is unavailable,
 *      the call fails with a typed error. Nothing here ever widens to another
 *      provider, a different model, or a paid tier on its own.
 *   3. Secrets never leave the Worker. Adapters receive the key at construction
 *      (from Worker env) and never log it.
 */

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
}

export interface GenerateRequest {
  /** System instructions from the agent configuration. */
  systemPrompt?: string;
  /** Prior turns. MUST already be bounded by the caller. */
  history?: ChatMessage[];
  userMessage: string;
  temperature?: number;
  maxOutputTokens?: number;
  /** When 'json', Gemini is asked for application/json output and the
   *  adapter validates that the response parses as JSON before returning. */
  responseFormat?: 'text' | 'json';
  /** Optional Gemini responseSchema when responseFormat is 'json'. */
  jsonSchema?: Record<string, unknown>;
  /** Explicit model override; defaults to the configured default model. */
  model?: string;
}

export interface GenerateResult {
  text: string;
  model: string;
  inputTokens: number;
  outputTokens: number;
  finishReason: string | null;
  durationMs: number;
}

export type Availability = 'available' | 'unavailable' | 'unknown';

export interface AvailabilityResult {
  availability: Availability;
  latencyMs: number;
  /** Short, non-secret diagnostic. Never contains the key. */
  detail: string | null;
}

export type ProviderErrorCode =
  | 'provider_not_configured'
  | 'provider_auth'
  | 'model_unavailable'
  | 'quota_exhausted'
  | 'rate_limited'
  | 'timeout'
  | 'bad_response'
  | 'network';

export class ProviderError extends Error {
  readonly code: ProviderErrorCode;
  readonly retryable: boolean;
  readonly providerStatus: number | null;

  constructor(
    code: ProviderErrorCode,
    message: string,
    options: { retryable?: boolean; providerStatus?: number | null } = {},
  ) {
    super(message);
    this.name = 'ProviderError';
    this.code = code;
    this.retryable = options.retryable ?? false;
    this.providerStatus = options.providerStatus ?? null;
  }
}

export interface ModelInfo {
  id: string;
  displayName: string;
  inputTokenLimit: number | null;
  outputTokenLimit: number | null;
  supportsGenerateContent: boolean;
}

/**
 * A provider adapter. Implementations MUST:
 *   - report availability via listModels/availabilityCheck (never assumed),
 *   - apply their own timeouts,
 *   - map HTTP failures to ProviderError codes,
 *   - never retry into a different model or provider.
 */
export interface AiProvider {
  readonly id: string;
  isConfigured(): boolean;
  listModels(): Promise<ModelInfo[]>;
  availabilityCheck(): Promise<AvailabilityResult>;
  generate(request: GenerateRequest): Promise<GenerateResult>;
}
