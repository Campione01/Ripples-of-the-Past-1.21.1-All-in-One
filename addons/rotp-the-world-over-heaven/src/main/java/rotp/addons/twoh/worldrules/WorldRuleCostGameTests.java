package rotp.addons.twoh.worldrules;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** What the world rules cost a creature, counted by how often their settings are asked for. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldRuleCostGameTests {
    private static final String BATCH = "twohWorldRuleCost";
    private static final int TICKS = 20;

    private WorldRuleCostGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aCreatureAsksNothingWhileNoRuleIsWritten(GameTestHelper helper) {
        int asked = asked(helper);
        helper.assertTrue(asked == 0,
                "Without a world rule " + TICKS + " ticks of one creature asked for the settings " + asked + " times");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aRuleThatSleepsUntilItsHeavenOpensCostsNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var shared = WorldRuleSavedData.global(level.getServer().overworld());
        var sleeping = new WorldRuleZone(shared.nextId(), TheWorldOverHeavenAddon.id("environment_gravity"), "low", Scope.REALM,
                Form.INSCRIBED, level.dimension(), helper.absolutePos(BlockPos.ZERO), 0, UUID.randomUUID(), "author", null,
                level.getGameTime(), 0, 0);
        shared.add(sleeping, 0, 0, null);
        try {
            int asked = asked(helper);
            helper.assertTrue(asked == 0, "A rule without an open heaven made " + TICKS
                    + " ticks of one creature ask for the settings " + asked + " times");
        } finally {
            shared.remove(sleeping.id());
        }
        helper.succeed();
    }

    /** How often one creature asks for the settings of the world rules. */
    private static int asked(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.assertTrue(Stream.concat(WorldRuleSavedData.local(level).entries().stream(),
                WorldRuleSavedData.global(level.getServer().overworld()).entries().stream())
                .allMatch(WorldRuleZone::dormantRealmInscription), "Fixture: another test left a world rule behind");
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 3, 2);
        int[] asked = {0};
        var previous = TwohWorldRules.configureSettings(null);
        TwohWorldRules.configureSettings(() -> {
            asked[0]++;
            return previous.get();
        });
        try {
            for (int tick = 0; tick < TICKS; tick++) {
                level.tickNonPassenger(zombie);
                zombie.getGravity();
                level.isRainingAt(zombie.blockPosition());
                WorldRuleEnvironment.localTimeForSunburn(zombie);
                TwohWorldRules.cropGrowthDivisor(level, zombie.blockPosition());
            }
        } finally {
            TwohWorldRules.configureSettings(previous);
        }
        return asked[0];
    }

    @GameTest(template = "empty", batch = "twohWorldRuleCostWritten")
    public static void aRuleOfOneAreaOrOfAllWorldsStillActs(GameTestHelper helper) {
        var level = helper.getLevel();
        var shared = WorldRuleSavedData.global(level.getServer().overworld());
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 3, 2);
        double normal = zombie.getGravity();
        for (Scope scope : List.of(Scope.AREA, Scope.UNIVERSE)) {
            var book = scope == Scope.AREA ? WorldRuleSavedData.local(level) : shared;
            var rule = new WorldRuleZone(shared.nextId(), TheWorldOverHeavenAddon.id("environment_gravity"), "low", scope,
                    Form.INSCRIBED, level.dimension(), zombie.blockPosition(), scope == Scope.AREA ? 16 : 0,
                    UUID.randomUUID(), "author", null, level.getGameTime(), 0, 0);
            book.add(rule, 0, 0, null);
            try {
                helper.assertTrue(zombie.getGravity() == normal * 0.5, "Low gravity of scope " + scope + " did not reach the creature");
            } finally {
                book.remove(rule.id());
            }
            helper.assertTrue(zombie.getGravity() == normal, "Low gravity of scope " + scope + " stayed after its end");
        }
        helper.succeed();
    }
}
