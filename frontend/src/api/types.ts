// Friendly names for the types generated from api/openapi.json (P-07).
// Never write view types by hand: change the Java records, run
// `mvnw test` (it regenerates api/openapi.json), then `npm run gen:api`.
import type { components } from './schema.gen';

type Schemas = components['schemas'];

export type SessionView = Schemas['SessionView'];
export type Mode = SessionView['mode'];
export type WorldView = Schemas['WorldView'];
export type PlayerView = Schemas['PlayerView'];
export type Facing = PlayerView['facing'];
export type NpcView = Schemas['NpcView'];
export type DialogueView = Schemas['DialogueView'];
export type ChoiceView = Schemas['ChoiceView'];
export type HudView = Schemas['HudView'];
export type WeaponView = Schemas['WeaponView'];
export type CreepView = Schemas['CreepView'];
export type BattleView = Schemas['BattleView'];
export type FighterView = Schemas['FighterView'];
export type StatusView = Schemas['StatusView'];
export type MenuView = Schemas['MenuView'];
export type SkillView = Schemas['SkillView'];
export type BagItemView = Schemas['BagItemView'];
export type HitView = Schemas['HitView'];
export type RewardsView = Schemas['RewardsView'];
export type ToastView = Schemas['ToastView'];
export type QuickSlotView = Schemas['QuickSlotView'];
export type SmithView = Schemas['SmithView'];
export type SmithWeaponView = Schemas['SmithWeaponView'];
export type InventoryView = Schemas['InventoryView'];
export type ItemView = Schemas['ItemView'];
export type QuestView = Schemas['QuestView'];
export type ReputationView = Schemas['ReputationView'];
export type AffinityView = Schemas['AffinityView'];
export type JournalView = Schemas['JournalView'];
export type EndingView = Schemas['EndingView'];
export type LanternView = Schemas['LanternView'];
export type LostShardsView = Schemas['LostShardsView'];
export type LanternMenuView = Schemas['LanternMenuView'];
export type AttributeView = Schemas['AttributeView'];
export type StatsView = Schemas['StatsView'];
export type LoadoutSlotView = Schemas['LoadoutSlotView'];
export type KnownSkillView = Schemas['KnownSkillView'];
export type LevelPreviewView = Schemas['LevelPreviewView'];
export type LevelUpRequest = Schemas['LevelUpRequest'];
/** One of the six attributes (VIGOR …, P-61). */
export type AttributeId = AttributeView['id'];
/** Points to add per attribute at a Lantern. */
export type Raises = Partial<Record<AttributeId, number>> & LevelUpRequest['raises'];

export type ProfileResponse = Schemas['ProfileResponse'];
export type SlotView = Schemas['SlotView'];
export type AchievementView = Schemas['AchievementView'];
export type EndingInfoView = Schemas['EndingInfoView'];
export type LeaderboardView = Schemas['LeaderboardView'];
/** A map cell the player walked, reported with a world event (P-87). */
export type WalkedCell = Schemas['WalkedCell'];
export type InspectorView = Schemas['InspectorView'];

export type BattleRequest = Schemas['BattleRequest'];
export type BattleActionKind = BattleRequest['kind'];

/** An RFC 9457 error body; `code` is stable and safe to switch on. */
export type Problem = Schemas['Problem'];

/** Why the server refused an encounter and, for a wary creep, when it may attack (P-71). */
export interface EncounterRefusal {
  reason: NonNullable<Problem['reason']>;
  retryAfterMs?: number;
}

/** Where the server last saw the player; sent with WORLD_EVENT_REJECTED (§4.11). */
export interface LastPosition {
  areaId: string;
  x: number;
  y: number;
  facing: Facing;
}
export type CutsceneView = Schemas['CutsceneView'];
export type CutsceneStepView = Schemas['StepView'];
export type CutsceneActorView = Schemas['ActorView'];
export type BossBarView = Schemas['BossBarView'];
export type BraceView = Schemas['BraceView'];
export type BossView = Schemas['BossView'];
