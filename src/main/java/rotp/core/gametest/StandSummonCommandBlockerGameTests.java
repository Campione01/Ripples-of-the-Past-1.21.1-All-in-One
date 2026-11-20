package rotp.core.gametest;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSummonCommandBlocker;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityUnsummonAction.StandUnsummonInstance;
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

	@GameTest(template = "empty")
	public static void aBlockedCancelDoesNotFinishAnOngoingRecall(GameTestHelper helper) {
		withStandPower(helper, power -> {
			StandType type = power.getPowerType();
			var user = power.getUser();
			StandEntity stand = summonStand(helper, power);

			type.onUserSummonCommand(user, power);
			var recall = stand.getCurStandAction();
			helper.assertTrue(recall instanceof StandUnsummonInstance && !recall.isOver(),
					"The summon key did not start the Stand's own unsummon");

			BLOCKED_RECALLS.add(user.getUUID());
			type.onUserCancelCommand(user, power);
			helper.assertTrue(power.getSummonedStandEntity() == stand && !stand.isRemoved()
					&& stand.getCurStandAction() == recall && !recall.isOver(),
					"A refused cancel finished or interrupted the Stand's ongoing unsummon");

			BLOCKED_RECALLS.remove(user.getUUID());
			type.onUserCancelCommand(user, power);
			helper.assertTrue(!power.isSummoned() && stand.isRemoved(),
					"An allowed cancel did not finish the same ongoing unsummon immediately");
		});
	}

	@GameTest(template = "empty")
	public static void theArmsToFullSummonCommandUsesTheRecallVeto(GameTestHelper helper) {
		withStandPower(helper, power -> {
			StandType type = power.getPowerType();
			var user = power.getUser();
			StandEntity stand = summonStand(helper, power);
			stand.setArmsOnlyMode();
			helper.assertTrue(stand.isArmsOnlyMode(), "Could not put Star Platinum in arms-only mode");

			BLOCKED_RECALLS.add(user.getUUID());
			type.onUserSummonCommand(user, power);
			helper.assertTrue(power.getSummonedStandEntity() == stand && stand.isArmsOnlyMode()
					&& stand.getCurStandAction() == null,
					"A recall veto let the summon key change the arms-only Stand");

			BLOCKED_RECALLS.remove(user.getUUID());
			BLOCKED_SUMMONS.add(user.getUUID());
			type.onUserSummonCommand(user, power);
			helper.assertTrue(power.getSummonedStandEntity() == stand && !stand.isArmsOnlyMode()
					&& stand.getCurStandAction() == null,
					"A summon veto prevented the summon key from bringing the same Stand fully out");
		});
	}

	private static void checkBlockedCommand(GameTestHelper helper, boolean summoning) {
		withStandPower(helper, power -> {
			StandType type = power.getPowerType();
			var user = power.getUser();
			Set<UUID> blockedUsers = summoning ? BLOCKED_SUMMONS : BLOCKED_RECALLS;
			StandEntity stand = summoning ? power.getSummonedStandEntity() : summonStand(helper, power);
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
		});
	}

	private static StandEntity summonStand(GameTestHelper helper, StandPower power) {
		helper.assertTrue(power.getPowerType().summon(power.getUser(), power), "Could not summon Star Platinum");
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null, "Star Platinum entity is missing");
		return stand;
	}

	private static void withStandPower(GameTestHelper helper, Consumer<StandPower> test) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(type != null, "Missing Star Platinum");
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "StandCommandBlock"));
		Vec3 pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		user.moveTo(pos.x, pos.y, pos.z);
		StandPower power = PowerClass.STAND.attachGet(user);
		try {
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand's mock user");
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
			test.accept(power);
		}
		finally {
			BLOCKED_SUMMONS.remove(user.getUUID());
			BLOCKED_RECALLS.remove(user.getUUID());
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
