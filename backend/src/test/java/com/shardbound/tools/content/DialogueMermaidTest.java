package com.shardbound.tools.content;

import com.shardbound.content.ContentFiles;
import com.shardbound.content.JsonContentReader;
import com.shardbound.content.RawContent;
import com.shardbound.content.RawContent.DialogueDef;
import com.shardbound.content.WorldReader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.shardbound.content.ContentEdits.REAL;
import static com.shardbound.content.ContentEdits.withText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The dialogue charts (P-80). */
class DialogueMermaidTest {

    private static DialogueMermaid charts(ContentFiles files) {
        return new DialogueMermaid(new JsonContentReader(files).read(), new WorldReader(files).readWorld());
    }

    private static String chart(ContentFiles files, String id) {
        DialogueDef dialogue = new JsonContentReader(files).read().dialogues().stream()
                .filter(d -> d.id().equals(id)).findFirst().orElseThrow();
        return charts(files).dialogue(dialogue);
    }

    @Test
    void aDialogueShowsItsOpeningPagesChoicesAndWhereTheyLead() {
        assertEquals("""
                flowchart TD
                    start(("corvin_offer"))
                    page_corvin_wares["Corvin the Merchant<br>corvin_wares"]
                    page_p04m["Corvin's Offer<br>p04m"]
                    page_p05m["The Tattoo<br>p05m"]
                    page_p11[["The Ash Falls<br>dialogue ash_falls"]]
                    back((("back to the world")))
                    start -->|"(1) ITEM heartshard #62;= 1"| page_p04m
                    start -->|"otherwise"| page_corvin_wares
                    page_corvin_wares -->|"Leave him to it"| back
                    page_p04m -->|"Accept the three hundred gold<br>+ GOLD gold 300<br>+ TAKE_ITEM heartshard 1<br>+ REP ASHEN 10"| page_p05m
                    page_p04m -->|"#34;You owe me for last night. Five hundred.#34;<br>locked unless AFFINITY corvin #62;= 10<br>+ GOLD gold 500<br>+ TAKE_ITEM heartshard 1<br>+ REP ASHEN 10"| page_p05m
                    page_p04m -->|"Put it away and walk back to the square"| back
                    page_p05m -->|"Follow him<br>+ SET_FLAG following_corvin 1"| back
                    page_p05m -->|"Go home and pretend you saw nothing"| page_p11
                """, chart(REAL, "corvin_offer"));
    }

    @Test
    void fightsAndEndingsHaveShapesOfTheirOwn() {
        String alley = chart(REAL, "alley_mouth");
        assertTrue(alley.contains("<br>fight: "), alley);
        assertTrue(alley.contains("-->|\"won\"|") && alley.contains("-->|\"lost\"|"), alley);
        String finale = chart(REAL, "finale");
        assertTrue(finale.contains("page_c5_resolver{\"") && finale.contains("page_END_TRUE([\""), finale);
        assertTrue(finale.contains("page_c5_resolver -->|\"(5) always\"| page_END_WANDERER"), finale);
    }

    @Test
    void awkwardLabelsCannotBreakTheChart() {
        ContentFiles awkward = withText(REAL, "dialogue/cottage_door.json", "\"Leave it\"",
                "\"end | \\\"quote\\\" #1 <b>`x`</b>\"");
        assertTrue(chart(awkward, "cottage_door").contains(
                "-->|\"end #124; #34;quote#34; #35;1 #60;b#62;#96;x#96;#60;/b#62;\"| back"), chart(awkward, "cottage_door"));
    }

    @Test
    void everyPageAndEveryChoiceOfTheGameIsDrawn() {
        RawContent raw = new JsonContentReader(REAL).read();
        DialogueMermaid charts = charts(REAL);
        for (DialogueDef dialogue : raw.dialogues()) {
            List<String> lines = charts.dialogue(dialogue).lines().map(String::strip).toList();
            List<String> pages = raw.nodes().stream().filter(n -> n.dialogueId().equals(dialogue.id()))
                    .map(RawContent.NodeDef::id).toList();
            for (String page : pages) {
                assertEquals(1, lines.stream().filter(l -> l.matches("page_" + page + "[^\\w ].*")).count(), page);
                long choices = raw.choices().stream().filter(c -> c.fromNode().equals(page)).count();
                long arrows = lines.stream().filter(l -> l.startsWith("page_" + page + " -->")).count();
                assertTrue(arrows >= choices && arrows > 0 || raw.endings().stream().anyMatch(e -> e.nodeId().equals(page)),
                        page + " has " + choices + " choices and " + arrows + " arrows");
            }
        }
    }

    @Test
    void theOverviewLinksWorldObjectsToTheirDialogues() {
        String overview = charts(REAL).overview();
        assertTrue(overview.contains("object_eldmere_square_brann --> talk_brann"), overview);
        assertTrue(overview.contains("new_game --> talk_storm_intro"), overview);
        assertTrue(overview.contains("talk_maren -.-> talk_ash_falls"), overview);
        new JsonContentReader(REAL).read().dialogues()
                .forEach(d -> assertTrue(overview.contains("talk_" + d.id() + "[\""), d.id()));
    }
}
