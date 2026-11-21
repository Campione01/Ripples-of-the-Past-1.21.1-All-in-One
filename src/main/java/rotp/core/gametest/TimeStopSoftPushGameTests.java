package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.JojoModConfig.FrozenEntityContact;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopSoftPushGameTests {
	private TimeStopSoftPushGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void frozenMobDoesNotShoveTimeStopMover(GameTestHelper helper) {
		Player mover = player(helper, GameType.SURVIVAL);
		Cow contact = cow(helper, mover);
		TimeStopState state = state(helper);
		try {
			stopTime(helper, state, mover);
			helper.assertTrue(state.shouldFreeze(contact) && !mover.canCollideWith(contact)
					&& contact.isPushable(), "Expected a frozen soft mob next to the mover");

			Vec3 initialMotion = new Vec3(0.03, 0.1, 0.02);
			mover.setDeltaMovement(initialMotion);
			mover.hasImpulse = false;
			contact.push(mover);
			helper.assertTrue(mover.getDeltaMovement().equals(initialMotion) && !mover.hasImpulse,
					"A frozen mob shoved the mover when the mob received the contact call");
			helper.assertTrue(contact.getDeltaMovement().horizontalDistanceSqr() > 0,
					"Suppressing a shove on the mover also removed the opposite impulse on the target");

			mover.push(contact);
			helper.assertTrue(mover.getDeltaMovement().equals(initialMotion) && !mover.hasImpulse,
					"A frozen mob shoved the mover when the mover received the contact call");
			mover.push(0.12, 0, 0);
			helper.assertTrue(mover.getDeltaMovement().x > initialMotion.x && mover.hasImpulse,
					"An explicit impulse on the mover was suppressed");
		}
		finally {
			state.removeInstance(mover.getId());
			contact.discard();
			mover.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void ordinaryEntityContactRemains(GameTestHelper helper) {
		Player mover = player(helper, GameType.SURVIVAL);
		Player guest = player(helper, GameType.CREATIVE);
		Cow contact = cow(helper, mover);
		TimeStopState state = state(helper);
		try {
			guest.setPos(mover.position().add(-0.4, 0, 0));
			stopTime(helper, state, mover);
			helper.assertTrue(state.shouldFreeze(contact) && !state.shouldFreeze(guest),
					"Expected the Creative guest to move independently of the frozen mob");
			assertShove(helper, guest, contact, "A frozen mob lost its ordinary contact with a Creative guest");
			assertShove(helper, mover, guest, "An unfrozen guest lost its ordinary contact with the time-stop mover");

			state.removeInstance(mover.getId());
			helper.assertTrue(!state.shouldFreeze(contact), "The mob remained frozen after its stop ended");
			assertShove(helper, mover, contact, "Soft contact did not return when time resumed");
		}
		finally {
			state.removeInstance(mover.getId());
			contact.discard();
			guest.discard();
			mover.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void hardCollisionAndHitDetectionRemain(GameTestHelper helper) {
		Player mover = player(helper, GameType.SURVIVAL);
		Cow target = cow(helper, mover);
		Boat boat = EntityType.BOAT.create(helper.getLevel());
		BlockPos wall = new BlockPos(2, 1, 1);
		TimeStopState state = state(helper);
		try {
			helper.assertTrue(boat != null, "Could not create a boat");
			Vec3 start = mover.position();
			boat.setPos(start.add(0.5, 0, 0));
			helper.assertTrue(helper.getLevel().addFreshEntity(target) && helper.getLevel().addFreshEntity(boat),
					"Could not add the collision fixtures");
			stopTime(helper, state, mover);
			helper.assertTrue(state.shouldFreeze(target) && state.shouldFreeze(boat) && mover.canCollideWith(boat),
					"Expected frozen soft and hard contacts next to the mover");
			assertShove(helper, mover, boat, "A hard contact lost its normal impulse");

			Vec3 from = target.position().add(-0.8, 0.7, 0);
			Vec3 to = from.add(1.6, 0, 0);
			var hit = ProjectileUtil.getEntityHitResult(mover, from, to, new AABB(from, to).inflate(1),
					entity -> entity == target && entity.isPickable(), from.distanceToSqr(to));
			helper.assertTrue(hit != null && hit.getEntity() == target, "The frozen mob stopped receiving entity hits");

			boat.setPos(start.add(1.7, 0, 0));
			assertBlocked(helper, mover, start, "The mover went through a hard entity collision");

			boat.discard();
			helper.setBlock(wall, Blocks.STONE);
			assertBlocked(helper, mover, start, "The mover went through a wall");
		}
		finally {
			state.removeInstance(mover.getId());
			helper.setBlock(wall, Blocks.AIR);
			if (boat != null) {
				boat.discard();
			}
			target.discard();
			mover.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void vanillaContactOptionRestoresFrozenMobShove(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<FrozenEntityContact> config = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Stand settings", "Time Stop", "frozenEntityContact"));
		FrozenEntityContact original = config.get();
		Player mover = player(helper, GameType.SURVIVAL);
		Cow contact = cow(helper, mover);
		TimeStopState state = state(helper);
		try {
			config.set(FrozenEntityContact.VANILLA);
			stopTime(helper, state, mover);
			helper.assertTrue(state.shouldFreeze(contact), "The VANILLA contact option thawed the mob");
			assertShove(helper, mover, contact, "The VANILLA contact option did not restore the shove");
		}
		finally {
			config.set(original);
			state.removeInstance(mover.getId());
			contact.discard();
			mover.discard();
		}
		helper.succeed();
	}

	private static TimeStopState state(GameTestHelper helper) {
		return helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
	}

	private static void stopTime(GameTestHelper helper, TimeStopState state, Player mover) {
		mover.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
		helper.assertTrue(state.tryPutInstance(TimeStopState.Instance.of(mover.getId(), 200, 200,
				mover.chunkPosition(), 2, mover, "soft_push_gametest")) && !state.shouldFreeze(mover),
				"Could not start a stop with a mobile owner");
	}

	private static Player player(GameTestHelper helper, GameType gameType) {
		Player player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ts-soft-contact")) {
			@Override
			public boolean isCreative() {
				return gameType.isCreative();
			}
		};
		player.setPos(helper.absoluteVec(new Vec3(0.8, 1, 1.5)));
		return player;
	}

	private static Cow cow(GameTestHelper helper, Player mover) {
		Cow cow = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(cow != null, "Could not create a cow");
		cow.setPos(mover.position().add(0.4, 0, 0));
		return cow;
	}

	private static void assertShove(GameTestHelper helper, Player recipient, Entity contact, String message) {
		recipient.setDeltaMovement(Vec3.ZERO);
		recipient.hasImpulse = false;
		recipient.push(contact);
		helper.assertTrue(recipient.getDeltaMovement().horizontalDistanceSqr() > 0 && recipient.hasImpulse, message);
	}

	private static void assertBlocked(GameTestHelper helper, Player mover, Vec3 start, String message) {
		mover.setPos(start);
		mover.move(MoverType.SELF, new Vec3(2, 0, 0));
		helper.assertTrue(mover.getX() > start.x && mover.getX() < start.x + 2 - 1e-6, message);
	}
}
