/**
 * Permission engine.
 *
 * Three tiers:
 *   Level 1 — read / draft actions an agent may request freely.
 *   Level 2 — write actions the owner must explicitly switch on.
 *   Level 3 — always requires a fresh owner approval record, even if the agent
 *             is configured to run autonomously.
 *
 * This module is the single server-side gate. The UI may *display* what an
 * action will do; it can never grant execution rights on its own.
 */

import type { PermissionCategory, RiskLevel } from './types';

interface ActionDefinition {
  label: string;
  category: PermissionCategory;
  risk: RiskLevel;
  involvesSpending: boolean;
  description: string;
}

export const ACTIONS = {
  // ---------------------------------------------------------------- Level 1
  read_memory: {
    label: 'Read memory',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Read the requesting user’s own memory records.',
  },
  read_knowledge: {
    label: 'Read knowledge base',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Read documents in the requesting user’s knowledge base.',
  },
  read_files: {
    label: 'Read files',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Read file metadata and extracted text owned by the requester.',
  },
  generate_content: {
    label: 'Generate content',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Draft text, code or structured output into the conversation.',
  },
  analyze_data: {
    label: 'Analyze data',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Analyse datasets provided in the conversation or workspace.',
  },
  generate_report: {
    label: 'Generate a report',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Produce an internal report. Reports are advisory, never published.',
  },
  web_research: {
    label: 'Research public sources',
    category: 1,
    risk: 'low',
    involvesSpending: false,
    description: 'Consult publicly accessible sources where connected. No paywall bypass.',
  },

  // ---------------------------------------------------------------- Level 2
  write_memory: {
    label: 'Write memory',
    category: 2,
    risk: 'low',
    involvesSpending: false,
    description: 'Store new memory records for the requesting user.',
  },
  create_document: {
    label: 'Create a workspace document',
    category: 2,
    risk: 'low',
    involvesSpending: false,
    description: 'Create a draft document inside the collaborative workspace.',
  },
  call_registered_tool: {
    label: 'Call a configured tool',
    category: 2,
    risk: 'medium',
    involvesSpending: false,
    description: 'Invoke a tool that is configured, authorised and enabled in the registry.',
  },
  run_workflow_step: {
    label: 'Run a workflow step',
    category: 2,
    risk: 'medium',
    involvesSpending: false,
    description: 'Advance an approved workflow by one bounded step.',
  },
  schedule_task: {
    label: 'Schedule a task',
    category: 2,
    risk: 'medium',
    involvesSpending: false,
    description: 'Create a scheduled task for the requesting user.',
  },
  export_data: {
    label: 'Export data',
    category: 2,
    risk: 'medium',
    involvesSpending: false,
    description: 'Package workspace data for export by the owner.',
  },
  send_notification: {
    label: 'Send an in-app notification',
    category: 2,
    risk: 'low',
    involvesSpending: false,
    description: 'Notify the owner inside the app. Never an external channel.',
  },

  // ---------------------------------------------------------------- Level 3
  send_external_message: {
    label: 'Send an external message',
    category: 3,
    risk: 'high',
    involvesSpending: false,
    description: 'Deliver an outbound message to an external address or channel.',
  },
  publish_artifact: {
    label: 'Publish an artifact',
    category: 3,
    risk: 'high',
    involvesSpending: false,
    description: 'Publish a document, site or release outside the private workspace.',
  },
  delete_workspace_data: {
    label: 'Delete workspace data',
    category: 3,
    risk: 'critical',
    involvesSpending: false,
    description: 'Irreversibly delete user-owned records.',
  },
  share_outside_workspace: {
    label: 'Share outside the workspace',
    category: 3,
    risk: 'high',
    involvesSpending: false,
    description: 'Grant a person or system outside the workspace access to data.',
  },
  spend_paid_api: {
    label: 'Spend paid API budget',
    category: 3,
    risk: 'critical',
    involvesSpending: true,
    description: 'Any call that would consume paid provider capacity or quota.',
  },
  grant_agent_capability: {
    label: 'Change another agent’s permissions',
    category: 3,
    risk: 'critical',
    involvesSpending: false,
    description: 'Modify the tool or action grants of a different agent.',
  },
} as const satisfies Record<string, ActionDefinition>;

export type ActionId = keyof typeof ACTIONS;

export interface ActionPolicy extends ActionDefinition {
  id: ActionId;
  requiresApproval: boolean;
}

export function isActionId(value: string): value is ActionId {
  return Object.prototype.hasOwnProperty.call(ACTIONS, value);
}

export function getActionPolicy(actionId: ActionId): ActionPolicy {
  const definition = ACTIONS[actionId];
  return { ...definition, id: actionId, requiresApproval: definition.category === 3 };
}

export function listActionPolicies(): ActionPolicy[] {
  return (Object.keys(ACTIONS) as ActionId[]).map(getActionPolicy);
}

export function listGrantableActions(): ActionPolicy[] {
  return listActionPolicies().filter((policy) => policy.category === 2);
}

/** Category-2 opt-ins configured by the owner. Missing/false means "not granted". */
export type PermissionGrants = Partial<Record<ActionId, boolean>>;

export function defaultGrants(): PermissionGrants {
  // Nothing is granted by default: autonomy is opt-in per action.
  return {};
}

export interface ApprovalRecord {
  id: string;
  actionId: string;
  status: 'pending' | 'approved' | 'rejected' | 'expired';
  /** ISO timestamp; an approval past this instant is worthless. */
  expiresAt: string;
}

export interface PermissionRequest {
  actionId: string;
  /** Opaque agent id (from the agents table) or 'owner' for the owner identity. */
  agentId: string;
  grants?: PermissionGrants;
  approval?: ApprovalRecord | null;
  now: string;
}

export type PermissionDecision = 'allow' | 'deny' | 'require_approval';

export interface PermissionResult {
  decision: PermissionDecision;
  actionId: string;
  agentId: string;
  category: PermissionCategory | null;
  risk: RiskLevel | null;
  requiresApproval: boolean;
  involvesSpending: boolean;
  reasons: string[];
  /** Machine-readable reason code for auditing and tests. */
  code:
    | 'allowed_read'
    | 'allowed_granted'
    | 'allowed_approved'
    | 'unknown_action'
    | 'grant_missing'
    | 'spend_requires_approval'
    | 'approval_required'
    | 'approval_invalid'
    | 'approval_expired';
}

function deny(
  request: PermissionRequest,
  code: PermissionResult['code'],
  reasons: string[],
): PermissionResult {
  return {
    decision: 'deny',
    actionId: request.actionId,
    agentId: request.agentId,
    category: null,
    risk: null,
    requiresApproval: false,
    involvesSpending: false,
    code,
    reasons,
  };
}

export function evaluatePermission(request: PermissionRequest): PermissionResult {
  if (!isActionId(request.actionId)) {
    return deny(request, 'unknown_action', ['Unknown action. Denied by default.']);
  }
  const policy = getActionPolicy(request.actionId);
  const base = {
    actionId: policy.id,
    agentId: request.agentId,
    category: policy.category,
    risk: policy.risk,
    requiresApproval: policy.requiresApproval,
    involvesSpending: policy.involvesSpending,
  };

  if (policy.category === 1) {
    return {
      ...base,
      decision: 'allow',
      code: 'allowed_read',
      reasons: ['Read-level action.'],
    };
  }

  if (policy.category === 2) {
    const granted = request.grants?.[policy.id] === true;
    if (!granted) {
      return {
        ...base,
        decision: 'deny',
        code: 'grant_missing',
        reasons: [`${policy.label} is not enabled by the owner.`],
      };
    }
    return {
      ...base,
      decision: 'allow',
      code: 'allowed_granted',
      reasons: [`${policy.label} is enabled by the owner.`],
    };
  }

  // Level 3: always requires a fresh, unexpired owner approval — including
  // spending actions. Nothing here is pre-authorisable.
  return evaluateApproval(policy, request);
}

function evaluateApproval(
  policy: ActionPolicy,
  request: PermissionRequest,
): PermissionResult {
  const base = {
    actionId: policy.id,
    agentId: request.agentId,
    category: policy.category as PermissionCategory,
    risk: policy.risk,
    requiresApproval: true,
    involvesSpending: policy.involvesSpending,
  };
  const approval = request.approval;

  if (!approval) {
    return {
      ...base,
      decision: 'require_approval',
      code: 'approval_required',
      reasons: ['This action always requires a fresh owner approval.'],
    };
  }
  if (approval.status === 'rejected' || approval.status === 'expired') {
    return {
      ...base,
      decision: 'deny',
      code: approval.status === 'rejected' ? 'approval_invalid' : 'approval_expired',
      reasons: [`Approval is ${approval.status}; the action cannot run.`],
    };
  }
  if (approval.status === 'pending') {
    return {
      ...base,
      decision: 'require_approval',
      code: 'approval_required',
      reasons: ['Approval request is still pending.'],
    };
  }
  if (approval.actionId !== policy.id) {
    return {
      ...base,
      decision: 'deny',
      code: 'approval_invalid',
      reasons: ['Approval was granted for a different action.'],
    };
  }
  const expiresAt = Date.parse(approval.expiresAt);
  const now = Date.parse(request.now);
  if (!Number.isFinite(expiresAt) || !Number.isFinite(now) || expiresAt <= now) {
    return {
      ...base,
      decision: 'deny',
      code: 'approval_expired',
      reasons: ['Approval has expired. A new approval is required.'],
    };
  }
  return {
    ...base,
    requiresApproval: false,
    decision: 'allow',
    code: 'allowed_approved',
    reasons: [`Approved by owner (approval ${approval.id}) until ${approval.expiresAt}.`],
  };
}
