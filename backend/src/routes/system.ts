import { Hono } from 'hono';
import { PERSONALITY_PRESETS, type SystemConfigResponse, type SystemStatusResponse } from '@universal-ai/core';
import type { AppBindings } from '../env';
import { APP_VERSION } from '../version';
import { enforceIpRateLimit } from '../middleware/rate-limit';
import { getProvider } from '../providers';

/**
 * Public, secret-free status and configuration endpoints.
 *
 * /system/status exposes liveness + AI availability (probed live with a short
 * timeout, rate-limited). /system/config exposes static client configuration.
 * Neither ever reveals keys, tokens or user data.
 */
export const systemRoutes = new Hono<AppBindings>();

systemRoutes.get('/status', async (c) => {
  const provider = getProvider(c.env);
  const configured = provider !== null;
  const defaultModel = c.env.GEMINI_DEFAULT_MODEL?.trim() || null;

  let availability: SystemStatusResponse['ai']['availability'] = 'unknown';
  if (provider) {
    await enforceIpRateLimit(c, 'system_status_probe', 30, 60);
    const probe = await provider.availabilityCheck();
    availability = probe.availability;
  }

  const body: SystemStatusResponse = {
    status: 'ok',
    version: APP_VERSION,
    environment: c.env.ENVIRONMENT ?? 'unknown',
    time: new Date().toISOString(),
    features: { ai: configured, knowledge: false, workflows: false, teams: false },
    ai: { provider: 'gemini', configured, defaultModel, availability },
  };
  return c.json(body);
});

systemRoutes.get('/config', (c) => {
  const configured = Boolean(c.env.GEMINI_API_KEY?.trim());
  const body: SystemConfigResponse = {
    appName: c.env.APP_NAME ?? 'Universal AI',
    version: APP_VERSION,
    environment: c.env.ENVIRONMENT ?? 'unknown',
    auth: { bearerSupported: true, sessionTtlHours: 12 },
    ai: {
      provider: 'gemini',
      configured,
      defaultModel: c.env.GEMINI_DEFAULT_MODEL?.trim() || null,
      personalities: PERSONALITY_PRESETS,
    },
  };
  return c.json(body);
});
