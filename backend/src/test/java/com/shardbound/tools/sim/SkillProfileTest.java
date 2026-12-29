package com.shardbound.tools.sim;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The players of the report's last table, who err less in one way and as before in every other. */
class SkillProfileTest {

    private static final Map<String, SkillProfile> PROFILES = SkillProfile.read(JsonMapper.builder().build(), SkillProfile.FILE);

    @Test
    void theFileNamesThePlayersFromBestToWorst() {
        assertEquals(List.of("perfect", "average", "novice", "never-guards"), List.copyOf(PROFILES.keySet()));
    }

    @Test
    void drinkingEarlierAndForgettingLessChangeNothingElse() {
        SkillProfile novice = new SkillProfile("novice", 60, 20, 30, 45, 25);
        SkillProfile perfect = new SkillProfile("perfect", 0, 40, 0, 0, 0);
        assertEquals(new SkillProfile("novice", 60, 30, 30, 45, 25), novice.drinkingHalfwayTo(perfect));
        assertEquals(new SkillProfile("novice", 60, 20, 15, 45, 25), novice.forgetting(0.5));
        assertEquals(new SkillProfile("novice", 90, 20, 45, 67.5, 25), novice.erring(1.5));
    }
}
