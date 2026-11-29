/**
 * Build roadmap — an honest, machine-readable record of what exists.
 *
 * The apps render this instead of decorative "coming soon" cards, and the
 * production-readiness report is generated from the same source of truth.
 */

export type PhaseStatus = 'complete' | 'in_progress' | 'planned' | 'blocked';

export interface PhaseRecord {
  number: number;
  id: string;
  title: string;
  status: PhaseStatus;
  summary: string;
  completed: string[];
  outstanding: string[];
  blocker?: string;
}

export const ROADMAP: readonly PhaseRecord[] = [
  {
    number: 1,
    id: 'foundation',
    title: 'Foundation',
    status: 'in_progress',
    summary:
      'Monorepo, Worker API, D1 schema, session authentication, permission engine, budget guard, Android app shell with the full reference UI.',
    completed: [
      'TypeScript workspace (core + backend) with strict typechecking',
      'Hono API on Cloudflare Workers with typed bindings',
      'D1 migration 0001_initial (full Phase 1 schema: users…audit_logs)',
      'Password auth with server-side sessions, CSRF tokens and bearer-token support',
      'Deterministic permission and budget engines with unit tests',
      'Gemini provider abstraction with no paid fallback (mocked tests; key required live)',
      'Native Android app scaffold: design system, 4-tab navigation, 21 screen foundations',
      'Health endpoint with database check',
    ],
    outstanding: [
      'Cloudflare account credentials + D1 database id for deployment (owner action)',
      'CI verification of the Android APK build on GitHub Actions',
    ],
  },
  {
    number: 2,
    id: 'agent_builder',
    title: 'Authentication & Agent Builder',
    status: 'planned',
    summary:
      'Firebase Authentication (if its free tier fits), user profile, custom agents with versioning, real Gemini chat, offline Room cache.',
    completed: [],
    outstanding: ['Firebase project or alternative auth decision', 'Agents CRUD API', 'Gemini chat wiring', 'Conversation persistence'],
  },
  {
    number: 3,
    id: 'teams_orchestration',
    title: 'Teams & Orchestration',
    status: 'planned',
    summary:
      'Agent teams, roles, orchestrator, task planner, sequential and parallel execution, group conversations, durable task state machine.',
    completed: [],
    outstanding: ['Task engine with checkpoints', 'Group chat', 'Team roles', 'Bounded retries + backoff'],
  },
  {
    number: 4,
    id: 'memory_knowledge',
    title: 'Memory & Knowledge',
    status: 'planned',
    summary:
      'Memory engine with scoped links, knowledge base over R2 files, retrieval-augmented answers, per-agent memory toggles.',
    completed: [],
    outstanding: ['R2 bucket', 'Embedding/retrieval strategy', 'Memory UI wiring'],
  },
  {
    number: 5,
    id: 'workflows_automation',
    title: 'Workflows & Automation',
    status: 'planned',
    summary:
      'Workflow builder, scheduler, resumable jobs (Queues/cron + D1 checkpoints), approvals end-to-end, tool registry execution sandbox.',
    completed: [],
    outstanding: ['Queues decision (free plan has no Queues)', 'Approvals centre wiring', 'Tool sandbox'],
  },
  {
    number: 6,
    id: 'collaboration_production',
    title: 'Collaboration & Production',
    status: 'planned',
    summary:
      'Agent sharing, collaborative studio, integrations, export/import, usage dashboard, hardening, backup/restore drills.',
    completed: [],
    outstanding: ['Sharing model', 'Integrations', 'Full security review'],
  },
];

export function roadmapSummary(): {
  total: number;
  complete: number;
  inProgress: number;
  planned: number;
  blocked: number;
} {
  return ROADMAP.reduce(
    (acc, phase) => {
      acc.total += 1;
      if (phase.status === 'complete') acc.complete += 1;
      if (phase.status === 'in_progress') acc.inProgress += 1;
      if (phase.status === 'planned') acc.planned += 1;
      if (phase.status === 'blocked') acc.blocked += 1;
      return acc;
    },
    { total: 0, complete: 0, inProgress: 0, planned: 0, blocked: 0 },
  );
}
