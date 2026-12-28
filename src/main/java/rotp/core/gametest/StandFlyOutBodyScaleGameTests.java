package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/*
 * A strike's Stand offset is relative: StandOffsetFromUser multiplies it by its user's horizontal scale when it places the
 * Stand. StandMeleeReach.flyOutOffset is given a world distance and answers in that unit for a big and a small user alike,
 * whether the Stand keeps its attack's own offset, clamped to it, or flies out to the entity.
 */
@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class StandFlyOutBodyScaleGameTests {
	private static final double MIN_OFFSET = 0.5D;
	private static final double MAX_OFFSET = 1.5D;
	private static final double EPSILON = 1.0E-4D;

	private StandFlyOutBodyScaleGameTests() {}

	@GameTest(template = "empty")
	public static void aBigOrSmallUsersStandStopsWhereTheWorldDistanceSays(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		// world distances below, within and past the offsets 0.5 to 1.5 at the user's size
		try (Scene big = new Scene(helper, 2.0D)) {
			big.keeps(wrong, 0.6D);
			big.keeps(wrong, 2.0D);
			big.keeps(wrong, 4.0D);
			big.placedBefore(wrong, 3.5D);
			big.punching();
			big.reaching(wrong, 4.0D, false);
			big.reaching(wrong, 9.0D, true);
		}
		try (Scene small = new Scene(helper, 0.5D)) {
			small.keeps(wrong, 0.2D);
			small.keeps(wrong, 0.5D);
			small.keeps(wrong, 1.0D);
			small.placedBefore(wrong, 2.0D);
			small.punching();
			small.reaching(wrong, 2.3D, false);
			small.reaching(wrong, 3.6D, true);
		}
		helper.assertTrue(wrong.isEmpty(), "Stand offsets of scaled users: " + String.join("; ", wrong));
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final double size;
		final FakePlayer user;
		final EntityStandType type = ModStands.STAR_PLATINUM.get();
		final List<Cow> cows = new ArrayList<>();
		StandPower power;
		StandEntity stand;
		double scale;

		Scene(GameTestHelper helper, double size) {
			this.helper = helper;
			this.size = size;
			ServerLevel level = helper.getLevel();
			Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0.0D, 40.0D, 0.0D);
			user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FlyOutBodyScale"));
			try {
				user.setGameMode(GameType.SURVIVAL);
				user.setNoGravity(true);
				user.getAttribute(Attributes.SCALE).setBaseValue(size);
				user.refreshDimensions();
				user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
				helper.assertTrue(level.addFreshEntity(user), "fixture: could not add the user");
				power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED && type.summon(user, power),
						"fixture: could not summon Star Platinum for a user of size " + size);
				stand = power.getSummonedStandEntity();
				helper.assertTrue(stand != null && stand.getUser() == user, "fixture: the summoned Stand is missing");
				stand.setNoGravity(true);
				scale = stand.offsetFromUser.horizontalScale(user);
				helper.assertTrue(Math.abs(scale - size) < EPSILON,
						"fixture: the Stand of a user of size " + size + " is placed at scale " + scale);
				helper.assertTrue(!StandMeleeReach.reachesOut(stand), "fixture: the Stand reaches out with no action");
			}
			catch (RuntimeException | Error e) {
				close();
				throw e;
			}
		}

		// not a reaching attack: the attack's own offset holds, clamped in the Stand's units
		void keeps(List<String> wrong, double worldOffset) {
			double offset = StandMeleeReach.flyOutOffset(stand, cow(3.0D), worldOffset, MIN_OFFSET, MAX_OFFSET);
			check(wrong, "kept offset for " + worldOffset + " blocks", offset,
					Mth.clamp(worldOffset / scale, MIN_OFFSET, MAX_OFFSET));
		}

		// a strike that does not reach out, as EntityActionInstance places its Stand before the entity
		void placedBefore(List<String> wrong, double z) {
			Cow cow = cow(z);
			EntityActionInstance action = punch();
			action.setStandFrontOffsetFromTarget(stand, new ActionTarget(cow), MIN_OFFSET, MAX_OFFSET);
			Vec3 offset = action.getSyncedStandOffset();
			check(wrong, "blocks to the Stand before a cow " + z + " ahead", offset == null ? -1.0D : offset.z * scale, gap(cow));
		}

		// the Stand's current action is its punch, as a key press leaves it
		void punching() {
			LivingComponentAction.getComponent(stand).setAction(punch(), user, SyncType.NO_SYNC);
			helper.assertTrue(StandMeleeReach.reachesOut(stand), "fixture: the punch of a user of size " + size
					+ " does not reach out");
		}

		// a reaching punch: before an entity within the Stand's own reach, flown out to one past it
		void reaching(List<String> wrong, double z, boolean fliesOut) {
			Cow cow = cow(z);
			// 1.16 left a block between the Stand and the entity; at another size the Stand leaves its share of it
			double worldOffset = gap(cow) + 1.0D - StandUserSize.of(stand).reachScale();
			double expected = Mth.clamp(worldOffset / scale, MIN_OFFSET, MAX_OFFSET);
			if (fliesOut) {
				helper.assertTrue(StandMeleeReach.reachable(stand, cow), "fixture: the punch of a user of size " + size
						+ " does not reach out to a cow " + z + " ahead");
				expected = Math.min(worldOffset, StandMeleeReach.maxReach(stand, user, false)) / scale;
			}
			double offset = StandMeleeReach.flyOutOffset(stand, cow, gap(cow), MIN_OFFSET, MAX_OFFSET);
			check(wrong, (fliesOut ? "flown-out" : "reaching") + " offset for a cow " + z + " ahead", offset, expected);
			if ((offset > MAX_OFFSET + EPSILON) != fliesOut) {
				wrong.add("size " + size + ": the Stand " + (fliesOut ? "keeps its offset before" : "flies out to")
						+ " a cow " + z + " ahead");
			}
		}

		EntityActionInstance punch() {
			Ability punch = power.getAbility("punch");
			helper.assertTrue(punch instanceof EntityActionType, "fixture: Star Platinum has no punch action");
			EntityActionInstance action = ((EntityActionType) punch).initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			helper.assertTrue(action != null, "fixture: the punch did not start");
			return action;
		}

		// as EntityActionInstance measures it: from the user's feet to a block before the entity's near side
		double gap(Cow cow) {
			return new Vec3(cow.getX() - user.getX(), 0.0D, cow.getZ() - user.getZ()).length()
					- (1.0D + cow.getBoundingBox().getXsize() / 2.0D);
		}

		// a cow ahead at the user's eye height
		Cow cow(double z) {
			Cow cow = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(cow != null, "fixture: could not create a cow");
			cow.setNoAi(true);
			cow.setNoGravity(true);
			cow.moveTo(user.getX(), user.getEyeY() - cow.getBbHeight() / 2.0D, user.getZ() + z, 0.0F, 0.0F);
			helper.assertTrue(helper.getLevel().addFreshEntity(cow), "fixture: could not add a cow");
			cows.add(cow);
			return cow;
		}

		void check(List<String> wrong, String what, double actual, double expected) {
			if (Math.abs(actual - expected) > EPSILON) {
				wrong.add("size " + size + ": " + what + " is " + actual + ", not " + expected);
			}
		}

		@Override
		public void close() {
			cows.forEach(Cow::discard);
			if (power != null && power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}
}
