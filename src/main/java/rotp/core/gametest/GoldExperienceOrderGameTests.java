package rotp.core.gametest;

import java.util.List;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClBirthPresetPacket;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GETransformationEntity.FollowTargetMode;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.subsystems.mobcontrol.MobControlState;
import io.netty.buffer.Unpooled;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Gold Experience's orders (GoldExperienceOrders): its creator orders a lifeform that still counts under the profile
 * jojo_ripples:gold_experience with the numbers of the Stands page; the follow modes of its making are automatic orders
 * with a time limit where 1.16's goals had none, and the record no longer paths the creature itself (C4-C6); the birth
 * order its creator picked comes with it out of Create, a Delayed birth holding the object back first.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceOrderGameTests {
	private static final String BATCH = "jojo_ripples_ge_orders";
	private static final String PIG = "minecraft:pig";

	private GoldExperienceOrderGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aCreatorOrdersHisLifeformWithGoldExperiencesNumbers(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 159);
		CreatureScene.TestPlayer owner = scene.player("OrderOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("OrderStranger", scene.at(0, -6));
		StandPower power = scene.goldExperience(owner, false);
		scene.goldExperience(stranger, false);
		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(2, 1), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 6), false);
		Zombie another = scene.mob(EntityType.ZOMBIE, scene.at(3, 6), false);
		scene.lifeform(power, wolf);
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered(),
				"CREATURE: Gold Experience's creator could not order his lifeform to stay");
		OrderView stay = only(wolf);
		helper.assertTrue(stay.profile().equals(GoldExperienceOrders.PROFILE)
				&& stay.ticksTotal() == StandSpecials.GE_ORDER_STAY_SECONDS.ticks(power),
				"CREATURE: a lifeform's Stay is not Gold Experience's (profile, time): " + stay);
		refused(helper, CreatureOrders.issue(stranger, wolf, CoreOrders.STAY.get(), OrderParam.NONE), CreatureOrders.REFUSED_NOT_OWNER,
				"another Gold Experience user's order to the lifeform");

		owner.getAbilities().instabuild = false;
		power.setStamina(power.getMaxStamina());
		float before = power.getStamina();
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(zombie)).isOrdered(),
				"CREATURE premise: the lifeform's Attack on a zombie was refused");
		OrderView attack = CreatureOrders.active(wolf).stream().filter(view -> view.id().equals(CoreOrders.ATTACK.getId()))
				.findFirst().orElse(null);
		helper.assertTrue(attack != null && attack.ticksTotal() == StandSpecials.GE_ORDER_ATTACK_SECONDS.ticks(power),
				"CREATURE: a lifeform's Attack does not last Gold Experience's time: " + attack);
		helper.assertTrue(power.getStamina() < before, "CREATURE: a lifeform's Attack cost its creator no stamina");
		refused(helper, CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(another)),
				CreatureOrders.REFUSED_COOLDOWN, "a second Attack within Gold Experience's cooldown");

		List<Mob> five = List.of(wolf, lifeform(scene, power, 1), lifeform(scene, power, 2), lifeform(scene, power, 3),
				lifeform(scene, power, 4));
		refused(helper, CreatureOrders.issue(owner, five, CoreOrders.FOLLOW.get(), OrderParam.NONE), CreatureOrders.REFUSED_TOO_MANY,
				"an order to five lifeforms (Gold Experience: four at once)");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void theWaysALifeformIsMadeAreAutomaticOrdersWithTimeLimits(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 160);
		CreatureScene.TestPlayer owner = scene.player("ImplicitOwner", scene.at(0, 0));
		CreatureScene.TestPlayer thrower = scene.player("ImplicitThrower", scene.at(-6, -6));
		StandPower power = scene.goldExperience(owner, false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 7), false);
		Pig followed = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		Wolf homer = scene.mob(EntityType.WOLF, scene.at(-2, 4), true);
		Wolf angry = scene.mob(EntityType.WOLF, scene.at(4, 1), false);
		scene.lifeformBorn(power, followed, thrower, FollowTargetMode.TRACK, List.of());
		scene.lifeformBorn(power, homer, zombie, FollowTargetMode.AGGRO_TRACK, List.of());
		scene.lifeformBorn(power, angry, zombie, FollowTargetMode.AGGRO_FORGETFUL, List.of());
		OrderView follow = only(followed);
		helper.assertTrue(follow.id().equals(CoreOrders.FOLLOW.getId()) && follow.implicit() && !follow.birth()
				&& thrower.getUUID().equals(follow.param().entityId())
				&& follow.ticksTotal() == StandSpecials.GE_ORDER_FOLLOW_SECONDS.ticks(power),
				"CREATURE: a thrown lifeform's following of its thrower is not an automatic Follow with a time: " + follow);
		MobControlState.Request move = MobControlState.get(followed).winner(ControlSlot.MOVE);
		helper.assertTrue(move != null && move.directive() instanceof MoveDirective directive && directive.entity() == thrower,
				"CREATURE: a thrown lifeform's Follow does not walk after its thrower: " + (move != null ? move.directive() : null));
		OrderView homing = only(homer);
		helper.assertTrue(homing.id().equals(GoldExperienceOrders.HOMING.getId()) && homing.implicit()
				&& zombie.getUUID().equals(homing.param().entityId())
				&& homing.ticksTotal() == StandSpecials.GE_ORDER_HOMING_SECONDS.ticks(power),
				"CREATURE: a tooth's lifeform going for the tooth's owner is not an automatic Homing with a time: " + homing);
		OrderView attack = only(angry);
		helper.assertTrue(attack.id().equals(CoreOrders.ATTACK.getId()) && attack.implicit()
				&& attack.ticksTotal() == GoldExperienceOrders.IMPLICIT_ATTACK_TICKS,
				"CREATURE: a lifeform's going for whom its creator hurt is not an automatic Attack with a time: " + attack);
		// 1.16 had the record move the creature every tick (navigation.moveTo): only its orders move it now
		// standing on the ground, so that a path could be made for it (a mob without AI never lands by itself)
		for (int tick = 0; tick < 5; tick++) {
			followed.setOnGround(true);
			power.userStandEffects.tick();
		}
		helper.assertTrue(followed.getNavigation().getPath() == null,
				"CREATURE: the record still paths its creature itself: " + followed.getNavigation().getPath());
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(homer.getTarget() == zombie,
					"CREATURE: a Homing lifeform did not go for the origin of its source: target " + homer.getTarget());
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void theBirthOrderItsCreatorPickedComesOutOfCreate(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 161);
		CreatureScene.TestPlayer owner = scene.player("BirthOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		int timedReturn = 100;
		CommanderState.get(owner).setPresets(GoldExperienceOrders.PROFILE,
				List.of(new BirthOrder(GoldExperienceOrders.TIMED_RETURN.getId(), OrderParam.ticks(timedReturn))));
		GETransformationEntity transformation = createPig(helper, scene, owner, power);
		int born = transformation.getDuration() - transformation.tickCount + 5;
		helper.runAfterDelay(born, () -> {
			Pig pig = pigNear(scene, owner);
			helper.assertTrue(pig != null, "CREATURE premise: Create made no pig in " + born + " ticks");
			OrderView birth = CreatureOrders.active(pig).stream()
					.filter(view -> view.id().equals(GoldExperienceOrders.TIMED_RETURN.getId())).findFirst().orElse(null);
			helper.assertTrue(birth != null && birth.birth() && !birth.implicit() && birth.ticksTotal() == timedReturn,
					"CREATURE: the Timed return its creator picked did not come with the pig: " + CreatureOrders.active(pig));
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aDelayedBirthHoldsTheObjectBackFirst(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 162);
		CreatureScene.TestPlayer owner = scene.player("DelayOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		int delay = 40;
		CommanderState.get(owner).setPresets(GoldExperienceOrders.PROFILE,
				List.of(new BirthOrder(GoldExperienceOrders.DELAYED_BIRTH.getId(), OrderParam.ticks(delay))));
		GETransformationEntity transformation = createPig(helper, scene, owner, power);
		helper.assertTrue(transformation.tickCount == -delay,
				"CREATURE: a Delayed birth of " + delay + " ticks did not hold the object back: it starts at " + transformation.tickCount);
		int duration = transformation.getDuration();
		helper.runAfterDelay(duration + delay / 2, () -> helper.assertTrue(pigNear(scene, owner) == null,
				"CREATURE: a Delayed birth's pig came at its usual time"));
		helper.runAfterDelay(duration + delay + 5, () -> {
			helper.assertTrue(pigNear(scene, owner) != null, "CREATURE: a Delayed birth's pig never came");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aBirthPresetIsCheckedKeptAndCrossesTheNetwork(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 167);
		CreatureScene.TestPlayer owner = scene.player("PresetOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		ResourceLocation profile = GoldExperienceOrders.PROFILE;
		BirthOrder timedReturn = new BirthOrder(GoldExperienceOrders.TIMED_RETURN.getId(), OrderParam.ticks(200));
		helper.assertTrue(CreatureOrders.setBirthPreset(owner, profile, List.of(timedReturn)) == null
				&& CreatureOrders.birthPreset(owner, profile).equals(List.of(timedReturn)),
				"CREATURE: a Timed return of 10 s was not kept as Gold Experience's birth order");
		int max = GoldExperienceOrders.maxTicks(GoldExperienceOrders.TIMED_RETURN.getId(), power);
		presetRefused(helper, owner, profile, List.of(timedReturn, new BirthOrder(GoldExperienceOrders.VENOM.getId(), OrderParam.NONE)),
				CreatureOrders.REFUSED_TOO_MANY, "two birth orders (Gold Experience: one slot)");
		presetRefused(helper, owner, profile, List.of(new BirthOrder(CoreOrders.STAY.getId(), OrderParam.NONE)),
				CreatureOrders.REFUSED_NOT_AT_BIRTH, "a Stay as a birth order");
		presetRefused(helper, owner, profile, List.of(new BirthOrder(GoldExperienceOrders.TIMED_RETURN.getId(), OrderParam.ticks(max + 1))),
				CreatureOrders.REFUSED_BAD_PARAM, "a Timed return longer than its limit");
		presetRefused(helper, owner, profile, List.of(new BirthOrder(GoldExperienceOrders.TIMED_RETURN.getId(), OrderParam.NONE)),
				CreatureOrders.REFUSED_BAD_PARAM, "a Timed return without a time");
		presetRefused(helper, owner, profile, List.of(new BirthOrder(GoldExperienceOrders.HOMING.getId(), OrderParam.entity(owner))),
				CreatureOrders.REFUSED_BAD_PARAM, "a Homing on an entity picked beforehand");
		presetRefused(helper, owner, profile, List.of(new BirthOrder(CoreOrders.STANCE.getId(), OrderParam.mode("natural"))),
				CreatureOrders.REFUSED_BAD_PARAM, "a Stance with no stance");
		presetRefused(helper, owner, JojoMod.resLoc("no_such_profile"), List.of(timedReturn),
				CreatureOrders.REFUSED_NOT_IN_PROFILE, "a birth order of a profile that does not exist");
		helper.assertTrue(CreatureOrders.birthPreset(owner, profile).equals(List.of(timedReturn)),
				"CREATURE: a refused birth order replaced the kept one: " + CreatureOrders.birthPreset(owner, profile));
		BirthOrder homing = new BirthOrder(GoldExperienceOrders.HOMING.getId(), OrderParam.NONE);
		BirthOrder stance = new BirthOrder(CoreOrders.STANCE.getId(), OrderParam.mode("defensive"));
		helper.assertTrue(CreatureOrders.setBirthPreset(owner, profile, List.of(homing)) == null
				&& CreatureOrders.setBirthPreset(owner, profile, List.of(stance)) == null,
				"CREATURE premise: a Homing (its origin found at birth) or a Defensive stance was refused as a birth order");

		CompoundTag saved = CommanderState.get(owner).serializeNBT(scene.level.registryAccess());
		CommanderState copy = new CommanderState();
		copy.deserializeNBT(scene.level.registryAccess(), saved);
		helper.assertTrue(copy.presets(profile).equals(List.of(stance)), "CREATURE: a birth order did not survive a save: " + saved);

		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(new FriendlyByteBuf(Unpooled.buffer()), scene.level.registryAccess());
		try {
			ClBirthPresetPacket sent = new ClBirthPresetPacket(profile, List.of(timedReturn));
			sent.write(buf);
			ClBirthPresetPacket read = new ClBirthPresetPacket(buf);
			helper.assertTrue(read.equals(sent) && buf.readableBytes() == 0, "CREATURE: a birth order packet did not come back whole: " + read);
		}
		finally {
			buf.release();
		}
		helper.assertTrue(CreatureOrders.setBirthPreset(owner, profile, List.of()) == null
				&& CreatureOrders.birthPreset(owner, profile).isEmpty(), "CREATURE: an empty birth order list did not clear it");
		helper.succeed();
	}

	private static void presetRefused(GameTestHelper helper, CreatureScene.TestPlayer owner, ResourceLocation profile,
			List<BirthOrder> orders, String reason, String what) {
		String refusal = CreatureOrders.setBirthPreset(owner, profile, orders);
		helper.assertTrue(reason.equals(refusal), "CREATURE: " + what + " was not refused with " + reason + " but " + refusal);
	}

	private static GETransformationEntity createPig(GameTestHelper helper, CreatureScene scene, CreatureScene.TestPlayer owner,
			StandPower power) {
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		Entity seen = EntityType.PIG.create(scene.level);
		helper.assertTrue(seen != null, "CREATURE premise: could not create a pig");
		state.learnLifeformsForEntity(seen, scene.level);
		seen.discard();
		state.setSelected(PIG);
		GoldExperienceCreateLifeformAbility create = (GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform");
		helper.assertTrue(create != null, "CREATURE premise: Gold Experience has no Create Lifeform");
		owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE));
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		try {
			input.writeBoolean(true).writeUtf(PIG).writeBoolean(false);
			create.onClick(scene.level, owner, input);
		}
		finally {
			input.release();
		}
		List<GETransformationEntity> made = scene.level.getEntitiesOfClass(GETransformationEntity.class, around(owner));
		helper.assertTrue(made.size() == 1, "CREATURE premise: a Create press made " + made.size() + " transformations");
		scene.onClose(() -> {
			scene.level.getEntitiesOfClass(GETransformationEntity.class, around(owner)).forEach(Entity::discard);
			scene.level.getEntitiesOfClass(Pig.class, around(owner)).forEach(Entity::discard);
		});
		return made.get(0);
	}

	private static Pig pigNear(CreatureScene scene, CreatureScene.TestPlayer owner) {
		List<Pig> pigs = scene.level.getEntitiesOfClass(Pig.class, around(owner));
		return pigs.isEmpty() ? null : pigs.get(0);
	}

	private static AABB around(Entity entity) {
		return entity.getBoundingBox().inflate(8.0D);
	}

	private static Pig lifeform(CreatureScene scene, StandPower power, int row) {
		Pig pig = scene.mob(EntityType.PIG, scene.at(-3, row), false);
		scene.lifeform(power, pig);
		return pig;
	}

	private static OrderView only(Mob creature) {
		List<OrderView> views = CreatureOrders.active(creature);
		if (views.size() != 1) {
			throw new net.minecraft.gametest.framework.GameTestAssertException("CREATURE: expected one order on " + creature
					+ ", got " + views);
		}
		return views.get(0);
	}

	private static void refused(GameTestHelper helper, OrderResult result, String reason, String what) {
		helper.assertTrue(!result.isOrdered() && (OrderResult.REFUSAL_PREFIX + reason).equals(result.refusalKey()),
				"CREATURE: " + what + " was not refused with " + reason + " but " + result);
	}

}
