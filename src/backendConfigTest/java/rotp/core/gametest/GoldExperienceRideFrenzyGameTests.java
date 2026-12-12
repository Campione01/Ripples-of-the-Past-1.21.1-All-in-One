package rotp.core.gametest;

import java.util.List;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.subsystems.creature.CommanderState;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_backend_config")
@PrefixGameTestTemplate(false)
public final class GoldExperienceRideFrenzyGameTests {
    private static final String BATCH = "gold_experience_ride_frenzy";

    private GoldExperienceRideFrenzyGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void rideRejectsMountsThatGainNoRidingAbility(GameTestHelper helper) {
        var scene = CreatureScene.open(helper, 401);
        var owner = scene.player("RideCostOwner", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        owner.getAbilities().instabuild = false;
        power.setStamina(power.getMaxStamina());
        var pig = scene.mob(EntityType.PIG, scene.at(2, 0), false);
        var strider = scene.mob(EntityType.STRIDER, scene.at(4, 0), false);
        var saddledHorse = scene.mob(EntityType.HORSE, scene.at(6, 0), false);
        saddledHorse.setTamed(true);
        saddledHorse.equipSaddle(new ItemStack(Items.SADDLE), null);
        var unchangedMounts = List.of(pig, strider, saddledHorse);
        unchangedMounts.forEach(mount -> scene.lifeform(power, mount));

        var ride = GoldExperienceOrders.RIDE.get();
        float before = power.getStamina();
        helper.assertTrue(!power.isStaminaInfinite() && before > 0, "Ride fee fixture must have finite stamina");
        var result = CreatureOrders.issue(owner, unchangedMounts, ride, OrderParam.NONE);
        helper.assertTrue(!result.isOrdered() && power.getStamina() == before
                        && CommanderState.get(owner).cooldownLeft(ride.id(), scene.level.getGameTime()) == 0
                        && unchangedMounts.stream().noneMatch(mount -> CreatureOrders.has(mount, ride.id())),
                "A no-op Ride spent stamina or started an order or cooldown: " + result + ", "
                        + before + " -> " + power.getStamina());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rideLeavesAnExistingVanillaRiderMounted(GameTestHelper helper) {
        var scene = CreatureScene.open(helper, 402);
        var owner = scene.player("RideGrantOwner", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        var horse = scene.mob(EntityType.HORSE, scene.at(2, 0), false);
        scene.lifeform(power, horse);
        horse.setTamed(true);
        var rider = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        rider.setPos(horse.position());
        scene.onClose(rider::discard);
        horse.mobInteract(rider, InteractionHand.MAIN_HAND);
        helper.assertTrue(rider.getVehicle() == horse && horse.getControllingPassenger() == null,
                "The fixture rider must be seated on an unsaddled horse");

        var ride = GoldExperienceOrders.RIDE.get();
        helper.assertTrue(CreatureOrders.issue(owner, horse, ride, OrderParam.NONE).isOrdered()
                        && horse.getControllingPassenger() == rider,
                "Ride did not lend a working saddle to the occupied horse");
        CreatureOrders.end(horse, ride.id(), OrderEndReason.EXPIRED);
        helper.assertTrue(horse.isTamed() && !horse.isSaddled() && rider.getVehicle() == horse,
                "Ride expiry must take back its saddle and leave the existing vanilla rider mounted");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void legacyRideLeavesTheVanillaSaddleAndRider(GameTestHelper helper) {
        var scene = CreatureScene.open(helper, 403);
        var owner = scene.player("LegacyRideOwner", scene.at(0, 0));
        var pig = scene.mob(EntityType.PIG, scene.at(2, 0), false);
        pig.equipSaddle(new ItemStack(Items.SADDLE), null);
        var rider = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        rider.setPos(pig.position());
        rider.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT_ON_A_STICK));
        scene.onClose(rider::discard);
        pig.mobInteract(rider, InteractionHand.MAIN_HAND);
        helper.assertTrue(pig.getControllingPassenger() == rider, "The fixture rider must control the saddled pig");

        var ride = GoldExperienceOrders.RIDE.get();
        helper.assertTrue(CreatureOrders.impose(pig, ride, OrderParam.NONE, owner.getUUID(),
                GoldExperienceOrders.PROFILE, 20, false, false) != null, "The legacy no-op Ride must be present");
        CreatureOrders.end(pig, ride.id(), OrderEndReason.CANCELLED);
        helper.assertTrue(pig.isSaddled() && pig.getControllingPassenger() == rider,
                "Ending a legacy Ride displaced a vanilla rider");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void frenzyCancellationKeepsEarlierAndLaterBuffs(GameTestHelper helper) {
        var scene = CreatureScene.open(helper, 404);
        var owner = scene.player("FrenzyCancelOwner", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        var wolf = scene.mob(EntityType.WOLF, scene.at(2, 0), false);
        scene.lifeform(power, wolf);
        wolf.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 12, 0));

        var frenzy = GoldExperienceOrders.FRENZY.get();
        helper.assertTrue(CreatureOrders.issue(owner, wolf, frenzy, OrderParam.NONE).isOrdered(),
                "Frenzy fixture was refused");
        helper.assertTrue(wolf.getEffect(MobEffects.DAMAGE_BOOST).getDuration() > 12
                        && wolf.hasEffect(MobEffects.MOVEMENT_SPEED),
                "Frenzy must grant Strength and Speed before it can be cancelled");
        wolf.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 10, 0));
        helper.assertTrue(CreatureOrders.cancel(owner, wolf, frenzy.id()), "Frenzy fixture did not cancel");

        assertEffect(helper, wolf, MobEffects.DAMAGE_BOOST, 12, 0, "Strength present before Frenzy");
        assertEffect(helper, wolf, MobEffects.MOVEMENT_SPEED, 10, 0, "Speed applied during Frenzy");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 30)
    public static void frenzyExpiryKeepsASeparateStrongerBuff(GameTestHelper helper) {
        var scene = CreatureScene.open(helper, 405);
        var owner = scene.player("FrenzyExpiryOwner", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        var wolf = scene.mob(EntityType.WOLF, scene.at(2, 0), false);
        scene.lifeform(power, wolf);

        var frenzy = GoldExperienceOrders.FRENZY.get();
        helper.assertTrue(CreatureOrders.impose(wolf, frenzy, OrderParam.NONE, owner.getUUID(),
                GoldExperienceOrders.PROFILE, 4, false, false) != null, "Frenzy fixture did not begin");
        wolf.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 30, 1));
        helper.runAfterDelay(8, () -> {
            helper.assertFalse(CreatureOrders.has(wolf, frenzy.id()) || wolf.hasEffect(MobEffects.DAMAGE_BOOST),
                    "Frenzy or its own Strength outlasted its timer");
            var speed = wolf.getEffect(MobEffects.MOVEMENT_SPEED);
            helper.assertTrue(speed != null && speed.getAmplifier() == 1 && speed.getDuration() < 30,
                    "Frenzy expiry removed or reset independent Speed II");
            helper.succeed();
        });
    }

    private static void assertEffect(GameTestHelper helper, Mob mob, Holder<MobEffect> type, int duration, int amplifier,
            String description) {
        var effect = mob.getEffect(type);
        helper.assertTrue(effect != null && effect.getDuration() == duration && effect.getAmplifier() == amplifier,
                description + " was lost or changed: " + effect);
    }
}
