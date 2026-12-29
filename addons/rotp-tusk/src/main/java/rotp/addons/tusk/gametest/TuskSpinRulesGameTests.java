package rotp.addons.tusk.gametest;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.core.api.healing.GoldExperienceHealKind;
import rotp.core.api.healing.GoldExperienceLivingHealContext;
import rotp.core.api.healing.GoldExperienceLivingHealExtensions;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.stands.crazydiamond.CrazyDHealAbility;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

/** Infinite Rotation among the other Stands: who heals it, what pauses it, keeps it off and takes it along. */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskSpinRulesGameTests {
    // A rule is registered for good, so these say yes only for a body that a test names.
    private static final Set<UUID> PAUSED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> SHELTERED = ConcurrentHashMap.newKeySet();

    static {
        TuskSpinApi.registerInfiniteSpinPause(body -> PAUSED.contains(body.getUUID()));
        TuskSpinApi.registerInfiniteSpinShelter(body -> SHELTERED.contains(body.getUUID()));
    }

    private TuskSpinRulesGameTests() {}

    @GameTest(template = "empty", batch = "tusk_spin_rules_1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void crazyDiamondFreesOthersAfterHalfASecond(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var healer = new TuskFixture(helper, "TuskCrazyHealer");
            var other = new TuskFixture(helper, "TuskCrazyOther");
            other.giveTusk(1);
            var othersStand = other.summon();
            Zombie victim = healer.spawnStillZombie(healer.feet.add(0, 0, 3));
            TuskAct4NailGameTests.onFinish(helper, () -> {
                InfiniteSpinEffect.clear(victim);
                InfiniteSpinEffect.clear(healer.owner);
                InfiniteSpinEffect.clear(other.owner);
            });
            StandEntity stand = summon(helper, healer, ModStands.CRAZY_DIAMOND.get(), "heal");
            var heal = (CrazyDHealAbility.HealingAction) start(helper, healer, stand, "heal");

            for (LivingEntity target : new LivingEntity[] {victim, othersStand}) {
                LivingEntity body = target == othersStand ? other.owner : target;
                InfiniteSpinEffect.apply(target, healer.owner, true);
                helper.assertTrue(body.getHealth() == body.getMaxHealth(), "Setup: the victim must be at full health");
                for (int tick = 1; tick <= 10; tick++) {
                    helper.assertTrue(InfiniteSpinEffect.active(body), "The rotation went before half a second, tick " + tick);
                    heal.restoreTarget(new ActionTarget(target), stand);
                }
                helper.assertTrue(!InfiniteSpinEffect.active(body) && !target.hasEffect(TuskAddon.INFINITE_SPIN)
                                && !body.hasEffect(TuskAddon.INFINITE_SPIN),
                        "Crazy Diamond's heal left the rotation on " + target);
            }

            InfiniteSpinEffect.apply(healer.owner, victim, true);
            for (int tick = 0; tick < 12; tick++) {
                heal.restoreTarget(new ActionTarget(healer.owner), stand);
                heal.restoreTarget(new ActionTarget(stand), stand);
            }
            helper.assertTrue(InfiniteSpinEffect.active(healer.owner), "Crazy Diamond healed its own user");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_spin_rules_2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void goldExperienceFreesItsUserAndOthersAtFullHealth(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskGoldHealer");
            Zombie caster = fixture.spawnStillZombie(fixture.feet.add(3, 0, 0));
            Pig pig = EntityType.PIG.create(fixture.level);
            pig.setNoAi(true);
            pig.setNoGravity(true);
            pig.setPos(fixture.feet.add(0, 0, 2));
            fixture.level.addFreshEntity(pig);
            TuskAct4NailGameTests.onFinish(helper, () -> {
                InfiniteSpinEffect.clear(pig);
                InfiniteSpinEffect.clear(fixture.owner);
                pig.discard();
            });
            InfiniteSpinEffect.apply(pig, caster, true);
            var another = new TuskFixture(helper, "TuskOtherHealer");
            another.giveTusk(1);
            helper.assertTrue(!GoldExperienceLivingHealExtensions.hasHealableCondition(pig, another.owner),
                    "The heal of a Stand that is not Gold Experience was offered");
            GoldExperienceLivingHealExtensions.afterLivingHeal(
                    new GoldExperienceLivingHealContext(pig, another.owner, GoldExperienceHealKind.OTHER));
            helper.assertTrue(InfiniteSpinEffect.active(pig), "The heal of another Stand took the rotation off");

            StandEntity stand = summon(helper, fixture, ModStands.GOLD_EXPERIENCE.get(), "heal", "heal_other");
            StandPower power = fixture.power();
            LivingComponentAction.getComponent(fixture.owner).entityAim.setTarget(new ActionTarget(pig));
            fixture.owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE, 2));
            helper.assertTrue(!power.getAbility("heal").checkSpecificConditions(power).isPositive(),
                    "Setup: a user at full health without the rotation has nothing to heal");
            InfiniteSpinEffect.apply(fixture.owner, caster, true);
            for (String name : new String[] {"heal", "heal_other"}) {
                LivingEntity patient = name.equals("heal") ? fixture.owner : pig;
                helper.assertTrue(patient.getHealth() == patient.getMaxHealth() && InfiniteSpinEffect.active(patient)
                                && power.getAbility(name).checkSpecificConditions(power).isPositive(),
                        name + " must be offered for the rotation at full health");
                start(helper, fixture, stand, name).actionPerformStart();
                helper.assertTrue(!InfiniteSpinEffect.active(patient) && !patient.hasEffect(TuskAddon.INFINITE_SPIN),
                        name + " left the rotation on");
            }
            helper.assertTrue(fixture.owner.getOffhandItem().isEmpty(), "Each heal must cost its material");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_spin_rules_3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aPauseHoldsHarmPullAndSlownessAndTheStep(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinPause");
            Zombie victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            fixture.giveTusk(1);
            var stand = fixture.summon();
            TuskAct4NailGameTests.onFinish(helper, () -> {
                PAUSED.remove(victim.getUUID());
                PAUSED.remove(fixture.owner.getUUID());
                InfiniteSpinEffect.clear(victim);
                InfiniteSpinEffect.clear(fixture.owner);
            });

            PAUSED.add(victim.getUUID());
            InfiniteSpinEffect.applyNail(victim, fixture.owner, true);
            helper.assertTrue(InfiniteSpinEffect.active(victim) && !victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A hit during the pause must be on the body and do nothing");
            Vec3 away = victim.position().add(4, 0, 0);
            assertPulse(helper, victim, away, 0, false);
            PAUSED.remove(victim.getUUID());
            assertPulse(helper, victim, away, 1, true);
            PAUSED.add(victim.getUUID());
            assertPulse(helper, victim, away, 1, false);
            PAUSED.remove(victim.getUUID());
            assertPulse(helper, victim, away, 2, true);

            InfiniteSpinEffect.apply(fixture.owner, victim, true);
            helper.assertTrue(stand.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Setup: the Stand must share the Slowness");
            PAUSED.add(fixture.owner.getUUID());
            tick(fixture.owner, 1);
            helper.assertTrue(InfiniteSpinEffect.mirrors(stand) && !stand.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                            && !fixture.owner.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The pause must hold for the Stand too");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_spin_rules_4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aShelterKeepsTheRotationOffButNeverTakesItOff(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinShelter");
            Zombie victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            TuskAct4NailGameTests.onFinish(helper, () -> {
                SHELTERED.remove(victim.getUUID());
                InfiniteSpinEffect.clear(victim);
            });
            SHELTERED.add(victim.getUUID());
            InfiniteSpinEffect.applyNail(victim, fixture.owner, true);
            helper.assertTrue(!InfiniteSpinEffect.active(victim) && !victim.hasEffect(TuskAddon.INFINITE_SPIN),
                    "A hit put the rotation on a sheltered body");
            SHELTERED.remove(victim.getUUID());
            InfiniteSpinEffect.applyNail(victim, fixture.owner, true);
            helper.assertTrue(InfiniteSpinEffect.active(victim), "Without the shelter the hit must work");
            SHELTERED.add(victim.getUUID());
            InfiniteSpinEffect.applyNail(victim, fixture.owner, true);
            assertPulse(helper, victim, victim.position().add(4, 0, 0), 1, true);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_spin_rules_5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void theRotationGoesAlongIntoAnotherBody(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinMove");
            Zombie from = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            Zombie to = fixture.spawnStillZombie(fixture.feet.add(2, 0, 3));
            TuskAct4NailGameTests.onFinish(helper, () -> {
                InfiniteSpinEffect.clear(from);
                InfiniteSpinEffect.clear(to);
            });
            InfiniteSpinEffect.applyNail(from, fixture.owner, true);
            assertPulse(helper, from, from.position().add(4, 0, 0), 1, true);
            long start = InfiniteSpinEffect.startedAt(from);
            TuskSpinApi.moveInfiniteSpin(from, to);
            helper.assertTrue(!InfiniteSpinEffect.active(from) && !from.hasEffect(TuskAddon.INFINITE_SPIN)
                            && !from.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                            && !InfiniteSpinEffect.hasSavedState(fixture.level.getServer(), from.getUUID()),
                    "The body left behind kept something of the rotation");
            helper.assertTrue(InfiniteSpinEffect.appliedBy(to, fixture.owner.getUUID()) && InfiniteSpinEffect.isGolden(to)
                            && InfiniteSpinEffect.step(to) == 1 && InfiniteSpinEffect.startedAt(to) == start,
                    "The rotation must keep its caster, kind, step and start");
            // The same tick count within one game tick would be the same pulse.
            to.tickCount += 100;
            assertPulse(helper, to, to.position().add(4, 0, 0), 2, true);
            TuskSpinApi.moveInfiniteSpin(from, to);
            helper.assertTrue(InfiniteSpinEffect.step(to) == 2, "Moving again from a free body changed the other");
            helper.succeed();
        });
    }

    /** One tick {@code away} from the nail's anchor, then one in which the harm is due; its knockback hides the pull. */
    private static void assertPulse(GameTestHelper helper, LivingEntity victim, Vec3 away, int step, boolean works) {
        victim.setHealth(victim.getMaxHealth());
        victim.invulnerableTime = 0;
        victim.setPos(away);
        victim.setDeltaMovement(Vec3.ZERO);
        tick(victim, 1);
        boolean pulled = victim.getDeltaMovement().x < -0.1;
        tick(victim, 0);
        boolean hurt = victim.getHealth() < victim.getMaxHealth();
        boolean slowed = victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN);
        helper.assertTrue(InfiniteSpinEffect.active(victim) && victim.hasEffect(TuskAddon.INFINITE_SPIN)
                        && InfiniteSpinEffect.step(victim) == step && hurt == works && pulled == works && slowed == works,
                "Expected step " + step + " and harm, pull, Slowness " + works + ", got step " + InfiniteSpinEffect.step(victim)
                        + ", " + hurt + ", " + pulled + ", " + slowed);
    }

    /** @param beyondPulse 0 for a tick with the harm due, else that many ticks after one */
    private static void tick(LivingEntity body, int beyondPulse) {
        body.tickCount = (body.tickCount / 10 + 1) * 10 + beyondPulse;
        InfiniteSpinEffect.onEntityTick(new EntityTickEvent.Post(body));
    }

    private static StandEntity summon(GameTestHelper helper, TuskFixture fixture, StandType type, String... skills) {
        StandPower power = fixture.power();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
                == StandPowerTransitions.Status.APPLIED, "Could not grant " + type);
        power.setResolveLevel(3);
        for (String skill : skills) {
            power.getCurTypeData()._setSkillUnlocked(skill, true, false);
        }
        helper.assertTrue(type.summon(fixture.owner, power), "Could not summon " + type);
        power.setStamina(power.getMaxStamina());
        return power.getSummonedStandEntity();
    }

    private static EntityActionInstance start(GameTestHelper helper, TuskFixture fixture, StandEntity stand, String name) {
        var ability = (EntityActionType) fixture.power().getAbility(name);
        var action = ability.initActionOnAbilityUse(fixture.level, fixture.owner, stand, null);
        var component = LivingComponentAction.getComponent(stand);
        component.setAction(action, fixture.owner, SyncType.NO_SYNC);
        helper.assertTrue(component.getAction() == action, "Could not start " + name);
        return action;
    }
}
