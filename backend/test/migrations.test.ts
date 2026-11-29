import { describe, expect, it } from 'vitest';
import { createTestContext, countRows } from './helpers';

const EXPECTED_TABLES = [
  // identity & platform
  'users',
  'user_settings',
  'sessions',
  'system_settings',
  'budget_limits',
  'usage_logs',
  'audit_logs',
  'rate_limit_buckets',
  'notifications',
  'schema_migrations',
  // agents & teams
  'agents',
  'agent_versions',
  'teams',
  'team_members',
  'projects',
  // conversations
  'conversations',
  'messages',
  // tasks
  'tasks',
  'task_steps',
  'task_events',
  // memory
  'memories',
  'memory_links',
  // workflows
  'workflows',
  'workflow_runs',
  'workflow_steps',
  // approvals & providers & tools & files
  'approvals',
  'model_providers',
  'model_configs',
  'tool_registry',
  'integrations',
  'files',
  'knowledge_sources',
];

describe('migration 0001_initial', () => {
  it('creates every foundation table', () => {
    const { db } = createTestContext();
    const tables = db.db
      .prepare("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")
      .all()
      .map((row: { name: string }) => row.name);
    for (const table of EXPECTED_TABLES) expect(tables).toContain(table);
  });

  it('seeds the $5 monthly and $0.50 daily AI ceilings', () => {
    const { db } = createTestContext();
    const rows = db.db
      .prepare("SELECT period, category, limit_usd_cents, hard_stop FROM budget_limits ORDER BY period")
      .all() as Array<{ period: string; category: string; limit_usd_cents: number; hard_stop: number }>;
    expect(rows).toHaveLength(2);
    const monthly = rows.find((row) => row.period === 'monthly');
    const daily = rows.find((row) => row.period === 'daily');
    expect(monthly).toMatchObject({ category: 'ai', limit_usd_cents: 500, hard_stop: 1 });
    expect(daily).toMatchObject({ limit_usd_cents: 50 });
  });

  it('records the applied migration version', () => {
    const { db } = createTestContext();
    const row = db.db
      .prepare('SELECT version FROM schema_migrations')
      .get() as { version: string };
    expect(row.version).toBe('0001_initial');
  });

  it('enforces unique email addresses case-insensitively', () => {
    const { db } = createTestContext();
    const insert = db.db.prepare(
      `INSERT INTO users (id, email, role, password_hash, password_salt, password_iterations, password_algo, created_at, updated_at)
       VALUES (?, ?, 'owner', 'h', 's', 100000, 'PBKDF2-SHA256', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`,
    );
    insert.run('usr_1', 'Owner@Example.com');
    expect(() => insert.run('usr_2', 'owner@example.COM')).toThrow();
  });

  it('rejects invalid enum values at the database layer', () => {
    const { db } = createTestContext();
    expect(() =>
      db.db
        .prepare(
          `INSERT INTO audit_logs (id, created_at, actor_type, action, outcome)
           VALUES ('a1', '2026-01-01T00:00:00Z', 'intruder', 'x', 'success')`,
        )
        .run(),
    ).toThrow();
    expect(() =>
      db.db
        .prepare(
          `INSERT INTO budget_limits (id, scope_id, period, category, limit_usd_cents, created_at, updated_at)
           VALUES ('b1', 'global', 'weekly', 'ai', 100, 'now', 'now')`,
        )
        .run(),
    ).toThrow();
  });

  it('cascades session deletion when a user is removed', () => {
    const { db } = createTestContext();
    db.db
      .prepare(
        `INSERT INTO users (id, email, role, password_hash, password_salt, password_iterations, password_algo, created_at, updated_at)
         VALUES ('usr_1', 'a@example.com', 'owner', 'h', 's', 100000, 'PBKDF2-SHA256', 'now', 'now')`,
      )
      .run();
    db.db
      .prepare(
        `INSERT INTO sessions (id, user_id, token_hash, csrf_token, created_at, last_seen_at, expires_at)
         VALUES ('ses_1', 'usr_1', 'hash', 'csrf', 'now', 'now', 'later')`,
      )
      .run();
    expect(countRows(db, 'sessions')).toBe(1);
    db.db.prepare("DELETE FROM users WHERE id = 'usr_1'").run();
    expect(countRows(db, 'sessions')).toBe(0);
  });

  it('refuses negative AI usage costs', () => {
    const { db } = createTestContext();
    expect(() =>
      db.db
        .prepare(
          `INSERT INTO usage_logs (id, provider, cost_usd_cents, created_at)
           VALUES ('u1', 'gemini', -5, 'now')`,
        )
        .run(),
    ).toThrow();
  });

  it('enforces tasks.idempotency_key uniqueness', () => {
    const { db } = createTestContext();
    const insert = db.db.prepare(
      `INSERT INTO users (id, email, role, password_hash, password_salt, password_iterations, password_algo, created_at, updated_at)
       VALUES ('usr_1', 'idem@example.com', 'owner', 'h', 's', 100000, 'PBKDF2-SHA256', 'now', 'now')`,
    );
    insert.run();
    const task = db.db.prepare(
      `INSERT INTO tasks (id, user_id, title, status, idempotency_key, created_at, updated_at)
       VALUES (?, 'usr_1', 't', 'queued', 'key-1', 'now', 'now')`,
    );
    task.run('task_1');
    expect(() => task.run('task_2')).toThrow();
  });

  it('rejects invalid task status at the database layer', () => {
    const { db } = createTestContext();
    db.db
      .prepare(
        `INSERT INTO users (id, email, role, password_hash, password_salt, password_iterations, password_algo, created_at, updated_at)
         VALUES ('usr_2', 'state@example.com', 'owner', 'h', 's', 100000, 'PBKDF2-SHA256', 'now', 'now')`,
      )
      .run();
    expect(() =>
      db.db
        .prepare(
          `INSERT INTO tasks (id, user_id, title, status, created_at, updated_at)
           VALUES ('task_x', 'usr_2', 't', 'flying', 'now', 'now')`,
        )
        .run(),
    ).toThrow();
  });

  it('enforces unique (agent_id, version_number) in agent_versions', () => {
    const { db } = createTestContext();
    db.db
      .prepare(
        `INSERT INTO users (id, email, role, password_hash, password_salt, password_iterations, password_algo, created_at, updated_at)
         VALUES ('usr_3', 'ver@example.com', 'owner', 'h', 's', 100000, 'PBKDF2-SHA256', 'now', 'now')`,
      )
      .run();
    db.db
      .prepare(
        `INSERT INTO agents (id, user_id, name, created_at, updated_at) VALUES ('agt_1', 'usr_3', 'A', 'now', 'now')`,
      )
      .run();
    const snap = JSON.stringify({ name: 'A' });
    const v = db.db.prepare(
      `INSERT INTO agent_versions (id, agent_id, user_id, version_number, configuration_snapshot, created_at)
       VALUES (?, 'agt_1', 'usr_3', 1, ?, 'now')`,
    );
    v.run('ver_1', snap);
    expect(() => v.run('ver_2', snap)).toThrow();
  });

  it('keeps memory_links free of self-references', () => {
    const { db } = createTestContext();
    db.db
      .prepare(
        `INSERT INTO users (id, email, role, password_hash, password_salt, password_iterations, password_algo, created_at, updated_at)
         VALUES ('usr_4', 'mem@example.com', 'owner', 'h', 's', 100000, 'PBKDF2-SHA256', 'now', 'now')`,
      )
      .run();
    db.db
      .prepare(
        `INSERT INTO memories (id, user_id, content, created_at, updated_at) VALUES ('mem_1', 'usr_4', 'x', 'now', 'now')`,
      )
      .run();
    expect(() =>
      db.db
        .prepare(
          `INSERT INTO memory_links (id, memory_id, linked_memory_id, created_at) VALUES ('l1', 'mem_1', 'mem_1', 'now')`,
        )
        .run(),
    ).toThrow();
  });
});
