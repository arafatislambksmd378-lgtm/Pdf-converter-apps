/**
 * Google Gemini adapter.
 *
 * The key arrives from the Worker environment (`GEMINI_API_KEY`) and is sent as
 * the `x-goog-api-key` header — never in the URL, never in logs, never to the
 * Android client. Availability is established by calling the models endpoint;
 * we never assume a model exists because documentation says so.
 *
 * Failure behaviour is deliberately strict:
 *   - no fallback to any other provider or model,
 *   - no automatic switch to paid capacity,
 *   - quota exhaustion is surfaced as a typed, non-retryable-here error.
 *   - retry policy belongs to the task engine (Phase 3), not the adapter.
 */

import {
  ProviderError,
  type AiProvider,
  type AvailabilityResult,
  type GenerateRequest,
  type GenerateResult,
  type ModelInfo,
} from './types';

const API_BASE = 'https://generativelanguage.googleapis.com/v1beta';
const DEFAULT_TIMEOUT_MS = 20_000;
const AVAILABILITY_TIMEOUT_MS = 4_000;

export interface GeminiOptions {
  apiKey: string | undefined;
  /** Default model; may be undefined until a verified one is chosen. */
  defaultModel: string | undefined;
  fetchImpl?: typeof fetch;
}

export class GeminiProvider implements AiProvider {
  readonly id = 'gemini';
  private readonly apiKey: string | undefined;
  private readonly defaultModel: string | undefined;
  private readonly fetchImpl: typeof fetch;

  constructor(options: GeminiOptions) {
    this.apiKey = options.apiKey?.trim() || undefined;
    this.defaultModel = options.defaultModel?.trim() || undefined;
    this.fetchImpl = options.fetchImpl ?? fetch;
  }

  isConfigured(): boolean {
    return Boolean(this.apiKey);
  }

  defaultModelId(): string | null {
    return this.defaultModel ?? null;
  }

  private requireKey(): string {
    if (!this.apiKey) {
      throw new ProviderError(
        'provider_not_configured',
        'Gemini is not configured. Set the GEMINI_API_KEY secret on the Worker (wrangler secret put GEMINI_API_KEY). No AI request was made.',
      );
    }
    return this.apiKey;
  }

  private async call<T>(path: string, init: RequestInit, timeoutMs: number): Promise<T> {
    const key = this.requireKey();
    let response: Response;
    try {
      response = await this.fetchImpl(`${API_BASE}${path}`, {
        ...init,
        headers: {
          'content-type': 'application/json',
          'x-goog-api-key': key,
          ...(init.headers ?? {}),
        },
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (error) {
      if (error instanceof ProviderError) throw error;
      const name = error instanceof Error ? error.name : '';
      if (name === 'TimeoutError' || name === 'AbortError') {
        throw new ProviderError('timeout', 'Gemini did not respond in time. The request was not completed.', {
          retryable: true,
        });
      }
      throw new ProviderError('network', 'Could not reach the Gemini API. Check network and configuration.', {
        retryable: true,
      });
    }

    if (response.status === 429) {
      throw new ProviderError(
        'quota_exhausted',
        'Gemini rate limit or free quota reached. AI work is paused. The system will not switch to a paid provider automatically.',
        { retryable: true, providerStatus: 429 },
      );
    }
    if (response.status === 401 || response.status === 403) {
      throw new ProviderError(
        'provider_auth',
        'Gemini rejected the API key. Verify the GEMINI_API_KEY secret. No AI request was completed.',
        { providerStatus: response.status },
      );
    }
    if (response.status === 404) {
      throw new ProviderError(
        'model_unavailable',
        'The configured model was not found for this API key or API version. Choose a model from the availability check.',
        { providerStatus: 404 },
      );
    }
    if (!response.ok) {
      // Never echo the response body: provider error payloads can reflect prompt
      // content back. Status + code are all we surface.
      throw new ProviderError(
        response.status >= 500 ? 'network' : 'bad_response',
        `Gemini returned HTTP ${response.status}.`,
        { retryable: response.status >= 500, providerStatus: response.status },
      );
    }
    try {
      return (await response.json()) as T;
    } catch {
      throw new ProviderError('bad_response', 'Gemini returned a response that was not valid JSON.');
    }
  }

  async listModels(): Promise<ModelInfo[]> {
    const body = await this.call<{ models?: Array<Record<string, unknown>> }>(
      '/models?pageSize=100',
      { method: 'GET' },
      DEFAULT_TIMEOUT_MS,
    );
    const models = Array.isArray(body.models) ? body.models : [];
    return models
      .map((raw) => {
        const id = String(raw['name'] ?? '').replace(/^models\//, '');
        const methods = Array.isArray(raw['supportedGenerationMethods'])
          ? (raw['supportedGenerationMethods'] as unknown[]).map(String)
          : [];
        return {
          id,
          displayName: String(raw['displayName'] ?? id),
          inputTokenLimit: typeof raw['inputTokenLimit'] === 'number' ? raw['inputTokenLimit'] : null,
          outputTokenLimit: typeof raw['outputTokenLimit'] === 'number' ? raw['outputTokenLimit'] : null,
          supportsGenerateContent: methods.includes('generateContent'),
        };
      })
      .filter((model) => model.id.length > 0);
  }

  async availabilityCheck(): Promise<AvailabilityResult> {
    if (!this.isConfigured()) {
      return { availability: 'unknown', latencyMs: 0, detail: 'GEMINI_API_KEY is not set.' };
    }
    const started = Date.now();
    try {
      const models = await this.call<{ models?: unknown[] }>(
        '/models?pageSize=1',
        { method: 'GET' },
        AVAILABILITY_TIMEOUT_MS,
      );
      const count = Array.isArray(models.models) ? models.models.length : 0;
      return {
        availability: count > 0 ? 'available' : 'unavailable',
        latencyMs: Date.now() - started,
        detail: count > 0 ? null : 'The models endpoint returned no models for this key.',
      };
    } catch (error) {
      const detail =
        error instanceof ProviderError
          ? `${error.code}: ${error.message.slice(0, 160)}`
          : 'Unknown provider error.';
      return { availability: 'unavailable', latencyMs: Date.now() - started, detail };
    }
  }

  async generate(request: GenerateRequest): Promise<GenerateResult> {
    const started = Date.now();
    const model = request.model ?? this.defaultModel;
    if (!model) {
      throw new ProviderError(
        'model_unavailable',
        'No default model is configured. Set GEMINI_DEFAULT_MODEL to a model your API key can use.',
      );
    }

    const contents: Array<{ role: string; parts: Array<{ text: string }> }> = [
      ...(request.history ?? []).map((message) => ({
        role: message.role === 'assistant' ? 'model' : 'user',
        parts: [{ text: message.content }],
      })),
      { role: 'user', parts: [{ text: request.userMessage }] },
    ];

    const generationConfig: Record<string, unknown> = {
      temperature: request.temperature ?? 0.7,
      maxOutputTokens: request.maxOutputTokens ?? 1024,
    };
    if (request.responseFormat === 'json') {
      generationConfig['responseMimeType'] = 'application/json';
      if (request.jsonSchema) generationConfig['responseSchema'] = request.jsonSchema;
    }

    const body = {
      ...(request.systemPrompt
        ? { systemInstruction: { parts: [{ text: request.systemPrompt }] } }
        : {}),
      contents,
      generationConfig,
    };

    const raw = await this.call<{
      candidates?: Array<{
        content?: { parts?: Array<{ text?: string }> };
        finishReason?: string;
      }>;
      usageMetadata?: { promptTokenCount?: number; candidatesTokenCount?: number };
      promptFeedback?: { blockReason?: string };
    }>(`/models/${encodeURIComponent(model)}:generateContent`, {
      method: 'POST',
      body: JSON.stringify(body),
    }, DEFAULT_TIMEOUT_MS);

    const feedbackBlock = raw.promptFeedback?.blockReason;
    if (feedbackBlock) {
      throw new ProviderError('bad_response', `Gemini blocked the prompt (${feedbackBlock}). No output was produced.`);
    }
    const candidate = raw.candidates?.[0];
    const text = (candidate?.content?.parts ?? [])
      .map((part) => part.text ?? '')
      .join('')
      .trim();
    if (!candidate || text.length === 0) {
      throw new ProviderError('bad_response', 'Gemini returned no usable text.');
    }
    if (request.responseFormat === 'json') {
      try {
        JSON.parse(text);
      } catch {
        throw new ProviderError('bad_response', 'Gemini did not return valid JSON as requested.');
      }
    }

    return {
      text,
      model,
      inputTokens: Number(raw.usageMetadata?.promptTokenCount ?? 0),
      outputTokens: Number(raw.usageMetadata?.candidatesTokenCount ?? 0),
      finishReason: candidate.finishReason ?? null,
      durationMs: Date.now() - started,
    };
  }
}
