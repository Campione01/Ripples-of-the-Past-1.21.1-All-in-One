package rotp.addons.twoh;

import java.util.Arrays;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.PowerClass;

/**
 * The owner, R775: a user of The World Over Heaven who really dies keeps the parts of the Saint's Corpse they have, whole or
 * not, unless D4C's setting says they fall. The scenes are D4C's; the Stand is ours, so they run where both are.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPartsAtDeathGameTests {
    private static final String BATCH = "twoh_parts_at_death";

    private TwohPartsAtDeathGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aPartInTheBodyStays(GameTestHelper helper) {
        scene(helper, "stay", "BODY");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aPartInTheBagStays(GameTestHelper helper) {
        scene(helper, "stay", "BAG");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aPartOnEitherCursorStays(GameTestHelper helper) {
        scene(helper, "stay", "CURSORS");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aPartOnACraftingSquareStays(GameTestHelper helper) {
        scene(helper, "stay", "CRAFTING_SQUARES");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theEyeBundleStays(GameTestHelper helper) {
        scene(helper, "stay", "EYE_BUNDLE");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theFinishedCorpseStaysAndSavesNobody(GameTestHelper helper) {
        scene(helper, "stay", "FINISHED_CORPSE");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void withTheSettingOnTheyFall(GameTestHelper helper) {
        scene(helper, "fall");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCreatureWithTheStandDropsThem(GameTestHelper helper) {
        scene(helper, "fallFromACreature");
    }

    private static void scene(GameTestHelper helper, String name, String... place) {
        if (ModList.get().isLoaded("rotp_d4c")) {
            Consumer<LivingEntity> giveStand = body ->
                    PowerClass.STAND.attachGet(body).setStand(TheWorldOverHeavenAddon.TWOH.get());
            try {
                var fixtures = Class.forName("rotp.addons.d4c.D4CPartsAtDeathTestFixtures");
                var method = Arrays.stream(fixtures.getMethods()).filter(each -> each.getName().equals(name))
                        .findFirst().orElseThrow();
                if (place.length == 0) method.invoke(null, helper, giveStand);
                else method.invoke(null, helper, place[0], giveStand);
            } catch (ReflectiveOperationException failure) {
                if (failure.getCause() instanceof RuntimeException cause) throw cause;
                if (failure.getCause() instanceof Error error) throw error;
                throw new IllegalStateException("D4C's scene " + name + " failed", failure);
            }
        }
        helper.succeed();
    }
}
