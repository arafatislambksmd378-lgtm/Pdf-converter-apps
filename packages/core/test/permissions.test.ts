import { describe, expect, it } from 'vitest';
import {
  ACTIONS,
  defaultGrants,
  evaluatePermission,
  getActionPolicy,
  isActionId,
  listActionPolicies,
  listGrantableActions,
  type ApprovalRecord,
} from '../src/permissions';

const NOW = '2026-01-10T12:00:00.000Z';
const FUTURE = '2026-01-10T13:00:00.000Z';
const PAST = '2026-01-10T11:00:00.000Z';

const approved = (actionId: string, expiresAt = FUTURE): ApprovalRecord => ({
  id: 'appr_1',
  actionId,
  status: 'approved',
  expiresAt,
});

describe('action registry', () => {
  it('covers the documented workspace actions', () => {
    for (const id of [
      'read_memory',
      'read_knowledge',
      'generate_content',
      'web_research',
      'write_memory',
      'call_registered_tool',
      'schedule_task',
      'send_external_message',
      'publish_artifact',
      'delete_workspace_data',
      'share_outside_workspace',
      'spend_paid_api',
      'grant_agent_capability',
    ]) {
      expect(isActionId(id), `${id} should exist`).toBe(true);
    }
  });

  it('marks every level-3 action as approval-required', () => {
    for (const policy of listActionPolicies()) {
      if (policy.category === 3) expect(policy.requiresApproval).toBe(true);
      else expect(policy.requiresApproval).toBe(false);
    }
  });

  it('only exposes category-2 actions as grantable', () => {
    const grantable = listGrantableActions();
    expect(grantable.length).toBeGreaterThan(0);
    expect(grantable.every((policy) => policy.category === 2)).toBe(true);
  });

  it('is immutable from the outside', () => {
    const policy = getActionPolicy('read_memory');
    (policy as { label: string }).label = 'tampered';
    expect(getActionPolicy('read_memory').label).not.toBe('tampered');
    expect(ACTIONS.read_memory.category).toBe(1);
  });

  it('rejects prototype-property action ids', () => {
    expect(isActionId('constructor')).toBe(false);
    expect(isActionId('hasOwnProperty')).toBe(false);
    expect(isActionId('toString')).toBe(false);
  });

  it('grants nothing by default', () => {
    expect(defaultGrants()).toEqual({});
  });
});

describe('evaluatePermission', () => {
  it('allows level-1 read actions without any grant', () => {
    const result = evaluatePermission({ actionId: 'read_memory', agentId: 'agent_1', now: NOW });
    expect(result.decision).toBe('allow');
    expect(result.code).toBe('allowed_read');
  });

  it('denies level-2 actions without an owner grant', () => {
    const result = evaluatePermission({ actionId: 'write_memory', agentId: 'agent_1', now: NOW });
    expect(result.decision).toBe('deny');
    expect(result.code).toBe('grant_missing');
  });

  it('allows level-2 actions with an owner grant', () => {
    const result = evaluatePermission({
      actionId: 'write_memory',
      agentId: 'agent_1',
      grants: { write_memory: true },
      now: NOW,
    });
    expect(result.decision).toBe('allow');
    expect(result.code).toBe('allowed_granted');
  });

  it('a hostile grant cannot authorise a level-3 action', () => {
    const result = evaluatePermission({
      actionId: 'spend_paid_api',
      agentId: 'agent_1',
      grants: { spend_paid_api: true },
      now: NOW,
    });
    expect(result.decision).toBe('require_approval');
  });

  it('level-3 requires an approval record even with grants', () => {
    const result = evaluatePermission({ actionId: 'delete_workspace_data', agentId: 'agent_1', now: NOW });
    expect(result.decision).toBe('require_approval');
    expect(result.code).toBe('approval_required');
  });

  it('allows a level-3 action with a fresh, matching approval', () => {
    const result = evaluatePermission({
      actionId: 'delete_workspace_data',
      agentId: 'agent_1',
      approval: approved('delete_workspace_data'),
      now: NOW,
    });
    expect(result.decision).toBe('allow');
    expect(result.code).toBe('allowed_approved');
  });

  it('denies a rejected approval', () => {
    const result = evaluatePermission({
      actionId: 'delete_workspace_data',
      agentId: 'agent_1',
      approval: { id: 'a', actionId: 'delete_workspace_data', status: 'rejected', expiresAt: FUTURE },
      now: NOW,
    });
    expect(result.decision).toBe('deny');
    expect(result.code).toBe('approval_invalid');
  });

  it('denies an expired approval', () => {
    const result = evaluatePermission({
      actionId: 'publish_artifact',
      agentId: 'agent_1',
      approval: approved('publish_artifact', PAST),
      now: NOW,
    });
    expect(result.decision).toBe('deny');
    expect(result.code).toBe('approval_expired');
  });

  it('denies an approval granted for a different action', () => {
    const result = evaluatePermission({
      actionId: 'publish_artifact',
      agentId: 'agent_1',
      approval: approved('delete_workspace_data'),
      now: NOW,
    });
    expect(result.decision).toBe('deny');
    expect(result.code).toBe('approval_invalid');
  });

  it('denies an approval with a malformed expiry timestamp', () => {
    const result = evaluatePermission({
      actionId: 'publish_artifact',
      agentId: 'agent_1',
      approval: { id: 'a', actionId: 'publish_artifact', status: 'approved', expiresAt: 'not-a-date' },
      now: NOW,
    });
    expect(result.decision).toBe('deny');
    expect(result.code).toBe('approval_expired');
  });

  it('returns require_approval while an approval is pending', () => {
    const result = evaluatePermission({
      actionId: 'publish_artifact',
      agentId: 'agent_1',
      approval: { id: 'a', actionId: 'publish_artifact', status: 'pending', expiresAt: FUTURE },
      now: NOW,
    });
    expect(result.decision).toBe('require_approval');
    expect(result.code).toBe('approval_required');
  });

  it('denies unknown actions by default', () => {
    const result = evaluatePermission({ actionId: 'not_a_real_action', agentId: 'agent_1', now: NOW });
    expect(result.decision).toBe('deny');
    expect(result.code).toBe('unknown_action');
  });

  it('flags spending actions as requiring approval and approval-gated', () => {
    const policy = getActionPolicy('spend_paid_api');
    expect(policy.category).toBe(3);
    expect(policy.involvesSpending).toBe(true);
    expect(policy.requiresApproval).toBe(true);
  });
});
