package rotp.core.gametest;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.block.WoodenCoffinBlock;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.BladeHatEntity;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.SatiporojaScarfBindingEntity;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.item.BubbleGlovesItem;
import rotp.core.item.KnifeItem;
import rotp.core.item.TommyGunItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoreVariationGameTests {
	private static final BlockPos FEET = new BlockPos(2, 2, 2);
	private static final InteractionHand MAIN_HAND = InteractionHand.MAIN_HAND;

	private CoreVariationGameTests() {}

	@GameTest(template = "empty")
	public static void itemAndEntityVariantsFollowReportedInput(GameTestHelper helper) {
		for (InputState input : InputState.values()) {
			checkVariant(helper, input, CoreVariationGameTests::checkKnives);
			checkVariant(helper, input, CoreVariationGameTests::checkTommyGun);
			checkVariant(helper, input, CoreVariationGameTests::checkBubbleGloves);
			checkVariant(helper, input, CoreVariationGameTests::checkBladeHat);
			checkVariant(helper, input, CoreVariationGameTests::checkSatiporojaScarf);
			checkVariant(helper, input, CoreVariationGameTests::checkCoffin);
			checkVariant(helper, input, CoreVariationGameTests::checkCocoJumbo);
			checkVariant(helper, input, CoreVariationGameTests::checkRopeTrap);
			checkVariant(helper, input, CoreVariationGameTests::checkDoublePress);
			checkVariant(helper, input, CoreVariationGameTests::checkDebugDummy);
			checkVariant(helper, input, CoreVariationGameTests::checkCharacterTestItem);
		}
		helper.succeed();
	}

	private static void checkVariant(GameTestHelper helper, InputState input, Consumer<Fixture> check) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(FEET)));
		try {
			input.apply(player);
			helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add a Variation test player");
			check.accept(new Fixture(helper, player, input));
		}
		finally {
			StandManualInput.clear(player);
			player.discard();
		}
	}

	private static void checkKnives(Fixture f) {
		StandPower power = PowerClass.STAND.attachGet(f.player);
		power.setStand(ModStands.THE_WORLD.get());
		int stackSize = KnifeItem.MAX_KNIVES_THROW * 2;
		ItemStack knives = new ItemStack(ModItems.KNIFE.get(), stackSize);
		f.player.setItemInHand(MAIN_HAND, knives);
		try {
			f.require(ModStands.THE_WORLD.get().summon(f.player, power) && power.getSummonedStandEntity() != null,
					"The World could not be summoned for the knife volley");
			knives.use(f.level(), f.player, MAIN_HAND);
			int thrown = f.active() ? 1 : stackSize;
			f.require(knives.getCount() == stackSize - thrown && f.projectiles(KnifeEntity.class).size() == thrown,
					"Expected " + thrown + " knives from the player and The World combined");
		}
		finally {
			f.projectiles(KnifeEntity.class).forEach(Entity::discard);
			ModStands.THE_WORLD.get().forceUnsummon(f.player, power);
		}
	}

	private static void checkTommyGun(Fixture f) {
		ItemStack gun = new ItemStack(ModItems.TOMMY_GUN.get());
		ItemStack iron = new ItemStack(Items.IRON_NUGGET, 2);
		ItemStack powder = new ItemStack(Items.GUNPOWDER);
		f.player.setItemInHand(MAIN_HAND, gun);
		f.player.getInventory().setItem(1, iron);
		f.player.getInventory().setItem(2, powder);
		gun.use(f.level(), f.player, MAIN_HAND);
		f.require(TommyGunItem.getAmmo(gun) == (f.active() ? 2 : 0)
				&& iron.isEmpty() == f.active() && powder.isEmpty() == f.active()
				&& f.player.isUsingItem() != f.active(), "Tommy Gun chose the wrong reload or firing branch");
	}

	private static void checkBubbleGloves(Fixture f) {
		ItemStack gloves = new ItemStack(ModItems.BUBBLE_GLOVES.get());
		ItemStack soap = new ItemStack(ModItems.SOAP.get());
		BubbleGlovesItem.setAmmo(gloves, 12);
		f.player.setItemInHand(MAIN_HAND, gloves);
		f.player.getInventory().setItem(1, soap);
		gloves.use(f.level(), f.player, MAIN_HAND);
		f.require(BubbleGlovesItem.getAmmo(gloves) == (f.active() ? BubbleGlovesItem.MAX_AMMO : 12)
				&& soap.isEmpty() == f.active(), "Bubble Gloves chose the wrong reload branch");
	}

	private static void checkBladeHat(Fixture f) {
		ItemStack hat = new ItemStack(ModItems.BLADE_HAT.get());
		f.player.setItemInHand(MAIN_HAND, hat);
		try {
			hat.use(f.level(), f.player, MAIN_HAND);
			f.require(f.player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.BLADE_HAT.get()) == f.active()
					&& f.projectiles(BladeHatEntity.class).size() == (f.active() ? 0 : 1),
					"Blade Hat chose the wrong equip or throw branch");
		}
		finally {
			f.projectiles(BladeHatEntity.class).forEach(Entity::discard);
		}
	}

	private static void checkSatiporojaScarf(Fixture f) {
		HamonData hamon = grantHamon(f.player);
		f.require(hamon.learnSkill(ModHamonSkills.SATIPOROJA_SCARF.get())
				&& hamon.learnSkill(ModHamonSkills.SNAKE_MUFFLER.get()), "Could not learn the scarf skills");
		var target = f.helper.spawn(EntityType.COW, new Vec3(2.5D, 2.0D, 3.5D));
		ItemStack scarf = new ItemStack(ModItems.SATIPOROJA_SCARF.get());
		f.player.setItemInHand(MAIN_HAND, scarf);
		try {
			float health = target.getHealth();
			f.require(scarf.getItem().hurtEnemy(scarf, target, f.player) && target.getHealth() < health,
					"Scarf melee did not hit the target");
			var bindings = f.projectiles(SatiporojaScarfBindingEntity.class);
			f.require(target.hasEffect(ModStatusEffects.STUN) == f.active()
					&& bindings.size() == (f.active() ? 1 : 0)
					&& bindings.stream().allMatch(binding -> binding.getEntityAttachedTo() == target),
					"The scarf bound the target in the wrong input state");
		}
		finally {
			f.projectiles(SatiporojaScarfBindingEntity.class).forEach(Entity::discard);
			target.discard();
		}
	}

	private static void checkCoffin(Fixture f) {
		BlockPos head = FEET.north();
		BlockPos foot = FEET;
		var previousHead = f.helper.getBlockState(head);
		var previousFoot = f.helper.getBlockState(foot);
		var coffin = ModBlocks.WOODEN_COFFIN_OAK.get(DyeColor.WHITE).get().defaultBlockState();
		try {
			f.helper.setBlock(head, coffin.setValue(BedBlock.PART, BedPart.HEAD));
			f.helper.setBlock(foot, coffin.setValue(BedBlock.PART, BedPart.FOOT));
			BlockPos absoluteHead = f.helper.absolutePos(head);
			var hit = new BlockHitResult(Vec3.atCenterOf(absoluteHead), Direction.UP, absoluteHead, false);
			f.helper.getBlockState(head).useWithoutItem(f.level(), f.player, hit);
			f.require(f.player.isSleeping() != f.active(), "Coffin chose the wrong lid toggle or sleep branch");
			for (BlockPos half : List.of(head, foot)) {
				var state = f.helper.getBlockState(half);
				f.require(state.getValue(WoodenCoffinBlock.CLOSED) && state.getValue(BedBlock.OCCUPIED) != f.active(),
						"Coffin did not update both halves for the selected branch");
			}
		}
		finally {
			if (f.player.isSleeping()) {
				f.player.stopSleeping();
			}
			f.helper.setBlock(head, previousHead);
			f.helper.setBlock(foot, previousFoot);
		}
	}

	private static void checkCocoJumbo(Fixture f) {
		var turtle = f.helper.spawn(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new Vec3(2.5D, 2.0D, 3.5D));
		try {
			turtle.setHasKey(true);
			turtle.mobInteract(f.player, MAIN_HAND);
			f.require(turtle.hasKey() != f.active()
					&& f.player.getMainHandItem().is(ModItems.MR_PRESIDENT_KEY.get()) == f.active(),
					"Coco Jumbo removed the key in the wrong input state");
		}
		finally {
			turtle.discard();
		}
	}

	private static void checkRopeTrap(Fixture f) {
		HamonData hamon = grantHamon(f.player);
		f.require(hamon.learnSkill(ModHamonSkills.ROPE_TRAP.get()), "Could not learn Rope Trap");
		ItemStack string = new ItemStack(Items.STRING, 2);
		f.player.getInventory().setItem(8, string);
		var previousFloor = f.helper.getBlockState(FEET.below());
		var previousFeet = f.helper.getBlockState(FEET);
		try {
			f.helper.setBlock(FEET.below(), Blocks.STONE);
			f.helper.setBlock(FEET, Blocks.AIR);
			f.player.setOnGround(true);
			PlayerPower.get(f.player).tick();
			f.require(f.helper.getBlockState(FEET).is(f.active() ? Blocks.TRIPWIRE : Blocks.AIR)
					&& string.getCount() == (f.active() ? 1 : 2), "Rope Trap laid string in the wrong input state");
		}
		finally {
			f.helper.setBlock(FEET, previousFeet);
			f.helper.setBlock(FEET.below(), previousFloor);
		}
	}

	private static void checkDoublePress(Fixture f) {
		HamonData hamon = grantHamon(f.player);
		var water = Fluids.WATER.defaultFluidState();
		f.require(hamon.learnSkill(ModHamonSkills.LIQUID_WALKING.get()) && f.player.canStandOnFluid(water),
				"Liquid Walking setup does not support the player");
		PlayerPower power = PlayerPower.get(f.player);
		hamon.setDoubleShiftPress(f.player);
		f.require(f.player.canStandOnFluid(water) != f.active(), "The double press stopped Liquid Walking in the wrong state");
		if (!f.active()) {
			power.tick();
			f.require(hamon.getDoubleShiftPress(), "Sneak changed the pending double press with an explicit release report");
			InputState.REPORTED_HELD.apply(f.player);
			power.tick();
			f.require(!f.player.canStandOnFluid(water), "The reported hold did not stop Liquid Walking");
		}
		if (f.input == InputState.UNREPORTED_SNEAK) {
			f.player.setShiftKeyDown(false);
		}
		else {
			InputState.REPORTED_RELEASED.apply(f.player);
		}
		power.tick();
		f.require(!hamon.getDoubleShiftPress() && f.player.canStandOnFluid(water),
				"Releasing Variation did not clear the double press and restore Liquid Walking");
	}

	private static void checkDebugDummy(Fixture f) {
		PowerUserMobEntity dummy = f.helper.spawn(ModEntityTypes.CHARACTER.get(), new Vec3(2.5D, 2.0D, 3.5D));
		try {
			dummy.setDummyFlag(MobSpawnType.COMMAND);
			StandPower power = PowerClass.STAND.attachGet(dummy);
			power.setStand(ModStands.THE_WORLD.get());
			f.require(power.hasPower() && !power.isSummoned(), "Dummy did not start with a recalled Stand");
			dummy.interact(f.player, MAIN_HAND);
			f.require(power.isSummoned() != f.active(), "The dummy toggled its Stand in the wrong input state");
		}
		finally {
			StandPower power = StandPower.get(dummy);
			if (power != null && power.isSummoned()) {
				power.getPowerType().forceUnsummon(dummy, power);
			}
			dummy.discard();
		}
	}

	private static void checkCharacterTestItem(Fixture f) {
		ItemStack item = new ItemStack(ModItems.CHARACTER_TEST.get());
		f.player.setItemInHand(MAIN_HAND, item);
		Vec3 spawnPos = f.player.position();
		AABB area = f.player.getBoundingBox().inflate(1);
		var before = f.level().getEntitiesOfClass(PowerUserMobEntity.class, area);
		try {
			item.use(f.level(), f.player, MAIN_HAND);
			int spawned = f.level().getEntitiesOfClass(PowerUserMobEntity.class, area,
					entity -> entity.position().equals(spawnPos) && !before.contains(entity)).size();
			f.require(spawned == (f.active() ? 1 : 0), "The Character Test item spawned a character in the wrong input state");
		}
		finally {
			f.level().getEntitiesOfClass(PowerUserMobEntity.class, area, entity -> !before.contains(entity)).forEach(Entity::discard);
		}
	}

	private static HamonData grantHamon(Player player) {
		PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.HAMON.get());
		HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
		hamon.setBreathStability(hamon.getMaxBreathStability());
		hamon.setEnergy(hamon.getMaxEnergy());
		return hamon;
	}

	private enum InputState {
		REPORTED_HELD(false, true, true),
		REPORTED_RELEASED(true, false, false),
		UNREPORTED_SNEAK(true, null, true);

		private final boolean sneak;
		private final Boolean report;
		private final boolean active;

		InputState(boolean sneak, Boolean report, boolean active) {
			this.sneak = sneak;
			this.report = report;
			this.active = active;
		}

		void apply(Player player) {
			player.setShiftKeyDown(sneak);
			if (report != null) {
				StandManualInput.setServerVariationKey(player, report);
			}
		}
	}

	private record Fixture(GameTestHelper helper, Player player, InputState input) {
		ServerLevel level() {
			return helper.getLevel();
		}

		boolean active() {
			return input.active;
		}

		void require(boolean condition, String message) {
			helper.assertTrue(condition, input + ": " + message);
		}

		<T extends Projectile> List<T> projectiles(Class<T> type) {
			return level().getEntitiesOfClass(type, player.getBoundingBox().inflate(6), projectile -> projectile.getOwner() == player);
		}
	}
}
