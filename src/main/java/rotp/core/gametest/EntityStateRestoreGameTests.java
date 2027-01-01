package rotp.core.gametest;

import java.util.UUID;

import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.stand.StandPowerTransitions;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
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

	private EntityStateRestoreGameTests() {}

	/** What a power or a form adds to the most health is saved with the player, and a load only adds to what lies on them. */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_state_restore_modifiers")
	public static void aPlayerPutBackHasTheSavedModifiersOfThatMoment(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5D, 2.0D, 1.5D);
		player.setHealth(18.0F);
		EntityStateRestore.Snapshot human = EntityStateRestore.capture(player);

		NativeGiftsGameTests.becomePillarMan(player);
		player.getAttribute(Attributes.ARMOR).addPermanentModifier(
				new AttributeModifier(OTHER_MODS_ARMOR, 5.0D, AttributeModifier.Operation.ADD_VALUE));
		player.setHealth(75.0F);
		EntityStateRestore.Snapshot pillarMan = EntityStateRestore.capture(player);

		EntityStateRestore.restore(player, human, ProofItems.STAY);
		check(helper, "put back to the human", player, 18.0F, 20.0F, 0.0D);
		player.doTick();
		helper.assertTrue(player.getMaxHealth() == 20.0F, "a tick later the human has " + player.getMaxHealth() + " health at most");

		EntityStateRestore.restore(player, pillarMan, ProofItems.GO_BACK);
		check(helper, "the step taken back", player, 75.0F, 80.0F, 5.0D);
		player.doTick();
		helper.assertTrue(player.getMaxHealth() == 80.0F && player.getHealth() >= 75.0F,
				"a tick later the Pillar Man has " + player.getHealth() + " of " + player.getMaxHealth());

		EntityStateRestore.restore(player, human);
		check(helper, "put back to the human once more", player, 18.0F, 20.0F, 0.0D);
		helper.succeed();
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
