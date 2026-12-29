package com.shardbound.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.shardbound.battle.BattleAction;
import com.shardbound.progression.Attribute;
import com.shardbound.world.Facing;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/** JSON request bodies, validated before they reach the engine. */
public final class Requests {

    public static final int MAX_USERNAME = 30;
    public static final int MAX_ID = 64;
    /** The most cells one event may report: more than any area has (checked by {@code NavigationTest}). */
    public static final int MAX_WALKED = 256;

    private Requests() {
    }

    public record ProfileRequest(@NotBlank @Size(max = MAX_USERNAME) String username) { }

    public record NewGameRequest(@Positive int playerId, boolean demoMode) { }

    public record ChooseRequest(@Positive int choiceId) { }

    /** A cell of the area's map the player walked, counted from the top-left corner in cells of {@code world.cellTiles} (P-87). */
    public record WalkedCell(int x, int y) { }

    /**
     * The player's current pixel position on the area map and facing (§4.11), and in {@code walked} the map cells
     * they walked since the last event (P-87), as in the three requests below. Without cells the field is left out
     * of the request's hash, so an action from before it existed still matches its retry (P-56).
     */
    public record ExitRequest(@NotBlank @Size(max = MAX_ID) String exitId, @PositiveOrZero int x,
                              @PositiveOrZero int y, @NotNull Facing facing,
                              @JsonInclude(JsonInclude.Include.NON_NULL)
                              @Nullable @Size(max = MAX_WALKED) List<@NotNull WalkedCell> walked) { }

    public record InteractRequest(@NotBlank @Size(max = MAX_ID) String targetId, @PositiveOrZero int x,
                                  @PositiveOrZero int y, @NotNull Facing facing,
                                  @JsonInclude(JsonInclude.Include.NON_NULL)
                                  @Nullable @Size(max = MAX_WALKED) List<@NotNull WalkedCell> walked) { }

    /** A creep came within its aggro radius: its object name and the player's position (V2_SPEC §4.2). */
    public record EncounterRequest(@NotBlank @Size(max = MAX_ID) String creepId, @PositiveOrZero int x,
                                   @PositiveOrZero int y, @NotNull Facing facing,
                                   @JsonInclude(JsonInclude.Include.NON_NULL)
                                   @Nullable @Size(max = MAX_WALKED) List<@NotNull WalkedCell> walked) { }

    /** A battle round (V2_SPEC §7): {@code slot} (0–3) for SKILL, {@code itemId} for ITEM. */
    public record BattleRequest(@NotNull BattleAction.Kind kind, @Min(0) @Max(3) int slot,
                                @Nullable @Size(max = MAX_ID) String itemId) { }

    public record ItemRequest(@NotBlank @Size(max = MAX_ID) String itemId) { }

    /** The four quick slots, each a flask or consumable id or null (P-74). */
    public record QuickSlotsRequest(@NotNull @Size(min = 4, max = 4) List<@Nullable @Size(max = MAX_ID) String> slots) { }

    /** The cutscene the client finished or skipped (P-68). */
    public record CutsceneRequest(@NotBlank @Size(max = MAX_ID) String cutsceneId) { }

    /** The player stepped within a tile of their Lost Shards: their position (V2_SPEC §4.4, P-62). */
    public record RecoverRequest(@PositiveOrZero int x, @PositiveOrZero int y, @NotNull Facing facing,
                                 @JsonInclude(JsonInclude.Include.NON_NULL)
                                 @Nullable @Size(max = MAX_WALKED) List<@NotNull WalkedCell> walked) { }

    /** Points to add per attribute at a Lantern (P-61); attributes not named stay as they are. */
    public record LevelUpRequest(@NotNull Map<Attribute, @NotNull @Min(0) @Max(98) Integer> raises) { }

    /** The four skill slots, each a known skill id or null (P-61). */
    public record LoadoutRequest(@NotNull @Size(min = 4, max = 4) List<@Nullable @Size(max = MAX_ID) String> slots) { }
}
