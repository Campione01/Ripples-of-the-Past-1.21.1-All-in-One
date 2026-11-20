package rotp.core.gametest;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSummonCommandBlocker;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSummonCommandBlockerGameTests {
	private static final Set<UUID> BLOCKED_SUMMONS = ConcurrentHashMap.newKeySet();
	private static final Set<UUID> BLOCKED_RECALLS = ConcurrentHashMap.newKeySet();
	private static final Component WARNING = Component.literal("Game test Stand command refusal");

	static {
		StandSummonCommandBlockers.register(JojoMod.resLoc("gametest_stand_summon_command_blocker"),
				StandSummonCommandBlocker.withMessage((user, power, summoning) ->
						(summoning ? BLOCKED_SUMMONS : BLOCKED_RECALLS).contains(user.getUUID()), WARNING));
	}

	private StandSummonCommandBlockerGameTests() {}

	@GameTest(template = "empty")
	public static void aBlockedSummonCommandDoesNotSummon(GameTestHelper helper) {
		checkBlockedCommand(helper, true);
	}

	@GameTest(template = "empty")
	public static void aBlockedRecallLeavesTheStandOut(GameTestHelper helper) {
		checkBlockedCommand(helper, false);
	}

	private static void checkBlockedCommand(GameTestHelper helper, boolean summoning) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(type != null, "Missing Star Platinum");
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "StandCommandBlock"));
		Vec3 pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		user.moveTo(pos.x, pos.y, pos.z);
		StandPower power = PowerClass.STAND.attachGet(user);
		Set<UUID> blockedUsers = summoning ? BLOCKED_SUMMONS : BLOCKED_RECALLS;
		try {
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand's mock user");
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
			if (!summoning) {
				helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
			}
			StandEntity stand = power.getSummonedStandEntity();
			blockedUsers.add(user.getUUID());
			var refusal = StandSummonCommandBlockers.refusal(user, power, summoning);
			helper.assertTrue(refusal != null && !refusal.isPositive() && WARNING.equals(refusal.getWarning())
					&& StandSummonCommandBlockers.refusal(user, power, !summoning) == null,
					"The blocker did not distinguish summon from recall or return its warning");
			type.onUserSummonCommand(user, power);
			assertCommandWasBlocked(helper, power, stand);
			type.onUserSummonCommand(user, power);
			assertCommandWasBlocked(helper, power, stand);
			if (summoning) {
				helper.assertTrue(type.summon(user, power), "The summon key veto blocked direct summon");
			}
			else {
				type.onUserCancelCommand(user, power);
				assertCommandWasBlocked(helper, power, stand);
				type.forceUnsummon(user, power);
				helper.assertTrue(!power.isSummoned() && stand.isRemoved(), "The recall key veto blocked forced unsummon");
			}
		}
		finally {
			blockedUsers.remove(user.getUUID());
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
		helper.succeed();
	}

	private static void assertCommandWasBlocked(GameTestHelper helper, StandPower power, StandEntity stand) {
		helper.assertTrue(power.isSummoned() == (stand != null) && power.getSummonedStandEntity() == stand
				&& (stand == null || !stand.isBeingRetracted() && stand.getCurStandAction() == null),
				"A refused command summoned Star Platinum or started recalling it");
	}
}
