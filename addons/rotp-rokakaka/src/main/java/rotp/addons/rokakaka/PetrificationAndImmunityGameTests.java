package rotp.addons.rokakaka;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PetrificationAndImmunityGameTests {
    private PetrificationAndImmunityGameTests() {}

    private static void close(GameTestHelper helper, double value, double expected, String name) {
        helper.assertTrue(Math.abs(value - expected) < 1.0E-6, name + " expected " + expected + ", got " + value);
    }

    @GameTest(template = "empty")
    public static void stage2OffhandBlocked(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            player.setMainArm(HumanoidArm.RIGHT);
            var state = RokakakaState.get(player);
            double attack = player.getAttributeValue(Attributes.ATTACK_SPEED);
            double mining = player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED);
            state.zoneSeverities[0] = 2;
            state.zoneSeverities[1] = 1;
            Penalties.apply(player);
            close(helper, player.getAttributeValue(Attributes.ATTACK_SPEED), attack * 0.8, "Cracked arm attack speed");
            close(helper, player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED), mining * 0.8, "Cracked arm mining");
            helper.assertTrue(LivingHandUseBlockers.isBlocked(player, InteractionHand.OFF_HAND)
                    && !LivingHandUseBlockers.isBlocked(player, InteractionHand.MAIN_HAND), "Wrong physical hand blocked");
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.APPLE));
            var click = new PlayerInteractEvent.RightClickItem(player, InteractionHand.OFF_HAND);
            NeoForge.EVENT_BUS.post(click);
            helper.assertTrue(click.isCanceled(), "Vanilla offhand click escaped the blockade");
            player.startUsingItem(InteractionHand.OFF_HAND);
            helper.assertTrue(!player.isUsingItem(), "Direct offhand use bypassed the blockade");
            player.setMainArm(HumanoidArm.LEFT);
            player.onlineTick();
            close(helper, player.getAttributeValue(Attributes.ATTACK_SPEED), attack * 0.6, "Switched arm attack speed");
            close(helper, player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED), mining * 0.6, "Switched arm mining");
            player.startUsingItem(InteractionHand.OFF_HAND);
            helper.assertTrue(!LivingHandUseBlockers.isBlocked(player, InteractionHand.OFF_HAND)
                    && player.getUseItemRemainingTicks() == 48, "Cracked offhand must take 50% longer");
            player.stopUsingItem();
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            player.startUsingItem(InteractionHand.OFF_HAND);
            // The shield's raise and a bow's draw count from the remaining time, so a longer use never charges.
            helper.assertTrue(player.isUsingItem() && player.getUseItemRemainingTicks() == 72_000,
                    "A cracked offhand shield must keep its use timer: " + player.getUseItemRemainingTicks());
            player.stopUsingItem();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoStage2LegsMultiply(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(player);
            var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
            double base = speed.getValue();
            state.zoneSeverities[2] = state.zoneSeverities[3] = 1;
            Penalties.apply(player);
            close(helper, speed.getValue(), base * 0.81, "Two cracked legs");
            state.zoneSeverities[2] = state.zoneSeverities[3] = 2;
            Penalties.apply(player);
            Penalties.apply(player);
            close(helper, speed.getValue(), base * 0.6724, "Two stone legs");
            state.clearStone();
            Penalties.apply(player);
            close(helper, speed.getValue(), base, "Recovered movement");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sprintJumpGainsNoBoostWithStage2Leg(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            player.setYRot(90);
            player.setSprinting(true);
            Vec3 start = new Vec3(0.32, 0, 0.11);
            player.setDeltaMovement(start);
            player.jumpFromGround();
            close(helper, player.getDeltaMovement().x, start.x - 0.2, "Healthy sprint jump");
            var state = RokakakaState.get(player);
            for (int leg = 2; leg <= 3; ++leg) {
                state.zoneSeverities[leg] = 2;
                player.setDeltaMovement(start);
                player.jumpFromGround();
                var v = player.getDeltaMovement();
                close(helper, v.x, start.x, "Horizontal momentum");
                close(helper, v.z, start.z, "Sideways momentum");
                helper.assertTrue(v.y > 0, "Vertical jump was suppressed");
                state.zoneSeverities[leg] = 0;
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void torsoStoneDrainsAirFaster(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(player);
            var power = PowerClass.STAND.attachGet(player);
            float gain = StandStaminaModifiers.applyToTickGain(power, 100);
            helper.assertTrue(gain > 0, "Stamina fixture has no gain");
            double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            for (byte stage = 1; stage <= 2; ++stage) {
                state.zoneSeverities[5] = stage;
                Penalties.apply(player);
                var drowning = new LivingBreatheEvent(player, false, 3, 0);
                NeoForge.EVENT_BUS.post(drowning);
                helper.assertTrue(drowning.getConsumeAirAmount() == (stage == 2 ? 12 : 6), "Wrong air consumption");
                var breathing = new LivingBreatheEvent(player, true, 1, 4);
                NeoForge.EVENT_BUS.post(breathing);
                helper.assertTrue(breathing.getConsumeAirAmount() == 1, "Breathable air was penalized");
                close(helper, player.getAttributeValue(Attributes.MOVEMENT_SPEED), speed * (stage == 2 ? 0.85 : 0.92),
                        "Lung movement penalty");
                close(helper, StandStaminaModifiers.applyToTickGain(power, 100), gain * (stage == 2 ? 0.85F : 1.0F),
                        "Lung stamina penalty");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void headStoneJittersArrows(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var arrow = new Arrow(helper.getLevel(), player, new ItemStack(Items.ARROW), null);
            Vec3 aim = new Vec3(0, 0, 3);
            arrow.setDeltaMovement(aim);
            var state = RokakakaState.get(player);
            state.zoneSeverities[4] = 1;
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(arrow, helper.getLevel()));
            helper.assertTrue(arrow.getDeltaMovement().equals(aim), "Cracks alone changed aim");
            state.zoneSeverities[4] = 2;
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(arrow, helper.getLevel(), true));
            helper.assertTrue(arrow.getDeltaMovement().equals(aim), "Reloaded arrows must keep their trajectory");
            arrow.getRandom().setSeed(53L);
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(arrow, helper.getLevel()));
            var difference = arrow.getDeltaMovement().subtract(aim);
            double bound = 0.0172275 * aim.length();
            helper.assertTrue(difference.horizontalDistanceSqr() > 0 && Math.abs(difference.x) <= bound
                    && Math.abs(difference.y) <= bound && Math.abs(difference.z) <= bound,
                    "Expected one bounded, speed-scaled deviation");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stutterNeverBlocksRecall(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(player);
            var power = PowerClass.STAND.attachGet(player);
            for (int duration : new int[] {20, 30}) {
                state.neuroPetrification = (byte) (duration == 30 ? 5 : 0);
                state.disease(duration == 20 ? 2 : 0);
                state.rockDiseaseOnlineTicks = state.onlineTicks = 1799;
                helper.assertTrue(!StandSummonCommandBlockers.isRefused(player, power, true), "Early stutter");
                for (int i = 0; i <= duration; ++i) {
                    player.onlineTick();
                    helper.assertTrue(!StandSummonCommandBlockers.isRefused(player, power, false), "Stutter blocked recall");
                    helper.assertTrue(StandSummonCommandBlockers.isRefused(player, power, true) == (i < duration),
                            "Wrong stutter duration at tick " + i);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlineTimersAdvanceOnlyOnPlayerTicks(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(player);
            double movement = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double attack = player.getAttributeValue(Attributes.ATTACK_SPEED);
            state.disease(2);
            state.rockDiseaseOnlineTicks = Penalties.ticksPerStage.get() - 1;
            state.tempLimbZone = 3;
            state.tempLimbRemainingOnlineTicks = 1;
            state.neuroPetrification = 4;
            state.onlineTicks = 1799;
            var saved = state.save();
            state.load(saved);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(player));
            helper.assertTrue(saved.equals(state.save()), "Ticked a player twice or lost elapsed time on reload");
            player.onlineTick();
            helper.assertTrue(state.rockDiseaseStage == 3 && state.rockDiseaseOnlineTicks == 0
                    && state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0,
                    "Online disease and temporary limb clocks did not cross their boundaries");
            helper.assertTrue(state.effective(4) == 1 && player.hasEffect(MobEffects.CONFUSION)
                    && player.getEffect(MobEffects.CONFUSION).getDuration() == 40, "Missing periodic nausea");
            close(helper, player.getAttributeValue(Attributes.MOVEMENT_SPEED), movement * 0.8, "Disease movement");
            close(helper, player.getAttributeValue(Attributes.ATTACK_SPEED), attack * 0.8, "Disease attack");
        }
        helper.succeed();
    }

    // Vanilla melee mobs ignore ATTACK_SPEED. Their own cooldown takes the arm penalty: 20 ticks, x1.25, x1/0.6.
    @GameTest(template = "empty")
    public static void stoneArmsSlowAMobsMeleeCooldown(GameTestHelper helper) {
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        try {
            var goal = new net.minecraft.world.entity.ai.goal.MeleeAttackGoal(zombie, 1.0, false) {
                int reset() {
                    resetAttackCooldown();
                    return getTicksUntilNextAttack();
                }
            };
            helper.assertTrue(goal.reset() == 20, "An unhurt zombie's cooldown changed");
            var state = RokakakaState.get(zombie);
            state.zoneSeverities[1] = 1;
            helper.assertTrue(goal.reset() == 25, "A cracked arm did not slow the zombie's attacks");
            state.zoneSeverities[0] = 2;
            helper.assertTrue(goal.reset() == 34, "A stone arm did not slow the zombie's attacks");
        } finally {
            zombie.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aMobsTemporaryLimbExpires(GameTestHelper helper) {
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 1);
        try {
            var state = RokakakaState.get(pig);
            state.tempLimbZone = 2;
            state.tempLimbRemainingOnlineTicks = 2;
            double speed = pig.getAttributeValue(Attributes.MOVEMENT_SPEED);
            Penalties.apply(pig);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(pig));
            helper.assertTrue(state.tempLimbZone == 2 && state.tempLimbRemainingOnlineTicks == 1 && state.effective(2) == 1
                    && pig.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed, "The temporary limb ended early");
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(pig));
            helper.assertTrue(state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0 && state.effective(2) == 0
                            && pig.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed,
                    "A mob's temporary limb never expired");
        } finally {
            pig.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void heartPausesAtRestAndTerminalDiseaseCanSpareOneHp(GameTestHelper helper) {
        boolean setting = Penalties.lethal.get();
        try (var player = new PenaltyTestPlayer(helper)) {
            player.allowDamage();
            var state = RokakakaState.get(player);
            state.zoneSeverities[6] = 1;
            Penalties.apply(player);
            state.heartTicks = 59;
            float hp = player.getHealth();
            player.onlineTick();
            helper.assertTrue(player.getHealth() == hp && state.heartTicks == 59, "Standing still advanced a cracked heart");
            player.setPos(player.position().add(0.3, 0, 0));
            player.onlineTick();
            helper.assertTrue(player.getHealth() == hp - 1 && state.heartTicks == 0, "Moving did not resume the pulse");
            player.invulnerableTime = 0;
            state.zoneSeverities[6] = 2;
            state.heartTicks = 19;
            player.onlineTick();
            helper.assertTrue(player.getHealth() == hp - 2, "Stone heart spared a stationary player");
            state.clearStone();
            state.disease(4);
            Penalties.lethal.set(false);
            player.invulnerableTime = 0;
            player.setHealth(1.5F);
            state.rockDiseaseOnlineTicks = 38;
            player.onlineTick();
            helper.assertTrue(player.getHealth() == 1.5F, "Disease pulse came early");
            player.onlineTick();
            helper.assertTrue(player.getHealth() == 1.0F, "Nonlethal damage did not preserve one HP");
            player.invulnerableTime = 0;
            state.rockDiseaseOnlineTicks = 79;
            player.onlineTick();
            helper.assertTrue(player.isAlive() && player.getHealth() == 1.0F, "Repeated pulse killed the patient");

            // a body of half the size loses twice the health to the same damage
            player.getAttribute(Attributes.SCALE).setBaseValue(0.5);
            player.setHealth(1.5F);
            player.invulnerableTime = 0;
            state.rockDiseaseOnlineTicks = 119;
            player.onlineTick();
            helper.assertTrue(player.isAlive() && player.getHealth() == 1.0F,
                    "The pulse left a small patient " + player.getHealth() + " health");
        } finally {
            Penalties.lethal.set(setting);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mobStoneRebuildsOnLoad(GameTestHelper helper) {
        var mob = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(mob != null, "Zombie unavailable");
        var state = RokakakaState.get(mob);
        double damage = mob.getAttributeValue(Attributes.ATTACK_DAMAGE);
        double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.6);
        state.zoneSeverities[1] = state.zoneSeverities[4] = state.zoneSeverities[5] = state.zoneSeverities[6] = 2;
        NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(mob, helper.getLevel(), true));
        close(helper, mob.getAttributeValue(Attributes.ATTACK_DAMAGE), damage * 0.7, "Mob attack damage");
        close(helper, mob.getAttributeValue(Attributes.FOLLOW_RANGE), range * 0.6, "Mob follow range");
        close(helper, mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.3, "Mob knockback resistance");
        helper.assertTrue(mob.getActiveEffects().isEmpty(), "Mob stone leaked into potion effects");
        float hp = mob.getHealth();
        state.heartTicks = 19;
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(mob));
        helper.assertTrue(mob.getHealth() == hp - 1, "Mob heart damage missing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void milkAndDetoxLeaveDiseaseIntact(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(player);
            state.zoneSeverities[2] = 2;
            state.neuroPetrification = 3;
            state.disease(3);
            state.rockDiseaseOnlineTicks = 172;
            Penalties.apply(player);
            var before = state.save();
            helper.assertTrue(player.getActiveEffects().isEmpty(), "Stone became a curable effect");
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 40));
            player.finishDrink(Items.MILK_BUCKET);
            helper.assertTrue(!player.hasEffect(MobEffects.CONFUSION) && before.equals(state.save()), "Milk changed stone");
            player.addEffect(new MobEffectInstance(MobEffects.POISON, 40));
            player.finishDrink(Items.HONEY_BOTTLE);
            helper.assertTrue(!player.hasEffect(MobEffects.POISON) && before.equals(state.save()), "Honey changed stone");
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120));
            detox(player);
            helper.assertTrue(!player.hasEffect(MobEffects.WEAKNESS) && before.equals(state.save()), "DETOX changed stone");
            Exchange.original(player);
            helper.assertTrue(state.zoneSeverities[2] == 2 && state.neuroPetrification == 3
                    && state.rockDiseaseStage == 3 && state.rockDiseaseOnlineTicks == 172, "Original cured old stone");
        }
        helper.succeed();
    }

    private static void detox(PenaltyTestPlayer player) {
        var dishId = ResourceLocation.parse("rotp_pj:pearl_jam_dish");
        if (!BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(dishId)) {
            // The standalone suite has no Pearl Jam. Exercise its harmful-effect removal boundary here.
            player.getActiveEffects().stream().filter(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
                    .map(MobEffectInstance::getEffect).toList().forEach(player::removeEffect);
            return;
        }
        var dish = new CompoundTag();
        dish.putUUID("chef", player.getUUID());
        dish.putUUID("consumer", player.getUUID());
        dish.putString("kind", "injected");
        dish.putString("treatment", "detox");
        dish.putInt("potency", 3);
        var components = new CompoundTag();
        components.put(dishId.toString(), dish);
        var stack = new CompoundTag();
        stack.putString("id", "minecraft:apple");
        stack.putInt("count", 1);
        stack.put("components", components);
        var meal = ItemStack.parse(player.registryAccess(), stack).orElseThrow();
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, meal, 0, ItemStack.EMPTY));
    }

    @GameTest(template = "empty")
    public static void singleTransferMovesDiseaseOnce(GameTestHelper helper) {
        try (var player = new PenaltyTestPlayer(helper)) {
            var first = EntityType.COW.create(helper.getLevel());
            var second = EntityType.COW.create(helper.getLevel());
            helper.assertTrue(first != null && second != null, "Cows unavailable");
            first.setPos(player.position());
            second.setPos(player.position());
            first.getAttribute(Attributes.MAX_HEALTH).setBaseValue(50);
            second.getAttribute(Attributes.MAX_HEALTH).setBaseValue(50);
            first.setHealth(50);
            second.setHealth(50);
            var state = RokakakaState.get(player);
            state.disease(2);
            helper.assertTrue(Exchange.transfer(player, first) && Exchange.transfer(player, second), "Transfer refused");
            helper.assertTrue(state.rockDiseaseStage == 0 && RokakakaState.get(first).rockDiseaseStage == 2
                    && RokakakaState.get(second).rockDiseaseStage == 0, "Disease was lost or copied a second time");
        }
        helper.succeed();
    }
}
