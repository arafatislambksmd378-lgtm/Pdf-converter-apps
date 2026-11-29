/**
 * DTOs shared by the Worker API and the Android client.
 * Keeping them in one place means a backend change breaks the typecheck of the
 * client instead of silently producing an empty screen.
 */

import type { BudgetMode } from './budget';
import type { PhaseRecord, PhaseStatus } from './roadmap';
import type { PersonalityPreset } from './templates';
import type { PermissionCategory, RiskLevel } from './types';

export interface ApiErrorBody {
  error: {
    code: string;
    message: string;
    details?: unknown;
    requestId?: string;
  };
}

export interface HealthResponse {
  status: 'ok' | 'degraded';
  version: string;
  environment: string;
  time: string;
  checks: {
    database: { ok: boolean; latencyMs: number; migrationsApplied: number; error?: string };
  };
  /** Feature flags reflect what this build actually implements. */
  features: {
    ai: boolean;
    knowledge: boolean;
    workflows: boolean;
    teams: boolean;
  };
}

/** GET /api/v1/system/status — public, no secrets, no user data. */
export interface SystemStatusResponse {
  status: 'ok' | 'degraded';
  version: string;
  environment: string;
  time: string;
  features: HealthResponse['features'];
  ai: {
    provider: 'gemini';
    configured: boolean;
    defaultModel: string | null;
    /** null when no availability check has been performed or the key is missing. */
    availability: 'available' | 'unavailable' | 'unknown';
  };
}

/** GET /api/v1/system/config — non-secret client configuration. */
export interface SystemConfigResponse {
  appName: string;
  version: string;
  environment: string;
  auth: {
    /** Bearer tokens are accepted for non-browser clients (Android). */
    bearerSupported: boolean;
    sessionTtlHours: number;
  };
  ai: {
    provider: 'gemini';
    configured: boolean;
    defaultModel: string | null;
    personalities: readonly PersonalityPreset[];
  };
}

export interface PublicUser {
  id: string;
  email: string;
  name: string | null;
  role: 'owner' | 'operator' | 'viewer';
}

export interface SessionView {
  csrfToken: string;
  expiresAt: string;
  /**
   * The raw session token, returned exactly once per login for non-browser
   * clients (Android stores it in encrypted storage). Never logged, never
   * placed in URLs, never required for cookie-authenticated browser calls.
   */
  token?: string;
}

export interface MeResponse {
  user: PublicUser;
  session: SessionView;
  environment: string;
  setupComplete: boolean;
}

export interface AuthSessionResponse extends MeResponse {}

export interface ActivityEntryView {
  id: string;
  createdAt: string;
  actorType: 'owner' | 'system' | 'agent';
  actorId: string | null;
  action: string;
  targetType: string | null;
  targetId: string | null;
  outcome: 'success' | 'failure' | 'denied';
  metadata: Record<string, unknown> | null;
  requestId: string | null;
}

export interface ActivityResponse {
  items: ActivityEntryView[];
  nextBefore: string | null;
}

export interface NotificationView {
  id: string;
  severity: 'info' | 'warning' | 'critical';
  title: string;
  body: string | null;
  source: string;
  createdAt: string;
  read: boolean;
}

export interface NotificationsResponse {
  items: NotificationView[];
}

export interface IntegrationStatus {
  id: string;
  name: string;
  status: 'connected' | 'not_connected' | 'not_implemented' | 'requires_configuration';
  detail: string;
}

export interface BudgetView {
  monthlyLimitCents: number;
  dailyLimitCents: number;
  warningThresholdPct: number;
  monthToDateCents: number;
  todayCents: number;
  remainingCents: number;
  utilizationPct: number;
  mode: BudgetMode;
}

export interface DashboardSummary {
  generatedAt: string;
  agents: { total: number | null; note: string };
  teams: { total: number | null; note: string };
  tasks: { running: number | null; queued: number | null; note: string };
  approvals: { pending: number | null; note: string };
  memory: { items: number | null; note: string };
  aiUsage: BudgetView & { monthToDateRequests: number; providerConfigured: boolean; note: string };
  activity: ActivityEntryView[];
  roadmap: {
    complete: number;
    total: number;
    currentPhase: { title: string; status: PhaseStatus };
  };
  integrations: IntegrationStatus[];
}

export interface SettingsResponse {
  environment: string;
  appName: string;
  user: PublicUser & { createdAt: string | null };
  budget: BudgetView;
  ai: { provider: 'gemini'; configured: boolean; defaultModel: string | null; note: string };
  integrations: IntegrationStatus[];
  security: {
    passwordIterations: number;
    sessionTtlHours: number;
    cookieSecure: boolean;
    setupComplete: boolean;
  };
  permissions: {
    level1: number;
    level2: number;
    level3: number;
    granted: number;
    grants: Record<string, boolean>;
  };
}

export interface ActionView {
  id: string;
  label: string;
  category: PermissionCategory;
  risk: RiskLevel;
  requiresApproval: boolean;
}

export interface AgentSummaryView {
  id: string;
  name: string;
  description: string;
  avatarHue: number;
  personality: string;
  modelProvider: string;
  modelId: string | null;
  status: 'active' | 'archived' | 'draft';
  createdAt: string;
  updatedAt: string;
}

export interface AgentsListResponse {
  items: AgentSummaryView[];
  total: number;
  limit: number;
  offset: number;
}

export interface TemplateView {
  id: string;
  name: string;
  description: string;
  mission: string;
  suggestedPersonality: PersonalityPreset;
  suggestedModel: 'provider_default';
}

export interface TemplatesResponse {
  templates: TemplateView[];
  note: string;
}

export interface RoadmapResponse {
  phases: PhaseRecord[];
  summary: {
    total: number;
    complete: number;
    inProgress: number;
    planned: number;
    blocked: number;
  };
}

export interface BudgetUpdateResponse {
  budget: BudgetView;
  message: string;
}
