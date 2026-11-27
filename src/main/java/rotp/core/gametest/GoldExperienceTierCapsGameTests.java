package rotp.core.gametest;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.GoldExperienceToothLifeformAbility;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceTierCapsGameTests {
	private static final String BATCH = "jojo_ripples_ge_budget";
	private static final String HORSE = "minecraft:horse";
	private static final String COW = "minecraft:cow";
	private static final String CAMEL = "minecraft:camel";

	private GoldExperienceTierCapsGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void goldExperienceBudgetGrowsWithResolve(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 150);
		CreatureScene.TestPlayer owner = scene.player("PointsOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		record(helper, scene, state, EntityType.HORSE, HORSE);
		record(helper, scene, state, EntityType.COW, COW);
		record(helper, scene, state, EntityType.CAMEL, CAMEL);
		for (int level = 0; level <= 4; level++) {
			power.setResolveLevel(level);
			helper.assertTrue(LifeformTier.of(power).pointCap() == 4 + 2 * level, "Wrong budget at Resolve " + level);
		}
		helper.assertTrue(LifeformPoints.of(kind(HORSE), scene.level) == 12, "Horse must occupy the full GE budget");
		helper.assertTrue(LifeformPoints.of(kind(CAMEL), scene.level) == 13, "Camel must exceed the full GE budget");
		helper.assertTrue(GoldExperienceLifeforms.creatable(kind(HORSE), scene.level, power).isPositive(), "Horse must fit at full Resolve");
		helper.assertFalse(GoldExperienceLifeforms.creatable(kind(CAMEL), scene.level, power).isPositive(), "Camel must stay above the GE budget");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void legacyCreationCheckUsesOnePointBudget(GameTestHelper helper) throws Throwable {
		var lookup = MethodHandles.lookup();
		var legacy = lookup.findStatic(GoldExperienceCreateLifeformAbility.class, "canCreateMoreLifeforms",
				MethodType.methodType(boolean.class, StandPower.class));
		var legacyCap = lookup.findVirtual(LifeformTier.class, "maxCounted", MethodType.methodType(int.class));

		CreatureScene scene = CreatureScene.open(helper, 312);
		var owner = scene.player("LegacyBudgetOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		var held = scene.lifeform(power, scene.mob(EntityType.COW, scene.at(2, 0), false));
		int cap = LifeformBudgets.of(power).cap();
		helper.assertTrue((int) legacyCap.invokeExact(LifeformTier.of(power)) == cap, "Legacy tier cap must expose the point cap");
		for (int used = cap - 1; used <= cap + 1; used++) {
			held.setLifeformPoints(COW, used);
			boolean allowed = (boolean) legacy.invokeExact(power);
			boolean fitsOnePoint = LifeformBudgets.refusal(power, 1) == null;
			helper.assertTrue(allowed == fitsOnePoint && allowed == (used < cap),
					"Legacy creation check disagrees with the one-point budget at " + used + "/" + cap);
		}

		held.setLifeformPoints(COW, cap - 1);
		var state = GoldExperienceLifeformState.get(owner);
		record(helper, scene, state, EntityType.HORSE, HORSE);
		state.setSelected(HORSE);
		helper.assertTrue(GoldExperienceCreateLifeformAbility.createSelectedLifeformEntity(scene.level, owner) == null,
				"The selected horse must still be refused when only one point remains");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void createAndToothShareThePointBudget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 151);
		CreatureScene.TestPlayer owner = scene.player("MaterialOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		record(helper, scene, state, EntityType.HORSE, HORSE);
		record(helper, scene, state, EntityType.CHICKEN, "minecraft:chicken");
		state.setSelected(HORSE);
		power.setResolveLevel(0);
		owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE, 2));
		var create = (GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform");
		var refusal = create.checkSpecificConditions(power);
		helper.assertTrue(!refusal.isPositive() && refusal.getWarning() != null && refusal.getWarning().getContents() instanceof TranslatableContents text
				&& text.getKey().equals("jojo.message.action_condition.ge_points_above_cap"), "Missing above-cap reason");
		power.getCurTypeData()._setSkillUnlocked("create_lifeform", true, false);
		helper.assertFalse(GoldExperienceToothLifeformAbility.canUseToothLifeform(power, owner), "Tooth ignored the budget");
		owner.getAbilities().instabuild = false;
		press(create, scene, owner, HORSE);
		helper.assertTrue(owner.getOffhandItem().getCount() == 2 && scene.level.getEntitiesOfClass(GETransformationEntity.class, around(owner)).isEmpty(),
				"Refusal consumed the source or started a transformation");

		power.setResolveLevel(4);
		helper.assertTrue(GoldExperienceToothLifeformAbility.canUseToothLifeform(power, owner), "Tooth refused an exact fit");
		press(create, scene, owner, HORSE);
		helper.assertTrue(owner.getOffhandItem().getCount() == 1 && LifeformBudgets.of(power).used() == 12, "Formation must reserve 12 points");
		press(create, scene, owner, "minecraft:chicken");
		helper.assertTrue(owner.getOffhandItem().getCount() == 1 && owner.lastToldKey("jojo.message.action_condition.ge_points_insufficient"),
				"Full budget must refuse a one-point kind without using the source");
		scene.onClose(() -> scene.level.getEntitiesOfClass(GETransformationEntity.class, around(owner)).forEach(Entity::discard));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void bossesAreNeverRecorded(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 152);
		CreatureScene.TestPlayer owner = scene.player("BossOwner", scene.at(0, 0));
		scene.goldExperience(owner, false);
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		for (EntityType<?> boss : List.of(EntityType.WARDEN, EntityType.ELDER_GUARDIAN, EntityType.WITHER, EntityType.ENDER_DRAGON)) {
			Entity seen = boss.create(scene.level);
			helper.assertTrue(seen != null, "Could not create boss fixture");
			state.learnLifeformsForEntity(seen, scene.level);
			helper.assertFalse(state.hasMetLifeform(EntityType.getKey(boss).toString()), "A boss entered the roster");
			seen.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void unregisteredStandsUseGoldExperiencesPointBudget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 153);
		CreatureScene.TestPlayer user = scene.player("FallbackOwner", scene.at(0, 0));
		StandPower power = scene.stand(user, JojoMod.resLoc("star_platinum"), false);
		power.setResolveLevel(0);
		helper.assertTrue(LifeformTier.of(power).pointCap() == 4, "Unregistered Stand must start with the GE budget");
		helper.assertFalse(GoldExperienceLifeforms.creatable(kind(CAMEL), scene.level, power).isPositive(), "Unregistered Stand ignored its fallback budget");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void pointRosterAndHeldRecordsCrossTheNetwork(GameTestHelper helper) {
		var held = new LifeformBudgets.Held(new UUID(1, 3), EntityType.getKey(EntityType.HORSE), Component.literal("Fixture Horse"), 12, 110, true);
		var sent = new TrGELifeformStatePacket(7, HORSE, List.of(HORSE, COW), List.of(), List.of(),
				TrGELifeformStatePacket.RosterKind.CREATIVE, List.of(new TrGELifeformStatePacket.KindCost(12, false), new TrGELifeformStatePacket.KindCost(3, true)),
				new LifeformBudget(12, 90), List.of(held), true, true, new UUID(4, 7), true);
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			sent.write(buf);
			var read = new TrGELifeformStatePacket(buf);
			helper.assertTrue(read.equals(sent) && buf.readableBytes() == 0, "Roster metadata did not round-trip");
		}
		finally { buf.release(); }
		helper.assertTrue(new TrGELifeformStatePacket(7, HORSE, List.of(HORSE), List.of(), List.of()).held().isEmpty(),
				"Five-argument constructor must remain usable");
		try {
			new TrGELifeformStatePacket.KindCost(37, false);
			helper.fail("Invalid cost passed validation");
		}
		catch (IllegalArgumentException expected) { }
		helper.succeed();
	}

	private static EntitySubtype<?> kind(String id) {
		return GoldExperienceLifeforms.subtypeFromId(id).orElseThrow();
	}

	private static void record(GameTestHelper helper, CreatureScene scene, GoldExperienceLifeformState state, EntityType<?> type, String id) {
		Entity seen = type.create(scene.level);
		helper.assertTrue(seen != null, "Could not create " + id);
		state.learnLifeformsForEntity(seen, scene.level);
		seen.discard();
		helper.assertTrue(state.hasMetLifeform(id), "Missing observed kind " + id);
	}

	private static void press(GoldExperienceCreateLifeformAbility ability, CreatureScene scene, CreatureScene.TestPlayer owner, String kind) {
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		try {
			input.writeBoolean(true).writeUtf(kind).writeBoolean(false);
			ability.onClick(scene.level, owner, input);
		}
		finally { input.release(); }
	}

	private static AABB around(Entity entity) { return entity.getBoundingBox().inflate(8); }
}
