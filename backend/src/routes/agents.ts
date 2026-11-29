import { Hono } from 'hono';
import type { AgentsListResponse, TemplatesResponse } from '@universal-ai/core';
import type { AppBindings } from '../env';
import { requireAuth } from '../middleware/auth';
import { queryOne, queryAll } from '../db/client';
import { AGENT_TEMPLATES } from '@universal-ai/core';
import { parseQuery } from '../lib/validation';
import { z } from 'zod';

/**
 * Agent endpoints.
 *
 * GET /            — the caller's own agents (user-scoped). Real rows, no demo data.
 * GET /templates   — curated starter templates (static, reviewed scaffolds).
 *
 * Agent creation/configuration arrives in Phase 2 together with Gemini chat.
 */
export const agentsRoutes = new Hono<AppBindings>();

const listQuerySchema = z.object({
  limit: z.coerce.number().int().min(1).max(100).default(50),
  offset: z.coerce.number().int().min(0).default(0),
});

interface AgentRow {
  id: string;
  name: string;
  description: string;
  avatar_hue: number;
  personality: string;
  model_provider: string;
  model_id: string | null;
  status: string;
  created_at: string;
  updated_at: string;
}

agentsRoutes.get('/', requireAuth, async (c) => {
  const auth = c.get('auth');
  if (!auth) throw new Error('requireAuth did not set context');
  const query = parseQuery(c, listQuerySchema);
  const userId = auth.user.id;

  const totalRow = await queryOne<{ count: number }>(
    c.env.DB,
    `SELECT COUNT(*) AS count FROM agents WHERE user_id = ? AND status != 'archived'`,
    [userId],
  );
  const rows = await queryAll<AgentRow>(
    c.env.DB,
    `SELECT id, name, description, avatar_hue, personality, model_provider, model_id, status, created_at, updated_at
     FROM agents
     WHERE user_id = ? AND status != 'archived'
     ORDER BY created_at DESC
     LIMIT ? OFFSET ?`,
    [userId, query.limit, query.offset],
  );

  const body: AgentsListResponse = {
    items: rows.map((row) => ({
      id: row.id,
      name: row.name,
      description: row.description,
      avatarHue: row.avatar_hue,
      personality: row.personality,
      modelProvider: row.model_provider,
      modelId: row.model_id,
      status: row.status as AgentsListResponse['items'][number]['status'],
      createdAt: row.created_at,
      updatedAt: row.updated_at,
    })),
    total: Number(totalRow?.count ?? 0),
    limit: query.limit,
    offset: query.offset,
  };
  return c.json(body);
});

agentsRoutes.get('/templates', requireAuth, (c) => {
  const body: TemplatesResponse = {
    templates: AGENT_TEMPLATES.map((template) => ({
      id: template.id,
      name: template.name,
      description: template.description,
      mission: template.mission,
      suggestedPersonality: template.suggestedPersonality,
      suggestedModel: template.suggestedModel,
    })),
    note: 'Starter templates are building blocks reviewed for safety. They carry no ratings and no fabricated usage statistics. Creating an agent from one arrives in Phase 2.',
  };
  return c.json(body);
});
