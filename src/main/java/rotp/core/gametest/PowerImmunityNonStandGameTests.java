package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonPowerType;
import rotp.core.impl.powers.hamon.entity.HamonBubbleBarrierEntity;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.HypnosisEffect;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerImmunityNonStandGameTests {
    private static final ResourceLocation PROVIDER = JojoMod.resLoc("immunity_non_stand_fixture");
    private static final short HOLD_KEY = 73;

    @GameTest(template = "empty")
    public static void powerImmunityRefusesPillarmanAbsorptionBeforeItTakesHold(GameTestHelper helper) {
        Player user = makeUser(helper);
        try {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
            power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            var data = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
            data.setEvolutionStage(2, user);
            data.setMode(PillarmanMode.NONE, user);
            data.setEnergy(user, 10.0F);
            checkFeedingHold(helper, user, power, "pillarman_absorption", data::getEnergy);
        } finally {
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerImmunityRefusesBloodDrainBeforeItTakesHold(GameTestHelper helper) {
        Player user = makeUser(helper);
        try {
            PlayerPower power = giveVampirism(user, 100.0F);
            var blood = VampirismState.get(user).blood();
            checkFeedingHold(helper, user, power, "vampirism_blood_drain", blood::current);
        } finally {
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerImmunityRefusesZombieDevourBeforeItTakesHold(GameTestHelper helper) {
        Player user = makeUser(helper);
        try {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
            power.setPowerType(ModPlayerPowers.ZOMBIE.get());
            var data = PlayerPower.getPowerData(user, ModPlayerPowers.ZOMBIE).orElseThrow();
            data.setEnergy(user, 10.0F);
            checkFeedingHold(helper, user, power, "zombie_devour", data::getEnergy);
        } finally {
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "immunity_dark_aura")
    public static void powerImmunityRefusesDarkAuraForOnlyItsProtectedTarget(GameTestHelper helper) {
        Player user = makeUser(helper);
        LivingEntity victim = helper.spawn(EntityType.COW, new BlockPos(1, 2, 2));
        LivingEntity bystander = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
        var answer = new FixtureAnswer(victim, Kind.STATE);
        LivingComponentAction actions = LivingComponentAction.getComponent(user);
        try (var registration = PowerEffectImmunity.register(PROVIDER, 1, answer)) {
            PlayerPower power = giveVampirism(user, 100.0F);
            var ability = (EntityActionAbility) power.getAbility("vampirism_dark_aura");
            PowerEffectImmunity.protect(victim);
            var action = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
            action.setPhaseStart(ActionPhase.PERFORM);
            actions.setAction(action, user, SyncType.NO_SYNC);
            actions.tick();
            helper.assertTrue(victim.getActiveEffects().isEmpty()
                            && bystander.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && bystander.hasEffect(MobEffects.WEAKNESS)
                            && bystander.hasEffect(MobEffects.DIG_SLOWDOWN) && bystander.hasEffect(ModStatusEffects.STUN),
                    "Dark Aura must skip the protected victim and give all four effects to the bystander");
            assertRefusals(helper, answer, user, ability.abilityType.registryKey, 1);
        } finally {
            PowerEffectImmunity.unprotect(victim);
            actions.setAction(null, user, SyncType.NO_SYNC);
            victim.discard();
            bystander.discard();
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerImmunityRefusesHypnosisBeforeChangingOwnership(GameTestHelper helper) {
        Player user = makeUser(helper);
        Wolf victim = helper.spawn(EntityType.WOLF, new BlockPos(1, 2, 2));
        Wolf bystander = helper.spawn(EntityType.WOLF, new BlockPos(2, 2, 2));
        var answer = new FixtureAnswer(victim, Kind.CONTROL);
        try (var registration = PowerEffectImmunity.register(PROVIDER, 1, answer)) {
            PowerClass.PLAYER_POWER.attachGet(user).setPowerType(ModPlayerPowers.HAMON.get());
            PowerEffectImmunity.protect(victim);
            HypnosisEffect.hypnotizeEntity(victim, user, 80);
            HypnosisEffect.hypnotizeEntity(bystander, user, 80);
            helper.assertTrue(victim.getOwnerUUID() == null && !victim.hasEffect(ModStatusEffects.HYPNOSIS),
                    "Hypnosis changed the protected animal's owner or its effect");
            helper.assertTrue(user.getUUID().equals(bystander.getOwnerUUID()) && bystander.hasEffect(ModStatusEffects.HYPNOSIS),
                    "Hypnosis did not take effect on the bystander");
            assertRefusals(helper, answer, user, HamonPowerType.HAMON_HYPNOSIS.getId(), 1);
        } finally {
            PowerEffectImmunity.unprotect(victim);
            victim.discard();
            bystander.discard();
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerImmunityRefusesBubbleMountWhileItsHamonHitLands(GameTestHelper helper) {
        Player user = makeUser(helper);
        LivingEntity victim = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 3));
        LivingEntity bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 3));
        var answer = new FixtureAnswer(victim, Kind.DISPLACEMENT);
        try (var registration = PowerEffectImmunity.register(PROVIDER, 1, answer)) {
            PowerClass.PLAYER_POWER.attachGet(user).setPowerType(ModPlayerPowers.HAMON.get());
            PowerEffectImmunity.protect(victim);
            var refused = new HamonBubbleBarrierEntity(helper.getLevel(), user);
            var control = new HamonBubbleBarrierEntity(helper.getLevel(), user);
            try {
                fireBubble(helper, refused, victim);
                fireBubble(helper, control, bystander);
                helper.assertTrue(victim.getHealth() < victim.getMaxHealth() && victim.getVehicle() == null
                                && !victim.hasEffect(ModStatusEffects.STUN),
                        "Bubble Barrier lost its ordinary Hamon hit or trapped its protected target");
                helper.assertTrue(bystander.getHealth() < bystander.getMaxHealth() && bystander.getVehicle() == control
                                && bystander.hasEffect(ModStatusEffects.STUN),
                        "Bubble Barrier did not hurt, trap and stun its bystander");
                assertRefusals(helper, answer, user, HamonPowerType.HAMON_BUBBLE_BARRIER.getId(), 1);
                helper.assertTrue(answer.refusals.getFirst().direct() == refused, "Bubble lost the direct projectile source");
            } finally {
                refused.discard();
                control.discard();
            }
        } finally {
            PowerEffectImmunity.unprotect(victim);
            victim.discard();
            bystander.discard();
            user.discard();
        }
        helper.succeed();
    }

    private static void fireBubble(GameTestHelper helper, HamonBubbleBarrierEntity bubble, LivingEntity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        bubble.setPos(center.x, center.y, center.z - 1.0D);
        bubble.setDeltaMovement(0.0D, 0.0D, 0.8D);
        helper.assertTrue(helper.getLevel().addFreshEntity(bubble), "Could not add Bubble Barrier");
        bubble.tick();
    }

    private static PlayerPower giveVampirism(Player user, float bloodAmount) {
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
        power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
        var data = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
        data.setVampireFullPower(true, user);
        var blood = VampirismState.get(user).blood();
        blood.setCurrent(bloodAmount);
        data.setBloodLevel(blood.current());
        return power;
    }

    private static Player makeUser(GameTestHelper helper) {
        Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
        user.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add feeding-power user");
        return user;
    }

    private static void checkFeedingHold(GameTestHelper helper, Player user, PlayerPower power,
            String abilityName, DoubleSupplier resource) {
        LivingEntity victim = helper.spawn(EntityType.COW, new BlockPos(1, 2, 2));
        LivingEntity bystander = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
        Ability ability = power.getAbility(abilityName);
        helper.assertTrue(ability != null, "Missing registered ability " + abilityName);
        LivingComponentAction actions = LivingComponentAction.getComponent(user);
        var answer = new FixtureAnswer(victim, Kind.VITALS);
        try (var registration = PowerEffectImmunity.register(PROVIDER, 1, answer)) {
            PowerEffectImmunity.protect(victim);
            double startResource = resource.getAsDouble();
            actions.entityAim.setTarget(new ActionTarget(victim));
            helper.assertTrue(!press(user, power, ability) && actions.getAction() == null,
                    abilityName + " acquired a protected target before asking about VITALS");
            actions.tick();
            helper.assertTrue(victim.getHealth() == victim.getMaxHealth()
                            && !victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && resource.getAsDouble() == startResource,
                    abilityName + " fed on the protected target");
            assertRefusals(helper, answer, user, ability.abilityType.registryKey, 1);

            actions.entityAim.setTarget(new ActionTarget(bystander));
            helper.assertTrue(press(user, power, ability) && actions.getAction() != null
                            && actions.getAction().getPhase() == ActionPhase.PERFORM,
                    abilityName + " refused a valid bystander");
            var hold = actions.getAction();
            actions.tick();
            helper.assertTrue(bystander.getHealth() < bystander.getMaxHealth()
                            && bystander.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && resource.getAsDouble() > startResource,
                    abilityName + " failed to feed normally on the bystander");

            double fedResource = resource.getAsDouble();
            actions.entityAim.setTarget(new ActionTarget(victim));
            actions.tick();
            helper.assertTrue(victim.getHealth() == victim.getMaxHealth()
                            && !victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && resource.getAsDouble() == fedResource,
                    abilityName + " fed on a protected target after re-aiming");
            helper.assertTrue(actions.getAction() == hold, abilityName + " ended instead of pausing on a protected aim");
            assertRefusals(helper, answer, user, ability.abilityType.registryKey, 2);
        } finally {
            PowerEffectImmunity.unprotect(victim);
            AbilityInput.keyRelease(HOLD_KEY, user);
            actions.entityAim.setTarget(ActionTarget.EMPTY);
            actions.setAction(null, user, SyncType.NO_SYNC);
            victim.discard();
            bystander.discard();
        }
    }

    private static boolean press(Player user, PlayerPower power, Ability ability) {
        AvailableAbilities available = new AvailableAbilities();
        available.update(power, power.getMoveset());
        return AbilityInput.withConditionCheck(available.getContextVariationContainer(ability), user, InputMethod.HOLD)
                && AbilityInput.keyPress(HOLD_KEY, ability, user, null, InputMethod.HOLD, 0.0F,
                        BufferingState.clickOnly(), ability.getAbilityId()) != null;
    }

    private static void assertRefusals(GameTestHelper helper, FixtureAnswer answer, Player user, ResourceLocation sourceId, int count) {
        helper.assertTrue(answer.refusals.size() == count && answer.refusals.stream().allMatch(query ->
                        query.target() == answer.victim && query.sourceUser() == user
                        && query.sourceClass() == PowerClass.PLAYER_POWER && sourceId.equals(query.sourceId())
                        && query.kind() == answer.kind && query.intent() == Intent.HARMFUL && !query.consented()),
                "Expected " + count + " typed refusals for " + sourceId + ": " + answer.refusals);
    }

    private static final class FixtureAnswer implements PowerEffectImmunity.Provider {
        private final LivingEntity victim;
        private final Kind kind;
        private final List<Query> refusals = new ArrayList<>();

        private FixtureAnswer(LivingEntity victim, Kind kind) {
            this.victim = victim;
            this.kind = kind;
        }

        @Override
        public Mode mode() { return Mode.VOID; }

        @Override
        public boolean protects(Entity entity) { return entity == victim; }

        @Override
        public Verdict test(Query query) {
            return query.kind() == kind && query.sourceClass() == PowerClass.PLAYER_POWER
                    ? Verdict.VOID : Verdict.PASS;
        }

        @Override
        public Verdict commit(Query query) {
            refusals.add(query);
            return Verdict.VOID;
        }
    }
}
