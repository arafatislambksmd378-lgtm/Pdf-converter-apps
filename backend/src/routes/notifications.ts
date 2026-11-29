import { Hono } from 'hono';
import type { NotificationsResponse, NotificationView } from '@universal-ai/core';
import type { AppBindings } from '../env';
import { requireAuth } from '../middleware/auth';
import { queryAll } from '../db/client';

interface NotificationRow {
  id: string;
  severity: 'info' | 'warning' | 'critical';
  title: string;
  body: string | null;
  source: string;
  read_at: string | null;
  created_at: string;
}

/** Owner-visible notifications (own + global). Honest empty state until events exist. */
export const notificationsRoutes = new Hono<AppBindings>();

notificationsRoutes.get('/', requireAuth, async (c) => {
  const auth = c.get('auth');
  const rows = await queryAll<NotificationRow>(
    c.env.DB,
    `SELECT id, severity, title, body, source, read_at, created_at
     FROM notifications
     WHERE user_id = ? OR user_id IS NULL
     ORDER BY created_at DESC
     LIMIT 50`,
    [auth?.user.id ?? ''],
  );
  const items: NotificationView[] = rows.map((row) => ({
    id: row.id,
    severity: row.severity,
    title: row.title,
    body: row.body,
    source: row.source,
    createdAt: row.created_at,
    read: row.read_at !== null,
  }));
  const body: NotificationsResponse = { items };
  return c.json(body);
});
