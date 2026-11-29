/**
 * Shared domain types for Universal AI — Agent Builder & Workspace.
 *
 * Everything here is runtime-agnostic (Workers, Node, Android-adjacent logic)
 * and free of framework dependencies so it can be unit tested in isolation.
 */

export type IsoDateTime = string;

/** Three-tier permission model for agent actions. */
export type PermissionCategory = 1 | 2 | 3;

export type RiskLevel = 'low' | 'medium' | 'high' | 'critical';
