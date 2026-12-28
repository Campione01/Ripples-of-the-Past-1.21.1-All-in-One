package rotp.addons.twoh.overwrite.individualtime;

import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy.Params;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy.Target;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndividualTimePolicyGameTests {
    private IndividualTimePolicyGameTests() {}

    @GameTest(template = "empty", batch = "twohIndividualTimePolicy")
    public static void individualTimeUsesCorpseTiersAndRefusesSelfFreeze(GameTestHelper helper) {
        var entityFreeze = new Params(Target.ENTITY, 0);
        var peerFreeze = new Params(Target.PLAYER, 0);
        var selfFreeze = new Params(Target.SELF, 0);
        var baseline = limitsFor(0);
        var early = limitsFor(3);
        var late = limitsFor(6);
        var peak = limitsFor(CorpsePower.PART_COUNT);

        helper.assertTrue(!IndividualTimePolicy.permits(baseline, new Params(Target.ENTITY, 0.25))
                        && !IndividualTimePolicy.permits(baseline, entityFreeze)
                        && IndividualTimePolicy.permits(early, new Params(Target.ENTITY, 0.25)),
                "R38 early corpse tiers did not control rate bounds");
        helper.assertTrue(!IndividualTimePolicy.permits(late, peerFreeze)
                        && !IndividualTimePolicy.permits(peak, selfFreeze)
                        && !IndividualTimePolicy.permits(peak, new Params(Target.ENTITY, 0.3)),
                "R38 policy accepted an invalid freeze or an off-step rate");
        helper.assertValueEqual(IndividualTimePolicy.durationTicks(late, entityFreeze), 1200L, "R38 entity freeze");
        helper.assertValueEqual(IndividualTimePolicy.durationTicks(peak, entityFreeze), 2400L, "R38 peak entity freeze");
        helper.assertValueEqual(IndividualTimePolicy.durationTicks(peak, peerFreeze), 300L, "R38 peer freeze");
        helper.assertValueEqual(IndividualTimePolicy.durationTicks(peak, new Params(Target.SELF, 0.125)), 0L,
                "R38 positive self rate is permanent");
        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        helper.assertValueEqual(IndividualTimePolicy.price(cost, 140, 1, 1, 1, 1), 0L, "R38 neutral rate price");
        helper.assertValueEqual(IndividualTimePolicy.price(cost, 140, 0, 1, 1, 1), 140L, "R38 freeze price");
        helper.assertValueEqual(IndividualTimePolicy.price(cost, 100, 0.5, 1, 1, 1), 50L, "half the time taken");
        helper.assertValueEqual(IndividualTimePolicy.price(cost, 100, 2, 1, 1, 1), 200L, "twice the time given");
        helper.assertValueEqual(IndividualTimePolicy.price(cost, 100, 8, 1, 1, 1), 1_400L, "eight times the time given");
        helper.assertValueEqual(IndividualTimePolicy.objectPrice(cost, 100, 2, 1, 1), 25L, "a thing twice as fast");
        helper.assertValueEqual(IndividualTimePolicy.objectPrice(cost, 100, 0, 1, 1), 100L, "a thing stopped");
        var author = new TwohMockPlayer(helper);
        var operation = OverwriteDefinitions.current().operation(IndividualTimePolicy.ID);
        if (IndividualTimeOverwrite.available()) {
            helper.assertTrue(operation != null, "R38 registered clock is missing from the operation catalogue");
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, author, 0), Code.WRONG_TARGET,
                    "R38 real write path accepted self freeze");
        } else {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock") && operation == null,
                    "R38 unsupported clock was offered or the candidate core did not register");
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, author, 2), Code.DISABLED,
                    "R38 unsupported core accepted a positive rate");
        }
        helper.assertTrue(!IndividualTimeOverwrite.write(author, author, 0, 0, null)
                        && IndividualTimeOverwrite.state(author) == null,
                "R38 self freeze wrote a record");
        helper.succeed();
    }

    private static IndividualTimePolicy.Limits limitsFor(int count) {
        var parts = Set.copyOf(CorpsePower.PART_IDS.subList(0, count));
        return IndividualTimePolicy.readLimits(TwohCorpseLimits.forParts(IndividualTimePolicy.ID, parts));
    }
}
