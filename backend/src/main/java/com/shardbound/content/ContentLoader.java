package com.shardbound.content;

import com.shardbound.battle.BattleContent;
import com.shardbound.progression.GearRules;
import com.shardbound.progression.ProgressionRules;
import com.shardbound.exception.ContentValidationException;
import com.shardbound.world.World;
import com.shardbound.world.WorldRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

/**
 * Turns the content files into the immutable {@link GameContent} the engine
 * plays (P-04). Runs once at startup and stops it at the first stage of
 * {@link ContentValidator} checks that finds an error:
 * <ol>
 *   <li>JSON Schema validation of every file (shape, types, enums);</li>
 *   <li>reading world.json and the dialogues into {@link RawContent}, and
 *       regions.json, balance.json and the maps into the {@link World};</li>
 *   <li>dialogue checks (reachability, dead ends, references, flags, quests);</li>
 *   <li>map checks (structure, references, BFS reachability of every object);</li>
 *   <li>assembling the objects, checking the cutscenes and ordering the quests
 *       (cycles are rejected).</li>
 * </ol>
 */
public class ContentLoader {

    private static final Logger LOG = LoggerFactory.getLogger(ContentLoader.class);

    public GameContent load(ContentFiles files) {
        stopOnErrors(ContentValidator.schemas(files));
        RawContent raw = new JsonContentReader(files).read();
        WorldReader worldReader = new WorldReader(files);
        World world = worldReader.readWorld();
        WorldRules rules = worldReader.readRules();
        BattleContentReader battleReader = new BattleContentReader(files);
        BattleContent battle = battleReader.readBattle();
        ProgressionRules progression = battleReader.readProgression();
        GearRules gear = battleReader.readGear();

        ContentValidator validator = new ContentValidator(raw, world, battle);
        stopOnErrors(validator.dialogues());
        stopOnErrors(validator.maps());

        List<CutsceneReader.RawCutscene> rawCutscenes = new CutsceneReader().read(files);
        GameContent content = new ContentAssembler().assemble(raw, world, rules, battle, progression, gear,
                rawCutscenes);
        stopOnErrors(validator.cutscenes(content.cutscenes()));
        content.prepareForPlay();
        LOG.info("Content loaded: {} areas, {} dialogues, {} nodes, {} items, {} quests", world.areas().size(),
                raw.dialogues().size(), content.graph().nodes().size(), content.items().size(),
                content.questManager().quests().size());
        return content;
    }

    /** Refuses the content if a stage found errors; otherwise logs the stage's warnings. */
    private static void stopOnErrors(List<ContentProblem> problems) {
        List<ContentProblem> errors = problems.stream().filter(ContentProblem::isError).toList();
        if (!errors.isEmpty()) {
            throw new ContentValidationException(errors.getFirst().stage().headline(),
                    errors.stream().map(ContentProblem::message).toList());
        }
        for (ContentProblem warning : problems) {
            LOG.warn("Content: {}", warning.message());
        }
    }

    /** Convenience for tests and tools: load straight from a content folder. */
    public static GameContent fromDirectory(Path dir) {
        return new ContentLoader().load(ContentFiles.fromDirectory(dir));
    }
}
