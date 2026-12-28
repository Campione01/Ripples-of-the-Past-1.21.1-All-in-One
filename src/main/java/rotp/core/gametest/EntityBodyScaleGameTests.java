package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonUtil;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.HamonMasterEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.mixin.entity_like_player.npc.LivingEntityAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class EntityBodyScaleGameTests {
	private EntityBodyScaleGameTests() {}

	@GameTest(template = "empty")
	public static void bodyScaleKeepsEquipmentBonusesAndCurrentHealthFraction(GameTestHelper helper) {
		Player user = player(helper);
		try {
			// Exercise vanilla's equipment pass with the three operations an accessory can contribute.
			ItemStack ring = new ItemStack(Items.GOLD_NUGGET);
			ItemAttributeModifiers bonuses = ItemAttributeModifiers.builder()
					.add(Attributes.MAX_HEALTH, new AttributeModifier(JojoMod.resLoc("test_ring"), 10, Operation.ADD_VALUE),
							EquipmentSlotGroup.OFFHAND)
					.add(Attributes.MAX_HEALTH, new AttributeModifier(JojoMod.resLoc("test_charm"), 0.2, Operation.ADD_MULTIPLIED_BASE),
							EquipmentSlotGroup.OFFHAND)
					.build();
			ring.set(DataComponents.ATTRIBUTE_MODIFIERS, bonuses);
			user.setItemSlot(EquipmentSlot.OFFHAND, ring);
			user.detectEquipmentUpdates();
			check(helper, user.getMaxHealth(), 36, "Full size with ring and charm");
			user.setHealth(27);

			user.getAttribute(Attributes.SCALE).setBaseValue(0.5);
			NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(user));
			check(helper, user.getMaxHealth(), 24, "Half size with ring and charm");
			check(helper, user.getHealth(), 18, "Shrinking keeps three quarters of the new maximum");
			check(helper, user.getAttributeBaseValue(Attributes.MAX_HEALTH), 20, "Saved health base");
			user.setHealth(12);
			EntityBodyScaleApplier.tickLiving(user);
			check(helper, user.getHealth(), 12, "Stable size keeps damage taken after shrinking");
			resize(user, 1);
			check(helper, user.getMaxHealth(), 36, "Restored maximum with equipment");
			check(helper, user.getHealth(), 18, "Restoration uses the current half-full health bar");

			ring.set(DataComponents.ATTRIBUTE_MODIFIERS, bonuses.withModifierAdded(Attributes.MAX_HEALTH,
					new AttributeModifier(JojoMod.resLoc("test_relic"), 0.5, Operation.ADD_MULTIPLIED_TOTAL),
					EquipmentSlotGroup.OFFHAND));
			user.detectEquipmentUpdates();
			check(helper, user.getMaxHealth(), 54, "All three equipment operations at full size");
			resize(user, 0.5);
			check(helper, user.getMaxHealth(), 36, "All three equipment operations on the reduced base");
			user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
			EntityBodyScaleApplier.tickLiving(user);
			check(helper, user.getMaxHealth(), 45, "Recalculation after a base change at constant size");
			resize(user, 1);
			check(helper, user.getMaxHealth(), 72, "Restoration preserves the new base and all equipment");
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	// what the player's own view takes for a blow, by vanilla's rule for the health packet
	@GameTest(template = "empty")
	public static void shrinkingShowsTheUserNoBlowButARealOne(GameTestHelper helper) {
		ShownHealth view = new ShownHealth();
		ServerPlayer user = LeapJumpFlagGameTests.player(helper, "ShrinkingUser", new BlockPos(2, 2, 2), view);
		view.player = user;
		try {
			user.getFoodData().setFoodLevel(10);
			serverTick(user, 1);
			check(helper, view.health, 20, "Health the view starts with");
			serverTick(user, 2);
			helper.assertTrue(user.getMaxHealth() > 20, "Setup: the grown body has no more health");
			view.expect(helper, 0, "Growing");

			realBlow(helper, user, 3);
			serverTick(user, 2);
			view.expect(helper, 3, "An ordinary blow");

			for (double size : new double[] { 1.9, 1.6, 1.3 }) {
				float health = user.getHealth();
				serverTick(user, size);
				helper.assertTrue(user.getHealth() < health, "Setup: health did not fall at size " + size);
				view.expect(helper, 0, "Shrinking to " + size);
			}

			float max = user.getMaxHealth();
			realBlow(helper, user, 2);
			serverTick(user, 1);
			view.expect(helper, 2 * user.getMaxHealth() / max, "A blow just before the body shrinks");

			user.getAttribute(Attributes.SCALE).setBaseValue(0.8);
			NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(user));
			realBlow(helper, user, 2);
			user.doTick();
			view.expect(helper, 2, "A blow just after the body has shrunk");
			serverTick(user, 0.6);
			view.expect(helper, 0, "Shrinking on after the blows");

			var maximum = user.getAttribute(Attributes.MAX_HEALTH);
			maximum.addTransientModifier(new AttributeModifier(JojoMod.resLoc("test_charm"), 10, Operation.ADD_VALUE));
			serverTick(user, 0.6);
			view.expect(helper, 0, "A charm put on");
			float charmed = user.getHealth();
			maximum.removeModifier(JojoMod.resLoc("test_charm"));
			serverTick(user, 0.6);
			helper.assertTrue(user.getHealth() < charmed, "Setup: health did not fall with the charm");
			view.expect(helper, charmed - user.getHealth(), "A charm taken off, as vanilla shows it");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void bodyScaleKeepsSwordSpeedUsableAndMovementUntouched(GameTestHelper helper) {
		Player user = player(helper);
		try {
			user.getAttribute(Attributes.ARMOR).setBaseValue(4);
			user.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(2);
			user.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.5);
			user.getAttribute(Attributes.ATTACK_KNOCKBACK).setBaseValue(2);
			user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
			user.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
			user.detectEquipmentUpdates();
			double movement = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			check(helper, user.getAttributeValue(Attributes.ATTACK_SPEED), 1.6, "Equipped sword speed");
			resize(user, 0.15);
			check(helper, user.getAttributeValue(Attributes.ATTACK_SPEED), 0.8, "Speed floor after sword penalty");
			check(helper, user.getAttributeValue(Attributes.MOVEMENT_SPEED), movement, "Walking speed when small");
			check(helper, user.getAttributeValue(Attributes.ATTACK_DAMAGE), 7.2, "Sword plus reduced attack base");
			check(helper, user.getAttributeValue(Attributes.ARMOR), 8.8, "Chestplate plus natural armor");
			check(helper, user.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 3.4, "Chestplate plus natural toughness");
			check(helper, user.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.2, "Chestplate plus natural resistance");
			check(helper, user.getAttributeValue(Attributes.ATTACK_KNOCKBACK), 0.4, "Attack knockback");
			check(helper, user.getAttributeValue(Attributes.BLOCK_BREAK_SPEED), 1, "Mining rank applies only in BreakSpeed");

			resize(user, 0.75);
			check(helper, user.getAttributeValue(Attributes.ATTACK_SPEED), 1.2, "Sword speed above the floor");
			resize(user, 1.6);
			check(helper, user.getAttributeValue(Attributes.ATTACK_SPEED), 2.56, "Enlarged sword speed");
			check(helper, user.getAttributeValue(Attributes.MOVEMENT_SPEED), movement, "Walking speed when large");
			resize(user, 1);
			check(helper, user.getAttributeValue(Attributes.ATTACK_SPEED), 1.6, "Restored sword speed");
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void bodyScaleSeparatesOrdinaryMomentumAndVoidDamage(GameTestHelper helper) {
		Player user = player(helper);
		try {
			var sources = user.damageSources();
			DamageSource bite = sources.mobAttack(new Zombie(helper.getLevel()));
			DamageSource blast = sources.explosion(null, null);
			// Compare against the same player's losses so difficulty scaling applies equally to both hits.
			float normalHit = loss(helper, user, bite, 2);
			float normalBlast = loss(helper, user, blast, 2);
			resize(user, 0.5);
			check(helper, loss(helper, user, bite, 2), normalHit * 2, "Half-size zombie hit");
			check(helper, loss(helper, user, sources.fall(), 2), 1, "Half-size fall");
			check(helper, loss(helper, user, blast, 2), normalBlast * 0.5, "Half-size explosion");
			check(helper, loss(helper, user, sources.flyIntoWall(), 2), 1, "Half-size wall impact");
			check(helper, loss(helper, user, sources.cramming(), 2), 1, "Half-size cramming");
			check(helper, loss(helper, user, sources.fellOutOfWorld(), 2), 2, "Void bypass");
			resize(user, 0.15);
			check(helper, loss(helper, user, sources.generic(), 0.5F), 2.5, "Fivefold incoming damage cap");
			check(helper, loss(helper, user, sources.fall(), 2), 0.4, "Momentum damage floor");
			resize(user, 1.6);
			check(helper, loss(helper, user, bite, 2), normalHit, "Enlargement gives no ordinary resistance by default");
			check(helper, loss(helper, user, sources.fall(), 2), 3.2, "Enlarged fall");
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	// the arrow leaves 1 health to who pierces themself, its virus does not kill while it has levels to take
	@GameTest(template = "empty")
	public static void smallBodySurvivesTheStandArrow(GameTestHelper helper) {
		for (double size : new double[] { 1, 0.5 }) {
			Player user = player(helper);
			try {
				StandPower power = PowerClass.STAND.attachGet(user);
				resize(user, size);
				user.setHealth(2);
				user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.STAND_ARROW.get()));
				helper.assertTrue(user.getMainHandItem().use(helper.getLevel(), user, InteractionHand.MAIN_HAND).getResult().consumesAction()
						&& user.hasEffect(ModStatusEffects.STAND_VIRUS), "The arrow did not infect its user at size " + size);
				check(helper, user.getHealth(), 1, "Health of size " + size + " after the arrow");

				user.setHealth(user.getMaxHealth());
				user.experienceLevel = 200;
				for (int tick = 0; tick < 1000 && user.isAlive() && !power.hasPower(); tick++) {
					user.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
				}
				helper.assertTrue(user.isAlive() && power.hasPower(), "The virus at size " + size + " left the user " + user.getHealth()
						+ " health and " + user.experienceLevel + " of 200 levels, with a Stand: " + power.hasPower());
			}
			finally {
				GameTestPlayers.discardAfterFailedSetup(user);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallLearnerSurvivesZeppelisForcedBreath(GameTestHelper helper) {
		for (boolean heavy : new boolean[] { false, true }) {
			// the learner's first draw decides between the light blow and the rare heavy one
			long seed = 0;
			while (RandomSource.create(seed).nextFloat() <= 0.01F != heavy) seed++;
			Player learner = player(helper);
			HamonMasterEntity teacher = ModEntityTypes.HAMON_MASTER.get().create(helper.getLevel());
			try {
				teacher.moveTo(learner.position());
				teacher.addMasterHamon();
				HamonData hamon = PlayerPower.getPowerData(teacher, ModPlayerPowers.HAMON).orElseThrow();
				helper.assertTrue(hamon.pickHamonTechnique(teacher, ModHamonSkills.CHARACTER_ZEPPELI.get()), "The teacher is not Zeppeli");
				resize(learner, 0.5);
				learner.setHealth(heavy ? learner.getMaxHealth() : 0.15F);
				learner.getRandom().setSeed(seed);
				HamonUtil.interactWithHamonTeacher(helper.getLevel(), learner, teacher, hamon);
				helper.assertTrue(learner.getAirSupply() == 0 == heavy, "Setup: not the blow the test is about, heavy " + heavy);
				helper.assertTrue(learner.isAlive() && learner.getHealth() < 0.001F,
						"The forced breath, heavy " + heavy + ", left a small learner " + learner.getHealth() + " health");
			}
			finally {
				learner.discard();
				teacher.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void bodyScaleAppliesLinkedDamageOnceOnTheUser(GameTestHelper helper) {
		Player user = player(helper);
		try {
			resize(user, 0.5);
			StandPower power = grantStand(helper, user);
			helper.assertTrue(power.getPowerType().summon(user, power), "Could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == user && stand.requiresUser(), "Missing health link");
			stand.summonLockTicks = 0;
			check(helper, stand.getScale(), 0.5, "Linked Stand scale");
			// An attackerless source keeps guard and physical resistance out of the transfer.
			linkedHit(helper, stand, user, DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK), 4);
			linkedHit(helper, stand, user, DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_EXPLOSION), 1);
			linkedHit(helper, stand, user, user.damageSources().fellOutOfWorld(), 2);
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void onlyPoweredBabiesReceiveJuvenileBodyStats(GameTestHelper helper) {
		Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, 2, 2, 2);
		try {
			zombie.setBaby(true);
			pig.setBaby(true);
			double babySpeed = zombie.getAttributeValue(Attributes.MOVEMENT_SPEED);
			EntityBodyScaleApplier.tickLiving(zombie);
			EntityBodyScaleApplier.tickLiving(pig);
			check(helper, zombie.getMaxHealth(), 20, "Ordinary baby zombie health");
			check(helper, zombie.getAttributeValue(Attributes.ATTACK_DAMAGE), 3, "Ordinary baby zombie attack");
			check(helper, pig.getMaxHealth(), 10, "Ordinary piglet health");
			check(helper, loss(helper, pig, pig.damageSources().generic(), 0.7F), 0.7, "Ordinary piglet damage");

			grantStand(helper, zombie);
			var hamon = PowerClass.PLAYER_POWER.attachGet(pig);
			hamon.setPowerType(ModPlayerPowers.HAMON.get());
			EntityBodyScaleApplier.tickLiving(zombie);
			EntityBodyScaleApplier.tickLiving(pig);
			check(helper, zombie.getMaxHealth(), 7, "Baby Stand user health without summoning");
			check(helper, zombie.getAttributeValue(Attributes.ATTACK_DAMAGE), 1.05, "Baby Stand user attack");
			check(helper, zombie.getAttributeValue(Attributes.MOVEMENT_SPEED), babySpeed, "Vanilla baby speed bonus");
			check(helper, pig.getMaxHealth(), 3.5, "Hamon piglet health without a Stand");
			check(helper, loss(helper, pig, pig.damageSources().generic(), 0.7F), 2, "Hamon piglet damage");

			zombie.setBaby(false);
			hamon.setPowerType(null);
			EntityBodyScaleApplier.tickLiving(zombie);
			EntityBodyScaleApplier.tickLiving(pig);
			check(helper, zombie.getMaxHealth(), 20, "Grown Stand user health");
			check(helper, pig.getMaxHealth(), 10, "Piglet health after losing Hamon");
		}
		finally {
			zombie.discard();
			pig.discard();
		}
		helper.succeed();
	}

	private static Player player(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		user.moveTo(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the survival player");
		return user;
	}

	private static void resize(LivingEntity user, double scale) {
		user.getAttribute(Attributes.SCALE).setBaseValue(scale);
		EntityBodyScaleApplier.tickLiving(user);
	}

	// the order of a server tick: the bodies of the level first, then the player's connection
	private static void serverTick(ServerPlayer user, double scale) {
		user.getAttribute(Attributes.SCALE).setBaseValue(scale);
		NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(user));
		user.doTick();
	}

	private static void realBlow(GameTestHelper helper, ServerPlayer user, float amount) {
		user.invulnerableTime = 0;
		helper.assertTrue(user.hurt(user.damageSources().fellOutOfWorld(), amount), "Rejected blow of " + amount);
	}

	/** The health a client shows for its own player, with every fall LocalPlayer.hurtTo would take for a blow. */
	private static final class ShownHealth implements Consumer<Packet<?>> {
		ServerPlayer player;
		float health = Float.NaN;
		final List<Float> blows = new ArrayList<>();

		@Override
		public void accept(Packet<?> packet) {
			if (packet instanceof ClientboundSetHealthPacket told) {
				if (health > told.getHealth()) blows.add(health - told.getHealth());
				health = told.getHealth();
			}
			else if (packet instanceof ClientboundSetEntityDataPacket data && player != null && data.id() == player.getId()) {
				for (var value : data.packedItems()) {
					if (value.id() == LivingEntityAccessor.jojo_ripples$healthData().id()) health = (Float) value.value();
				}
			}
		}

		void expect(GameTestHelper helper, float blow, String label) {
			helper.assertTrue(blows.size() == (blow > 0 ? 1 : 0), label + " showed the blows " + blows);
			if (blow > 0) check(helper, blows.get(0), blow, label);
			check(helper, health, player.getHealth(), label + ", health in the view");
			blows.clear();
		}
	}

	private static StandPower grantStand(GameTestHelper helper, LivingEntity user) {
		StandPower power = PowerClass.STAND.attachGet(user);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
				== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
		return power;
	}

	private static float loss(GameTestHelper helper, LivingEntity user, DamageSource source, float amount) {
		user.setHealth(user.getMaxHealth());
		user.invulnerableTime = 0;
		float before = user.getHealth();
		helper.assertTrue(user.hurt(source, amount), "Rejected hit from " + source);
		return before - user.getHealth();
	}

	private static void linkedHit(GameTestHelper helper, StandEntity stand, Player user, DamageSource source, float expected) {
		stand.invulnerableTime = 0;
		float before = user.getHealth();
		float standHealth = stand.getHealth();
		helper.assertTrue(stand.hurt(source, 2), "Rejected linked hit from " + source);
		check(helper, standHealth - stand.getHealth(), 2, "Unscaled Stand hit from " + source);
		check(helper, before - user.getHealth(), expected, "Transferred hit from " + source);
	}

	private static void check(GameTestHelper helper, double actual, double expected, String label) {
		helper.assertTrue(Math.abs(actual - expected) < 0.001, label + " expected " + expected + ", got " + actual);
	}
}
