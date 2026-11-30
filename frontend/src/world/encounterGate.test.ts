import { describe, expect, it } from 'vitest';
import { EncounterGate } from './encounterGate';

// P-71: one encounter request per approach; after a refusal, none until its reason can have changed.

describe('EncounterGate', () => {
  it('asks once when the player enters a creep\'s radius, not on every check inside it', () => {
    const gate = new EncounterGate();
    expect(gate.ask([], 0)).toBeNull();
    expect(gate.ask(['slime'], 10)).toBe('slime');
    for (let t = 20; t < 5_000; t += 16) expect(gate.ask(['slime'], t)).toBeNull();
  });

  it('asks again after the player has left the radius and come back', () => {
    const gate = new EncounterGate();
    gate.ask(['slime'], 0);
    expect(gate.ask([], 100)).toBeNull();
    expect(gate.ask(['slime'], 200)).toBe('slime');
  });

  it('after a refusal with a retry-after, asks once when it has passed, even while standing in range', () => {
    const gate = new EncounterGate();
    gate.ask(['slime'], 0);
    gate.refused('slime', 700, 50);
    expect(gate.ask(['slime'], 400)).toBeNull();
    expect(gate.ask([], 500)).toBeNull();
    expect(gate.ask(['slime'], 600), 'leaving and coming back does not cut the wait short').toBeNull();
    expect(gate.ask(['slime'], 750)).toBe('slime');
    expect(gate.ask(['slime'], 800)).toBeNull();
  });

  it('after a refusal without a retry-after, waits until the player leaves the radius and comes back', () => {
    const gate = new EncounterGate();
    gate.ask(['slime'], 0);
    gate.refused('slime', undefined, 10);
    for (let t = 20; t < 60_000; t += 1_000) expect(gate.ask(['slime'], t)).toBeNull();
    expect(gate.ask([], 60_000)).toBeNull();
    expect(gate.ask(['slime'], 60_100)).toBe('slime');
  });

  it('asks about the first creep in the server\'s order that may attack, and not about one still waiting', () => {
    const gate = new EncounterGate();
    expect(gate.ask(['rat', 'slime'], 0)).toBe('rat');
    gate.refused('rat', undefined, 0);
    expect(gate.ask(['rat', 'slime'], 10), 'the slime was already in range when the rat was asked about').toBeNull();
    expect(gate.ask(['rat'], 20)).toBeNull();
    expect(gate.ask(['rat', 'slime'], 30)).toBe('slime');
  });
});
