import { describe, expect, it } from 'vitest';
import { AGENT_TEMPLATES, getTemplate, PERSONALITY_PRESETS } from '../src/templates';

describe('agent starter templates', () => {
  it('contains only curated templates with unique ids', () => {
    const ids = AGENT_TEMPLATES.map((template) => template.id);
    expect(new Set(ids).size).toBe(ids.length);
    expect(ids.length).toBeGreaterThanOrEqual(6);
  });

  it('every template has a mission and a non-trivial prompt', () => {
    for (const template of AGENT_TEMPLATES) {
      expect(template.mission.length).toBeGreaterThan(10);
      expect(template.suggestedSystemPrompt.length).toBeGreaterThan(40);
      expect(template.suggestedModel).toBe('provider_default');
    }
  });

  it('every template uses a known personality preset', () => {
    for (const template of AGENT_TEMPLATES) {
      expect(PERSONALITY_PRESETS).toContain(template.suggestedPersonality);
    }
  });

  it('fabricates no ratings, usage counts or popularity claims', () => {
    const raw = JSON.stringify(AGENT_TEMPLATES);
    for (const banned of ['rating', 'stars', 'installs', 'downloads', 'popular', 'users_count']) {
      expect(raw.toLowerCase()).not.toContain(banned);
    }
  });

  it('looks up templates by id and rejects unknown ids', () => {
    expect(getTemplate('research_assistant')?.name).toBe('Research Assistant');
    expect(getTemplate('does-not-exist')).toBeUndefined();
  });
});
