package rotp.addons.sugarmountain;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandArrowPoolOverrides;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SugarStandGameTests {
    private SugarStandGameTests() {}

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void discSummonsOnlyThePhenomenon(GameTestHelper helper) {
        StandType stand = SugarStand.TYPE.get();
        StandInstance disc = StandDiscItem.getStandInstance(StandDiscItem.withStand(new StandInstance(stand)));
        helper.assertTrue(StandType.fromId(SugarStand.ID) == stand && disc != null && disc.getStandType() == stand,
                "The command ID or disc failed to resolve");
        helper.assertTrue(StandArrowPoolOverrides.isExcluded(SugarStand.ID)
                && StandUtil.standsForPlayerArrow().noneMatch(type -> type == stand), "The tree entered the Arrow pool");
        StandStats stats = stand.getStandStats();
        helper.assertTrue(stats.power() == 1 && stats.speed() == 1 && stats.rangeEffective() == 1
                && stats.rangeMax() == 2 && stats.durability() == 15 && stats.precision() == 1,
                "Sugar Mountain lost its stationary E/E/E/A/E profile");
        Mob user = mob(helper, EntityType.COW, 1.5);
        StandPower power = give(user);
        helper.assertTrue(!SugarStand.active(user) && stand.summon(user, power) && SugarStand.active(user)
                && power.getSummonedStandEntity() == null && stand.getStandControlType() == StandControlType.PHENOMENON
                && !stand.canBeManuallyControlled() && !stand.usesDistanceStrengthDecay(), "Unexpected Stand body");
        helper.assertTrue(power.getMoveset().abilities.keySet().equals(Set.of("cursed_tribute", "test_of_honesty",
                "portable_spring", "fair_trade")), "Unexpected skill, punch or barrage");
        helper.assertTrue(power.getAbility("portable_spring").getCooldown(power, -1) == 6000
                && power.getAbility("portable_spring").getStaminaCost(power) == 60
                && power.getAbility("fair_trade").getCooldown(power, -1) == 40
                && power.getAbility("fair_trade").getStaminaCost(power) == 10, "Support skill costs changed");
        stand.unsummon(user, power);
        helper.assertFalse(SugarStand.active(user), "The ledger survived recall");
        user.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void springClickPlantsOnAimedGround(GameTestHelper helper) {
        Mob user = caster(helper);
        StandPower power = StandPower.get(user);
        BlockPos ground = new BlockPos(1, 1, 1);
        helper.setBlock(ground, Blocks.STONE);
        helper.setBlock(ground.above(), Blocks.AIR);
        user.setXRot(90);
        float before = power.getStamina();
        power.getAbility("portable_spring").onClick(helper.getLevel(), user, null);
        var pools = helper.getLevel().getEntitiesOfClass(PortableSpring.class, new AABB(helper.absolutePos(ground.above())));
        helper.assertTrue(pools.size() == 1 && power.getAbilityCooldown("portable_spring") == 6000
                && before - power.getStamina() == 60, "The selected spring did not plant and charge exactly once");
        pools.getFirst().discard();
        user.discard();
        helper.succeed();
    }

    // A click that can do nothing says why in one line and costs neither stamina nor cooldown.
    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand", skyAccess = true)
    public static void aMoveWithNothingToDoSaysWhy(GameTestHelper helper) {
        List<String> told = new ArrayList<>();
        ServerPlayer user = SpringPlayers.create(helper, "SugarRefusal", new Vec3(1.5, 2, 1.5), packet -> {
            if (packet instanceof ClientboundSystemChatPacket line && line.overlay()
                    && line.content().getContents() instanceof TranslatableContents text) {
                told.add(text.getKey());
            }
        });
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(SugarStand.TYPE.get());
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(SugarStand.TYPE.get().summon(user, power), "Could not summon the phenomenon");
        told.clear();
        float before = power.getStamina();
        user.setXRot(-90);
        press(user, power, "fair_trade");
        press(user, power, "cursed_tribute");
        press(user, power, "portable_spring");
        Mob far = mob(helper, EntityType.IRON_GOLEM, 1.5);
        far.setPos(user.position().add(0, 24, 0));
        press(user, power, "cursed_tribute");
        press(user, power, "test_of_honesty");
        String key = "message.rotp_sugarmountain.refuse.";
        helper.assertTrue(told.equals(List.of(key + "no_reward", key + "no_target", key + "no_target",
                key + "too_far", key + "too_far")), "The refusals said " + told);
        helper.assertTrue(power.getStamina() == before && power.getAbilityCooldown("cursed_tribute") == 0
                && power.getAbilityCooldown("fair_trade") == 0, "A refused move was charged");
        far.discard();
        user.discard();
        helper.succeed();
    }

    // With somebody under the cross-hair the line names the reason, never "no target"; for one's own side there is none.
    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void anAimedTargetIsNeverCalledMissing(GameTestHelper helper) {
        List<String> told = new ArrayList<>();
        ServerPlayer user = SpringPlayers.create(helper, "SugarCreditor", new Vec3(1.5, 2, 1.5), packet -> {
            if (packet instanceof ClientboundSystemChatPacket line && line.overlay()
                    && line.content().getContents() instanceof TranslatableContents text) {
                told.add(text.getKey());
            }
        });
        ServerPlayer other = null;
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        var scoreboard = helper.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("smr-" + user.getStringUUID().substring(0, 8));
        String key = "message.rotp_sugarmountain.refuse.";
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(SugarStand.TYPE.get());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(SugarStand.TYPE.get().summon(user, power), "Could not summon the phenomenon");
            told.clear();
            press(user, power, "cursed_tribute");
            helper.assertTrue(SugarStand.remaining(target) == 160 && told.isEmpty(), "Setup: the first coin was refused: " + told);
            power.setAbilityCooldown("cursed_tribute", 0);
            float before = power.getStamina();
            press(user, power, "cursed_tribute");
            helper.assertTrue(told.equals(List.of(key + "already_indebted")) && power.getStamina() == before
                    && power.getAbilityCooldown("cursed_tribute") == 0, "A second coin for the same debtor said " + told);
            told.clear();
            scoreboard.addPlayerToTeam(user.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(target.getScoreboardName(), team);
            press(user, power, "cursed_tribute");
            helper.assertTrue(told.isEmpty(), "A coin for one's own side said " + told);
            target.discard();

            other = SpringPlayers.create(helper, "SugarBuyer", new Vec3(1.5, 2, 3.5));
            other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            SunsetLedger.grant(user, GlobalPos.of(helper.getLevel().dimension(), user.blockPosition()), new ItemStack(Items.DIAMOND));
            press(user, power, "fair_trade");
            helper.assertTrue(told.equals(List.of(key + "no_food")) && power.getStamina() == before
                    && power.getAbilityCooldown("fair_trade") == 0, "A trade with a buyer who holds a stick said " + told);
            told.clear();
            other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
            press(user, power, "fair_trade");
            helper.assertTrue(told.isEmpty() && FairTrade.pending(other), "A trade for bread was not offered: " + told);
            SunsetLedger.purchase(user, user.getMainHandItem(), 1, ItemStack.EMPTY);
        } finally {
            scoreboard.removePlayerTeam(team);
            target.discard();
            if (other != null) other.discard();
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand", timeoutTicks = 190)
    public static void unpaidCoinRootsAfterEightSeconds(GameTestHelper helper) {
        Mob user = caster(helper);
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        StandPower power = StandPower.get(user);
        float before = power.getStamina();
        float health = target.getHealth();
        power.getAbility("cursed_tribute").onClick(helper.getLevel(), user, null);
        helper.assertTrue(SugarStand.remaining(target) == 160
                && power.getAbilityCooldown("cursed_tribute") == 120 && before - power.getStamina() == 30
                && !SugarStand.tribute(user, target), "The aimed coin did not create one 160-tick debt");
        helper.runAfterDelay(155, () -> helper.assertTrue(target.getHealth() == health
                && SugarStand.remaining(target) > 0, "Tribute struck early"));
        helper.runAfterDelay(162, () -> {
            var root = target.getEffect(ModStatusEffects.IMMOBILIZE);
            helper.assertTrue(target.getHealth() == health - 12 && root != null && root.getDuration() >= 56
                    && root.getDuration() <= 60 && SugarStand.remaining(target) == 0,
                    "An unpaid coin did not trigger one three-second root");
            target.discard();
            user.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void effortPaysAnActiveCoin(GameTestHelper helper) {
        Mob user = caster(helper);
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        StandPower power = StandPower.get(user);
        helper.assertTrue(SugarStand.tribute(user, target), "First coin refused");
        user.hurt(helper.getLevel().damageSources().mobAttack(target), 1);
        helper.assertTrue(SugarStand.remaining(target) == 0, "Dealing damage did not pay");
        power.setAbilityCooldown("cursed_tribute", 0);
        helper.assertTrue(SugarStand.tribute(user, target), "Second coin refused");
        Snowball shot = new Snowball(helper.getLevel(), target);
        helper.assertTrue(helper.getLevel().addFreshEntity(shot) && SugarStand.remaining(target) == 0,
                "Shooting did not pay");
        shot.discard();
        power.setAbilityCooldown("cursed_tribute", 0);
        helper.assertTrue(SugarStand.tribute(user, target), "Third coin refused");
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(target, new ItemStack(Items.APPLE), 0, ItemStack.EMPTY));
        helper.assertTrue(SugarStand.remaining(target) == 0, "Eating did not pay");
        StandPower debtor = give(target);
        power.setAbilityCooldown("cursed_tribute", 0);
        helper.assertTrue(SugarStand.tribute(user, target), "Fourth coin refused");
        debtor.consumeStamina(30);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(SugarStand.remaining(target) == 0, "A stamina expenditure did not pay");
            target.discard();
            user.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void greedyAttackTriggersVinesOnce(GameTestHelper helper) {
        Mob user = caster(helper);
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        StandPower power = StandPower.get(user);
        float before = power.getStamina();
        float health = target.getHealth();
        power.getAbility("test_of_honesty").onClick(helper.getLevel(), user, null);
        helper.assertTrue(power.getAbilityCooldown("test_of_honesty") == 100 && before - power.getStamina() == 25
                && target.getHealth() == health, "Honesty did not open a non-damaging two-second window");
        user.hurt(helper.getLevel().damageSources().mobAttack(target), 1);
        var slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        var root = target.getEffect(ModStatusEffects.IMMOBILIZE);
        helper.assertTrue(target.getHealth() == health - 8 && slow != null && slow.getAmplifier() == 2
                && slow.getDuration() == 40 && root != null && root.getDuration() == 40, "The attack escaped its vines");
        helper.runAfterDelay(15, () -> {
            user.hurt(helper.getLevel().damageSources().mobAttack(target), 1);
            helper.assertTrue(target.getHealth() == health - 8, "One lure struck twice");
            target.discard();
            user.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void onlyTheMarkedMobCanCollectTheBait(GameTestHelper helper) {
        Mob user = caster(helper);
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        float health = target.getHealth();
        helper.assertTrue(SugarStand.snare(user, target), "No lure");
        target.setPos(target.position().add(0, 0, 1.1));
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(target.getHealth() == health - 8 && target.hasEffect(ModStatusEffects.IMMOBILIZE),
                    "Walking into the phantom gold did not trigger it");
            target.discard();
            user.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void ignoredLureExpiresHarmlessly(GameTestHelper helper) {
        Mob user = caster(helper);
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        float health = target.getHealth();
        helper.assertTrue(SugarStand.snare(user, target), "No lure");
        helper.runAfterDelay(42, () -> {
            user.hurt(helper.getLevel().damageSources().mobAttack(target), 1);
            helper.assertTrue(target.getHealth() == health && !target.hasEffect(ModStatusEffects.IMMOBILIZE),
                    "Expired lure still trapped an attacker");
            target.discard();
            user.discard();
            helper.succeed();
        });
    }

    // R775 review SM11: the trials lived only in memory, so a target that logged out or was unloaded came back free.
    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand")
    public static void trialsOutlastASaveAndLoad(GameTestHelper helper) {
        Mob user = caster(helper);
        Mob target = mob(helper, EntityType.IRON_GOLEM, 3.5);
        float health = target.getHealth();
        helper.assertTrue(SugarStand.tribute(user, target) && SugarStand.snare(user, target), "Setup: no coin or lure");
        CompoundTag saved = target.saveWithoutId(new CompoundTag());
        Mob restored = EntityType.IRON_GOLEM.create(helper.getLevel());
        helper.assertTrue(restored != null, "Could not create the restored mob");
        restored.load(saved);
        restored.setUUID(UUID.randomUUID());
        target.discard();
        helper.assertTrue(SugarStand.remaining(restored) > 0 && SugarStand.remaining(restored) <= 160,
                "A reloaded target came back free of its coin");
        helper.assertTrue(helper.getLevel().addFreshEntity(restored), "Could not spawn the restored mob");
        restored.setPos(restored.position().add(0, 0, 1.1));
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(restored.getHealth() == health - 8 && restored.hasEffect(ModStatusEffects.IMMOBILIZE),
                    "A reloaded target came back free of its lure");
            restored.discard();
            user.discard();
            helper.succeed();
        });
    }

    // A coin reaches 16 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_stand", skyAccess = true)
    public static void theCoinReachesByTheUsersBodySize(GameTestHelper helper) {
        Mob user = caster(helper);
        for (double size : new double[] {0.5, 1, 2}) {
            user.getAttribute(Attributes.SCALE).setBaseValue(size);
            boolean near = coinReaches(helper, user, 13);
            boolean far = coinReaches(helper, user, 21);
            helper.assertTrue(near == size >= 1 && far == size > 1, "At size " + size
                    + " the coin reached 13 blocks: " + near + ", 21 blocks: " + far);
        }
        user.discard();
        helper.succeed();
    }

    private static boolean coinReaches(GameTestHelper helper, Mob user, double up) {
        Mob target = mob(helper, EntityType.IRON_GOLEM, 1.5);
        target.setPos(user.position().add(0, up, 0));
        StandPower power = StandPower.get(user);
        power.setAbilityCooldown("cursed_tribute", 0);
        power.setStamina(power.getMaxStamina());
        boolean reached = SugarStand.tribute(user, target);
        target.discard();
        return reached;
    }

    /** The key press as the server takes it from the player's packet. */
    private static void press(ServerPlayer user, StandPower power, String move) {
        Ability ability = power.getAbility(move);
        AbilityInput.keyPress((short) 1, ability, user, null, InputMethod.CLICK, 0, BufferingState.clickCanBuffer(),
                ability.getAbilityId());
    }

    private static Mob caster(GameTestHelper helper) {
        Mob user = mob(helper, EntityType.COW, 1.5);
        StandPower power = give(user);
        helper.assertTrue(SugarStand.TYPE.get().summon(user, power), "Could not summon the phenomenon");
        return user;
    }

    private static StandPower give(Mob user) {
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(SugarStand.TYPE.get());
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static Mob mob(GameTestHelper helper, EntityType<? extends Mob> type, double z) {
        Mob mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Could not create test mob");
        mob.getPersistentData().putBoolean("rotp_mwp:processed", true);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        Vec3 pos = helper.absoluteVec(new Vec3(1.5, 2, z));
        mob.moveTo(pos.x, pos.y, pos.z, 0, 0);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not spawn test mob");
        return mob;
    }
}
