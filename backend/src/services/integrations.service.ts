import type { IntegrationStatus } from '@universal-ai/core';
import type { Env } from '../env';

/**
 * The single source of truth for external dependency status.
 * Nothing here is inferred from user input — each entry states exactly what is
 * and is not wired up, so the UI can never imply a working integration.
 */
export function buildIntegrations(env: Pick<Env, 'ENVIRONMENT' | 'GEMINI_API_KEY'>): IntegrationStatus[] {
  const onCloudflare = (env.ENVIRONMENT ?? 'production') !== 'development';
  const geminiConfigured = Boolean(env.GEMINI_API_KEY?.trim());
  return [
    {
      id: 'gemini',
      name: 'Google Gemini',
      status: geminiConfigured ? 'connected' : 'requires_configuration',
      detail: geminiConfigured
        ? 'GEMINI_API_KEY is set on the Worker. Availability is verified by the /system/status probe.'
        : 'Set GEMINI_API_KEY with `wrangler secret put GEMINI_API_KEY` (free tier) and verify with /api/v1/system/status. No AI calls are made until then.',
    },
    {
      id: 'cloudflare',
      name: 'Cloudflare (Workers, D1, R2)',
      status: onCloudflare ? 'connected' : 'requires_configuration',
      detail: onCloudflare
        ? 'This API is running on Cloudflare Workers with a D1 database binding. R2 binding arrives with file handling in Phase 4.'
        : 'Running on the local Node dev adapter with SQLite. Production uses the Workers + D1 binding.',
    },
    {
      id: 'github',
      name: 'GitHub Actions (CI/CD)',
      status: 'requires_configuration',
      detail:
        'The CI workflow builds and tests this repository. Auto-deploy to Cloudflare needs CLOUDFLARE_API_TOKEN and CLOUDFLARE_ACCOUNT_ID repository secrets and is never enabled implicitly.',
    },
    {
      id: 'firebase',
      name: 'Firebase Authentication',
      status: 'not_implemented',
      detail:
        'Phase 2 decision point. Android ships with bearer-session auth; Firebase sign-in activates only if its free tier fits and you provide a project.',
    },
    {
      id: 'telegram',
      name: 'Telegram',
      status: 'not_implemented',
      detail: 'Planned as an integration provider (Phase 5). Requires a bot token from BotFather when you choose to enable it.',
    },
    {
      id: 'google_drive',
      name: 'Google Drive',
      status: 'not_implemented',
      detail: 'Planned as an integration provider (Phase 5). Requires OAuth consent and scopes you approve.',
    },
  ];
}
