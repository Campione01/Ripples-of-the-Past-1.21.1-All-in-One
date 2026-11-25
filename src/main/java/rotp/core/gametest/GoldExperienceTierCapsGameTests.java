package rotp.core.gametest;

import java.util.Map;

import io.netty.buffer.Unpooled;

import rotp.core.api.creature.LifeformCaps;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.GoldExperienceToothLifeformAbility;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What Gold Experience can give life to (the owner: 「初始更嚴格小型線，隨覺悟進化逐步解鎖中小型到中型線，但大型線仍然維持封鎖，
 * 到黃鎮升級後完全解鎖」): it records every kind but the bosses, whatever its size; it creates the small line at its first
 * Resolve level and up to the medium line at its last, the kinds beyond waiting locked, named so on its user's client
 * and refused by Create with the cap they are over; a Stand without caps (Requiem's) creates every recorded kind.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceTierCapsGameTests {
	private static final String BATCH = "jojo_ripples_ge_caps";
	private static final String HORSE = "minecraft:horse";
	private static final String COW = "minecraft:cow";
	private static final String CAMEL = "minecraft:camel";

	private GoldExperienceTierCapsGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void goldExperiencesCapsGrowWithItsResolve(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 150);
		CreatureScene.TestPlayer owner = scene.player("CapsOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		helper.assertTrue(power.getMaxResolveLevel() == 4, "CREATURE premise: Gold Experience's top Resolve level is not 4");
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		record(helper, scene, state, EntityType.HORSE, HORSE);
		record(helper, scene, state, EntityType.COW, COW);
		record(helper, scene, state, EntityType.CAMEL, CAMEL);

		resolve(helper, power, 0);
		LifeformCaps.Excess horseAtFirst = GoldExperienceLifeforms.capExcess(kind(HORSE), scene.level, owner);
		helper.assertTrue(horseAtFirst != null && horseAtFirst.cap() == LifeformCaps.Cap.WIDTH,
				"CREATURE: at its first Resolve level Gold Experience is let make a horse (1.4 wide): " + horseAtFirst);
		helper.assertTrue(GoldExperienceLifeforms.createEntity(kind(HORSE), scene.level, owner) == null,
				"CREATURE: Create made a horse at the first Resolve level");
		Entity cow = GoldExperienceLifeforms.createEntity(kind(COW), scene.level, owner);
		helper.assertTrue(cow != null, "CREATURE: a cow (the small line) cannot be made at the first Resolve level");
		cow.discard();
		for (String small : java.util.List.of("minecraft:chicken", "minecraft:pig", "minecraft:sheep", "minecraft:goat",
				"minecraft:wolf", "minecraft:fox", "minecraft:cat", "minecraft:bee", "minecraft:parrot", "minecraft:axolotl",
				"minecraft:frog", "minecraft:rabbit", "minecraft:squid")) {
			LifeformCaps.Excess excess = GoldExperienceLifeforms.capExcess(kind(small), scene.level, owner);
			helper.assertTrue(excess == null, "CREATURE: the small line does not hold " + small + ": " + excess);
		}
		Map<String, LifeformCaps.Excess> lockedAtFirst = state.lockedLifeforms(scene.level);
		helper.assertTrue(lockedAtFirst.containsKey(HORSE) && lockedAtFirst.containsKey(CAMEL) && !lockedAtFirst.containsKey(COW),
				"CREATURE: the locked kinds at the first Resolve level are not the horse and the camel: " + lockedAtFirst.keySet());

		resolve(helper, power, 2);
		helper.assertTrue(Math.abs(LifeformCaps.of(power).maxWidth() - 1.2D) < 1.0E-6D,
				"CREATURE: halfway up its Resolve, Gold Experience's width cap is not halfway (1.2): " + LifeformCaps.of(power));

		resolve(helper, power, 4);
		Entity horse = GoldExperienceLifeforms.createEntity(kind(HORSE), scene.level, owner);
		helper.assertTrue(horse != null, "CREATURE: at full Resolve Gold Experience cannot make a horse (the medium line)");
		horse.discard();
		Map<String, LifeformCaps.Excess> lockedAtFull = state.lockedLifeforms(scene.level);
		helper.assertTrue(lockedAtFull.containsKey(CAMEL) && !lockedAtFull.containsKey(HORSE) && !lockedAtFull.containsKey(COW),
				"CREATURE: at full Resolve the camel (large) should stay locked, the horse and the cow not: "
						+ lockedAtFull.keySet());
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void createRefusesALockedKindNamingItsCap(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 151);
		CreatureScene.TestPlayer owner = scene.player("LockedOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		record(helper, scene, state, EntityType.HORSE, HORSE);
		state.setSelected(HORSE);
		helper.assertTrue(HORSE.equals(state.selectedLifeformId()), "CREATURE premise: the horse is not selected");
		resolve(helper, power, 0);
		GoldExperienceCreateLifeformAbility create = (GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform");
		helper.assertTrue(create != null, "CREATURE premise: Gold Experience has no Create Lifeform");
		ConditionCheck check = create.checkSpecificConditions(power);
		helper.assertTrue(!check.isPositive() && check.getWarning() != null
				&& check.getWarning().getContents() instanceof TranslatableContents told
				&& "jojo.message.action_condition.ge_lifeform_needs_requiem".equals(told.getKey()),
				"CREATURE: Create's conditions do not refuse a locked kind with its cap: " + check.getWarning());
		power.getCurTypeData()._setSkillUnlocked("create_lifeform", true, false);
		helper.assertTrue(!GoldExperienceToothLifeformAbility.canUseToothLifeform(power, owner),
				"CREATURE: a knocked-out tooth may become a locked kind");
		// a creative user's source is never used up
		owner.getAbilities().instabuild = false;
		owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE, 2));
		press(create, scene, owner);
		helper.assertTrue(owner.lastToldKey("jojo.message.action_condition.ge_lifeform_needs_requiem"),
				"CREATURE: a Create press on a locked kind was not answered with its cap: " + owner.actionBar);
		helper.assertTrue(owner.getOffhandItem().getCount() == 2 && transformations(scene, owner) == 0,
				"CREATURE: a Create press on a locked kind used its source or began a creature");

		resolve(helper, power, 4);
		helper.assertTrue(GoldExperienceToothLifeformAbility.canUseToothLifeform(power, owner),
				"CREATURE premise: at full Resolve a tooth still may not become the horse");
		press(create, scene, owner);
		helper.assertTrue(owner.getOffhandItem().getCount() == 1 && transformations(scene, owner) == 1,
				"CREATURE premise: at full Resolve a Create press on the horse did not begin it");
		scene.onClose(() -> scene.level.getEntitiesOfClass(GETransformationEntity.class, around(owner)).forEach(Entity::discard));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void bossesAreNeverRecorded(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 152);
		CreatureScene.TestPlayer owner = scene.player("BossOwner", scene.at(0, 0));
		scene.goldExperience(owner, false);
		GoldExperienceLifeformState state = GoldExperienceLifeformState.get(owner);
		for (EntityType<?> boss : java.util.List.of(EntityType.WARDEN, EntityType.ELDER_GUARDIAN, EntityType.WITHER,
				EntityType.ENDER_DRAGON)) {
			Entity seen = boss.create(scene.level);
			helper.assertTrue(seen != null, "CREATURE premise: could not create " + boss);
			state.learnLifeformsForEntity(seen, scene.level);
			seen.discard();
			helper.assertTrue(!state.hasMetLifeform(EntityType.getKey(boss).toString()),
					"CREATURE: Gold Experience recorded a boss: " + EntityType.getKey(boss));
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aStandWithoutCapsMakesEveryRecordedKind(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 153);
		CreatureScene.TestPlayer user = scene.player("UncappedUser", scene.at(0, 0));
		StandType other = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(other != null, "CREATURE premise: missing Star Platinum");
		StandPower power = PowerClass.STAND.attachGet(user);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(other)).status()
				== StandPowerTransitions.Status.APPLIED, "CREATURE premise: could not give Star Platinum");
		scene.onClose(() -> {
			if (power.hasPower()) {
				StandPowerTransitions.extract(power, other.getId());
			}
		});
		helper.assertTrue(LifeformCaps.of(power).isUnlimited(),
				"CREATURE: a Stand without caps of its own is held to some: " + LifeformCaps.of(power));
		Entity camel = GoldExperienceLifeforms.createEntity(kind(CAMEL), scene.level, user);
		helper.assertTrue(camel != null, "CREATURE: a Stand without caps cannot make a camel");
		camel.discard();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theLockedKindsCrossTheNetworkWithTheirCaps(GameTestHelper helper) {
		Map<String, LifeformCaps.Excess> locked = Map.of(HORSE, new LifeformCaps.Excess(LifeformCaps.Cap.WIDTH, 1.3964844D, 1.0D));
		TrGELifeformStatePacket sent = new TrGELifeformStatePacket(7, HORSE, java.util.List.of(HORSE, COW), java.util.List.of(),
				java.util.List.of(COW), locked);
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(new FriendlyByteBuf(Unpooled.buffer()),
				helper.getLevel().registryAccess());
		try {
			sent.write(buf);
			TrGELifeformStatePacket read = new TrGELifeformStatePacket(buf);
			helper.assertTrue(read.equals(sent) && buf.readableBytes() == 0,
					"CREATURE: the lifeform state packet did not come back whole: " + read.lockedLifeforms());
		}
		finally {
			buf.release();
		}
		helper.assertTrue(new TrGELifeformStatePacket(7, HORSE, java.util.List.of(HORSE), java.util.List.of(),
				java.util.List.of()).lockedLifeforms().isEmpty(), "CREATURE: a packet made without locked kinds has some");
		helper.succeed();
	}

	private static void record(GameTestHelper helper, CreatureScene scene, GoldExperienceLifeformState state,
			EntityType<?> type, String id) {
		Entity seen = type.create(scene.level);
		helper.assertTrue(seen != null, "CREATURE premise: could not create " + id);
		state.learnLifeformsForEntity(seen, scene.level);
		seen.discard();
		helper.assertTrue(state.hasMetLifeform(id), "CREATURE: Gold Experience did not record " + id);
	}

	private static EntitySubtype<?> kind(String id) {
		return GoldExperienceLifeforms.subtypeFromId(id).orElseThrow();
	}

	private static void resolve(GameTestHelper helper, StandPower power, int level) {
		power.setResolveLevel(level);
		helper.assertTrue(power.getResolveLevel() == level, "CREATURE premise: Gold Experience's Resolve level is not " + level);
	}

	private static void press(GoldExperienceCreateLifeformAbility create, CreatureScene scene, CreatureScene.TestPlayer owner) {
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		try {
			input.writeBoolean(true).writeUtf(HORSE).writeBoolean(false);
			create.onClick(scene.level, owner, input);
		}
		finally {
			input.release();
		}
	}

	private static int transformations(CreatureScene scene, CreatureScene.TestPlayer owner) {
		return scene.level.getEntitiesOfClass(GETransformationEntity.class, around(owner)).size();
	}

	private static AABB around(Entity entity) {
		return entity.getBoundingBox().inflate(8.0D);
	}
}
