package rotp.core.gametest;

import java.util.UUID;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A running ledger tells for whom none of its nodes comes due any more ({@link LedgerSession#isExempt}), so that an add-on
 * that foretells what is fated for a player does not foretell a node that will not come: the ones the request names, the
 * ones taken out of the fate later, and the ones that died for real since the landing.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateExemptQueryGameTests {
	private static final String BATCH = "jojo_ripples_fate_exempt_query_";
	private static final ResourceLocation OVER = JojoMod.resLoc("gametest_over");
	private static final ResourceLocation ERASE = JojoMod.resLoc("gametest_erase");
	/** Far enough that no node comes due while a test looks. */
	private static final int LATER = 30;

	private FateExemptQueryGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "taken_out")
	public static void aSubjectTakenOutOfAFateIsAskedExemptAndNobodyElseIs(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig named = pig(helper, 2, 4);
		Pig later = pig(helper, 2, 2);
		Pig other = pig(helper, 4, 2);
		LedgerSession fate = apply(scene, ledger(named, later, other), ApplyRequest.plain().exempting(named.getUUID()));

		helper.assertTrue(fate.isExempt(named.getUUID()), "The subject the request names is not asked exempt from the start");
		helper.assertTrue(!fate.isExempt(later.getUUID()) && !fate.isExempt(other.getUUID()),
				"A subject nobody took out of the fate is asked exempt");
		helper.assertTrue(!fate.isExempt(UUID.randomUUID()), "A subject the ledger has no node of is asked exempt");

		fate.exempt(later.getUUID(), ERASE);
		helper.assertTrue(fate.isExempt(later.getUUID()), "A subject taken out of the fate is not asked exempt");
		helper.assertTrue(fate.isExempt(named.getUUID()), "Taking another subject out made the one the request names not exempt");
		helper.assertTrue(!fate.isExempt(other.getUUID()), "Taking a subject out made another one exempt");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "died")
	public static void aSubjectWhoDiedForRealIsAskedExemptForFateDoesNotKillTwice(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig dies = pig(helper, 2, 4);
		Pig lives = pig(helper, 4, 2);
		LedgerSession fate = apply(scene, ledger(dies, lives), ApplyRequest.plain());
		helper.assertTrue(!fate.isExempt(dies.getUUID()), "Fixture: a subject nobody took out of the fate is asked exempt");

		helper.runAfterDelay(1, () -> dies.hurt(scene.level.damageSources().generic(), 100.0F));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(dies.isDeadOrDying(), "Fixture: the creature did not die");
			helper.assertTrue(fate.isExempt(dies.getUUID()),
					"A subject who died for real since the landing is not asked exempt, and none of his nodes comes any more");
			helper.assertTrue(!fate.isExempt(lives.getUUID()), "A subject who is alive and in the fate is asked exempt");
			helper.succeed();
		});
	}

	private static LedgerSession apply(WorldHistoryScene scene, Ledger ledger, ApplyRequest request) {
		LedgerSession session = FateLedger.apply(scene.server, ledger, request).orElseThrow();
		scene.afterTest(() -> session.end(OVER));
		return session;
	}

	private static Ledger ledger(Pig... subjects) {
		Ledger.Builder builder = Ledger.builder(JojoMod.resLoc("gametest_fate_exempt_query"));
		for (Pig subject : subjects) {
			builder.injury(subject.getUUID(), LATER, 5.0F, 10.0F, null);
		}
		return builder.build();
	}

	// The framework walls a one-block template in with barriers, at x and z up to 1 of its corner: a mob there
	// stands in a wall.
	private static Pig pig(GameTestHelper helper, int x, int z) {
		helper.assertTrue(x > 1 || z > 1, "Fixture: a mob at " + x + ", " + z + " would stand in the cell's barrier");
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(x, 2, z));
		pig.setNoGravity(true);
		pig.setNoAi(true);
		return pig;
	}
}
