package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * EntityStateRestore, the snapshot and restore a rewind or a pull-back puts on a live entity: a Stand user's health,
 * place and effects go back to the snapshot's, the effects it gained since are gone, its UUID stays, and its summoned
 * Stand is still out and its own after the load.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EntityStateRestoreGameTests {

	private static final ResourceLocation OTHER_MODS_ARMOR = JojoMod.resLoc("game_test_saved_armor");
	private static final List<Holder<Attribute>> BODY = List.of(
			Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.MOVEMENT_SPEED, NeoForgeMod.SWIM_SPEED);

	private EntityStateRestoreGameTests() {}

	/** What a power or a form adds to the most health is saved with the player, its strength and speed are not; a load only adds. */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_state_restore_modifiers")
	public static void aPlayerPutBackHasTheSavedModifiersOfThatMoment(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5D, 2.0D, 1.5D);
		player.setHealth(18.0F);
		EntityStateRestore.Snapshot human = EntityStateRestore.capture(player);
		List<Double> humanBody = body(player);

		PowerClass.PLAYER_POWER.attachGet(player).givePower(ModPlayerPowers.HAMON.get());
		PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow().raiseToFull(player);
		NativeGiftsGameTests.becomePillarMan(player);
		List<Double> pillarManBody = body(player);
		for (int i = 0; i < BODY.size(); i++) {
			helper.assertTrue(pillarManBody.get(i) > humanBody.get(i), "fixture: no better " + BODY.get(i).getRegisteredName());
		}
		player.getAttribute(Attributes.ARMOR).addPermanentModifier(
				new AttributeModifier(OTHER_MODS_ARMOR, 5.0D, AttributeModifier.Operation.ADD_VALUE));
		player.setHealth(75.0F);
		EntityStateRestore.Snapshot pillarMan = EntityStateRestore.capture(player);

		EntityStateRestore.restore(player, human, ProofItems.STAY);
		check(helper, "put back to the human", player, 18.0F, 20.0F, 0.0D);
		tick(player);
		helper.assertTrue(player.getMaxHealth() == 20.0F, "a tick later the human has " + player.getMaxHealth() + " health at most");
		helper.assertTrue(body(player).equals(humanBody), "the human put back is " + body(player) + " instead of " + humanBody);

		EntityStateRestore.restore(player, pillarMan, ProofItems.GO_BACK);
		check(helper, "the step taken back", player, 75.0F, 80.0F, 5.0D);
		tick(player);
		helper.assertTrue(player.getMaxHealth() == 80.0F && player.getHealth() >= 75.0F,
				"a tick later the Pillar Man has " + player.getHealth() + " of " + player.getMaxHealth());
		helper.assertTrue(body(player).equals(pillarManBody), "the Pillar Man is " + body(player) + " instead of " + pillarManBody);

		EntityStateRestore.restore(player, human);
		check(helper, "put back to the human once more", player, 18.0F, 20.0F, 0.0D);
		helper.assertTrue(body(player).equals(humanBody), "the human put back once more is " + body(player) + " instead of " + humanBody);
		helper.succeed();
	}

	/** A creature has no attachment for powers until it gets one, so the whole of it goes, not a type out of it. */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_state_restore_modifiers")
	public static void aCreaturePutBackToBeforeItsFirstPowerIsAsStrongAsThen(GameTestHelper helper) {
		Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
		helper.assertTrue(zombie != null, "fixture: could not create the zombie");
		zombie.setNoAi(true);
		zombie.setNoGravity(true);
		zombie.moveTo(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "fixture: could not add the zombie");
		try {
			EntityStateRestore.Snapshot before = EntityStateRestore.capture(zombie);
			double attack = zombie.getAttributeValue(Attributes.ATTACK_DAMAGE);
			double speed = zombie.getAttributeValue(Attributes.MOVEMENT_SPEED);
			List<Runnable> ways = List.of(() -> EntityStateRestore.restore(zombie, before),
					() -> EntityStateRestore.restore(zombie, before, ProofItems.STAY));
			for (int i = 0; i < ways.size(); i++) {
				helper.assertTrue(PlayerPower.get(zombie) == null, "fixture: the zombie holds powers already, way " + i);
				NativeGiftsGameTests.becomePillarMan(zombie);
				helper.assertTrue(zombie.getAttributeValue(Attributes.ATTACK_DAMAGE) > attack
						&& zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) > speed, "fixture: the Pillar Man is no stronger, way " + i);
				ways.get(i).run();
				helper.assertTrue(PlayerPower.get(zombie) == null, "the zombie put back still holds powers, way " + i);
				helper.assertTrue(zombie.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack
						&& zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed, "the zombie put back has "
								+ zombie.getAttributeValue(Attributes.ATTACK_DAMAGE) + " attack and "
								+ zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) + " speed instead of " + attack + " and "
								+ speed + ", way " + i);
			}
		}
		finally {
			zombie.discard();
		}
		helper.succeed();
	}

	/** The level's tick, in which powers tick, and the connection's. */
	private static void tick(ServerPlayer player) {
		player.serverLevel().tickNonPassenger(player);
		player.doTick();
	}

	private static List<Double> body(ServerPlayer player) {
		return BODY.stream().map(player::getAttributeValue).toList();
	}

	private static void check(GameTestHelper helper, String when, ServerPlayer player, float health, float maxHealth, double armor) {
		helper.assertTrue(player.getHealth() == health && player.getMaxHealth() == maxHealth
				&& player.getAttributeValue(Attributes.ARMOR) == armor, when + ": " + player.getHealth() + " of "
						+ player.getMaxHealth() + " health and " + player.getAttributeValue(Attributes.ARMOR) + " armor instead of "
						+ health + " of " + maxHealth + " and " + armor + "; attack " + player.getAttributeValue(Attributes.ATTACK_DAMAGE));
	}

	@GameTest(template = "empty")
	public static void aStandUserIsPutBackAsItWasWithItsStandStillOut(GameTestHelper helper) {
		Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
		helper.assertTrue(zombie != null, "Setup: could not create the zombie");
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		zombie.setNoAi(true);
		zombie.setNoGravity(true);
		zombie.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
		helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Setup: could not add the zombie");
		StandPower power = PowerClass.STAND.attachGet(zombie);
		try {
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED && type.summon(zombie, power), "Setup: could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null, "Setup: the zombie's Stand is missing");
			zombie.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 400, 1));
			UUID uuid = zombie.getUUID();
			float health = zombie.getHealth();
			Vec3 at = zombie.position();
			EntityStateRestore.Snapshot snapshot = EntityStateRestore.capture(zombie);

			zombie.setHealth(health / 4);
			zombie.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400, 2));
			zombie.removeEffect(MobEffects.DAMAGE_RESISTANCE);
			zombie.teleportTo(at.x + 2, at.y, at.z);
			EntityStateRestore.restore(zombie, snapshot);

			helper.assertTrue(zombie.getHealth() == health && zombie.position().distanceToSqr(at) < 1.0E-6
					&& zombie.getUUID().equals(uuid), "The zombie was not put back: health " + zombie.getHealth() + " ("
							+ health + "), at " + zombie.position() + " (" + at + "), UUID kept " + zombie.getUUID().equals(uuid));
			helper.assertTrue(zombie.hasEffect(MobEffects.DAMAGE_RESISTANCE) && !zombie.hasEffect(MobEffects.MOVEMENT_SPEED),
					"The zombie's effects are not the snapshot's: " + zombie.getActiveEffectsMap().keySet());
			StandPower restored = PowerClass.STAND.get(zombie);
			helper.assertTrue(restored != null && restored.isSummoned() && restored.getSummonedStandEntity() == stand
					&& !stand.isRemoved() && stand.getUser() == zombie, "The zombie's Stand is no longer out and its own: power "
							+ restored + ", summoned " + (restored != null ? restored.getSummonedStandEntity() : null));
		}
		finally {
			StandPower now = PowerClass.STAND.get(zombie);
			if (now != null && now.isSummoned() && type != null) {
				type.forceUnsummon(zombie, now);
			}
			zombie.discard();
		}
		helper.succeed();
	}
}
