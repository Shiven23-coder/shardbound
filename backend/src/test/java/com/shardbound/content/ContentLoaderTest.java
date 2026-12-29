package com.shardbound.content;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.shardbound.exception.ContentValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

import static com.shardbound.content.ContentEdits.REAL;
import static com.shardbound.content.ContentEdits.withEdit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What stops the server from starting: each stage of checks refuses the content with its own headline and all of
 * its errors, the earliest failing stage speaks first, and warnings are only logged.
 */
class ContentLoaderTest {

    private static final String SCHEMA = "Content does not match its JSON Schema";
    private static final String DIALOGUE = "Dialogue content failed validation";
    private static final String MAPS = "Maps failed validation";
    private static final String CUTSCENES = "Cutscenes failed validation";

    private final Logger logger = (Logger) LoggerFactory.getLogger(ContentLoader.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();

    @BeforeEach
    void listen() {
        log.start();
        logger.addAppender(log);
    }

    @AfterEach
    void stopListening() {
        logger.detachAppender(log);
    }

    private List<String> warnings() {
        return log.list.stream().filter(e -> e.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static void assertRefused(ContentFiles files, String headline, String... problems) {
        ContentValidationException e = assertThrows(ContentValidationException.class,
                () -> new ContentLoader().load(files));
        assertEquals(List.of(problems), e.problems());
        assertEquals(headline + "\n - " + String.join("\n - ", problems), e.getMessage());
    }

    private static ObjectNode firstChoice(ObjectNode dialogue) {
        return (ObjectNode) dialogue.get("nodes").get(0).get("choices").get(0);
    }

    /** Elder Maren's first choice also sets {@code flag}. */
    private static ContentFiles marenSets(ContentFiles files, String flag) {
        return withEdit(files, "dialogue/maren.json", dialogue -> firstChoice(dialogue).putArray("effects").addObject()
                .put("type", "SET_FLAG").put("key", flag).put("value", 1));
    }

    private static ContentFiles unknownSpeaker(ContentFiles files) {
        return withEdit(files, "dialogue/maren.json",
                dialogue -> ((ObjectNode) dialogue.get("nodes").get(0)).put("speaker", "nobody"));
    }

    private static ContentFiles unknownIntro(ContentFiles files) {
        return withEdit(files, "bosses.json",
                bosses -> ((ObjectNode) bosses.get("bosses").get(0)).put("introCutscene", "no_such_scene"));
    }

    @Test
    void schemaProblemsStopTheServer() {
        assertRefused(withEdit("balance.json", balance -> balance.remove("$schema")),
                SCHEMA, "balance.json: names no \"$schema\"");
    }

    @Test
    void dialogueErrorsStopTheServer() {
        assertRefused(unknownSpeaker(REAL),
                DIALOGUE, "Unknown NPC 'nobody' in speaker of node maren_greet (check 5)");
    }

    @Test
    void mapErrorsStopTheServer() {
        assertRefused(withEdit("regions.json", regions -> ((ObjectNode) regions.get("start")).put("spawn", "nowhere")),
                MAPS, "Start spawn nowhere is not in " + new WorldReader(REAL).readWorld().start().area());
    }

    @Test
    void aDialogueMayNotSetAFlagThatOnlyTheEngineSets() {
        ContentValidationException e = assertThrows(ContentValidationException.class,
                () -> new ContentLoader().load(marenSets(REAL, "herald_defeated")));
        assertTrue(e.getMessage().startsWith(MAPS), e.getMessage());
        assertEquals(1, e.problems().size());
        assertTrue(e.problems().getFirst().endsWith(" sets engine flag herald_defeated; only the engine may"),
                e.getMessage());
    }

    @Test
    void aBossWithoutItsCutsceneStopsTheServer() {
        assertRefused(unknownIntro(REAL), CUTSCENES, "boss ashen_herald names unknown cutscene no_such_scene");
    }

    @Test
    void theEarliestFailingStageSpeaksFirst() {
        ContentFiles brokenMapAndScene = marenSets(unknownIntro(REAL), "herald_defeated");
        ContentValidationException maps = assertThrows(ContentValidationException.class,
                () -> new ContentLoader().load(brokenMapAndScene));
        assertTrue(maps.getMessage().startsWith(MAPS), maps.getMessage());

        assertRefused(unknownSpeaker(brokenMapAndScene),
                DIALOGUE, "Unknown NPC 'nobody' in speaker of node maren_greet (check 5)");
    }

    @Test
    void aWarningIsLoggedAndTheServerStarts() {
        assertTrue(new ContentLoader().load(marenSets(REAL, "never_read")).graph().nodes().size() > 10);
        assertTrue(warnings().contains("Content: Flag never_read is set but never read (check 7)"),
                warnings().toString());
    }

    /** The engine opens chests, lights Lanterns, counts deaths and records a boss's fall: those flags are in use (P-80). */
    @Test
    void flagsOnlyTheEngineSetsOrReadsAreNoFalseAlarms() {
        new ContentLoader().load(REAL);
        assertEquals(List.of("Content: Flag met_wardens is read but never set (check 6)",
                "Content: Flag used_dark_power is read but never set (check 6)"), warnings());
    }

    @Test
    void aStageThatFailsReportsItsErrorsWithoutItsWarnings() {
        ContentFiles broken = unknownSpeaker(marenSets(REAL, "never_read"));
        ContentValidationException e = assertThrows(ContentValidationException.class,
                () -> new ContentLoader().load(broken));
        assertFalse(e.getMessage().contains("never_read"), e.getMessage());
        assertEquals(List.of(), warnings());
    }
}
