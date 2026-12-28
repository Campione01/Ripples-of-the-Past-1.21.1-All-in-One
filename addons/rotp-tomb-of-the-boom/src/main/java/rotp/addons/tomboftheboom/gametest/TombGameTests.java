package rotp.addons.tomboftheboom.gametest;

import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.strike.Stroke;
import rotp.addons.anubis.sword.Edge;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombAbility;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.addons.tomboftheboom.TombStandEntity;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.stand.StandMeleeReachQuery;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TombGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;

    private TombGameTests() {}

    static TombStandEntity summon(GameTestHelper h, Cow user) {
        StandPower power = StandPower.get(user);
        h.assertTrue(TombOfTheBoomAddon.STAND.get().summon(user, power), "Stand did not summon");
        TombStandEntity stand = (TombStandEntity) power.getSummonedStandEntity();
        stand.summonLockTicks = 0;
        return stand;
    }

    static void start(Cow user, TombStandEntity stand, String name) {
        EntityActionType type = (EntityActionType) StandPower.get(user).getAbility(name);
        var action = type.createActionObj();
        type.initActionFromConfig(action, user.level(), user, stand);
        action.setStartingPhase();
        LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
    }

    // Isolate a one-tick cast from the user's stamina regeneration and field upkeep.
    static void castNow(Cow user, TombStandEntity stand, String name) {
        start(user, stand, name);
        stand.getStandActionComponent().tick();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void summonedGuardUsesTheCoreBlock(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = summon(h, user);
        var stats = TombOfTheBoomAddon.STAND.get().getStandStats();
        h.assertTrue(stats.power() == 5 && stats.speed() == 8 && stats.rangeEffective() == 6.5
                && stats.rangeMax() == 10 && stats.durability() == 11 && stats.precision() == 8, "Wrong body stats");
        start(user, stand, "guard");
        h.runAfterDelay(2, () -> {
            h.assertTrue(stand.isStandBlocking(), "Guard did not hold the frontal block");
            stand.getCurStandAction().onButtonStopHold();
            h.assertTrue(!stand.isStandBlocking(), "Guard stayed active on release");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 100)
    public static void clawMarkExpiresAfterFourSeconds(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = summon(h, user);
        Cow victim = SandGameTests.cow(h, 12, 6);
        float health = victim.getHealth();
        h.assertTrue(TombAbility.slash(user, stand, victim) && victim.getHealth() == health - 4,
                "A claw hit must do four damage");
        h.runAfterDelay(77, () -> h.assertTrue(Magnetism.isMarked(user, victim), "Touch faded early"));
        h.runAfterDelay(82, () -> {
            h.assertTrue(!Magnetism.isMarked(user, victim), "Touch became permanent");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40, batch = "tomb_lent_blade")
    public static void borrowedSwordMarksAndPullsAndTheFieldTurnsItsPoint(GameTestHelper h) throws ReflectiveOperationException {
        SwordTest.run(h);
    }

    private static final class SwordTest {
        static void run(GameTestHelper h) throws ReflectiveOperationException {
            Cow user = SandGameTests.user(h);
            TombStandEntity stand = summon(h, user);
            stand.gradualSummonWeaknessTicks = 0;
            stand.moveTo(user.getX(), user.getY(), user.getZ(), 0, 0);
            stand.setYHeadRot(0);
            Cow byHand = SandGameTests.cow(h, 12, 5);
            Cow fresh = SandGameTests.cow(h, 11, 5);
            Cow marked = SandGameTests.cow(h, 13, 5);
            for (Cow cow : List.of(byHand, fresh, marked)) {
                cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
                cow.setHealth(40);
            }
            var server = h.getLevel().getServer();
            var previous = SpiritLedger.get(server);
            var empty = SpiritLedger.class.getDeclaredConstructor();
            empty.setAccessible(true);
            server.overworld().getDataStorage().set(SpiritLedger.FILE, empty.newInstance());
            try {
                ItemStack sword = Dwellings.unseen(SwordSetup.ANTIQUE_SWORD.toStack());
                h.assertTrue(Grips.takeUp(user, InteractionHand.MAIN_HAND, sword, true).done(), "Could not take up the blade");
                var slash = Stroke.SLASHES.getFirst().shape();
                AnubisServices.strikes().slash(Wielders.of(user), slash, (w, e) -> e == byHand);
                h.assertTrue(byHand.getHealth() < 40 && !Magnetism.isMarked(user, byHand), "The holder's own blow must not mark");
                h.assertTrue(Grips.lend(user, sword).done() && Magnetism.mark(user, marked), "Could not lend and mark");
                AnubisServices.strikes().slash(Wielders.of(stand), slash, (w, e) -> e == fresh || e == marked);
                h.assertTrue(fresh.getHealth() < 40 && Magnetism.isMarked(user, fresh)
                        && fresh.getDeltaMovement().lengthSqr() < 0.000001, "A first contact should only mark");
                h.assertTrue(Math.abs(fresh.getHealth() - marked.getHealth() - 1) < 0.001
                        && marked.getDeltaMovement().z < 0 && Math.abs(marked.getDeltaMovement().length() - 0.1) < 0.001,
                        "Only a prior mark should pull and add one point");
            } finally {
                Grips.release(user, EndReason.WENT_BACK);
                user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                server.overworld().getDataStorage().set(SpiritLedger.FILE, previous);
            }
            Magnetism.cancelMarks(user, fresh);
            // Allow the preceding sword hit's hurt cooldown to expire before the thrown point arrives.
            h.runAfterDelay(11, () -> throwAtMark(h, marked));
        }

        private static void throwAtMark(GameTestHelper h, Cow marked) {
            Cow thrower = SandGameTests.cow(h, 16, 5);
            float before = marked.getHealth();
            FlyingBlade.throwPoint(thrower, SwordSetup.POINT.toStack(), new Vec3(1, 0, 0), marked);
            var shot = h.getLevel().getEntitiesOfClass(FlyingBlade.class, thrower.getBoundingBox().inflate(1),
                    blade -> blade.getOwner() == thrower).getFirst();
            h.runAfterDelay(8, () -> {
                h.assertTrue(!shot.isAimed() && Math.abs(before - marked.getHealth() - Edge.thrownDamagePoints(false, 0)) < 0.001,
                        "The point thrown away from the target should turn back and keep its own damage");
                h.succeed();
            });
        }
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void fieldPullsArrowsAndSteelWithoutSteering(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow victim = SandGameTests.cow(h, 12, 10);
        Magnetism.toggleShots(user);
        Magnetism.mark(user, victim);
        Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
        arrow.setOwner(user);
        arrow.setPos(victim.getX() - 4.5, victim.getY() + 0.6, victim.getZ());
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(-0.5, 0, 0);
        h.getLevel().addFreshEntity(arrow);
        Snowball snow = new Snowball(EntityType.SNOWBALL, h.getLevel());
        snow.setPos(victim.getX() - 4, victim.getY() + 0.6, victim.getZ());
        snow.setNoGravity(true);
        snow.setDeltaMovement(-0.5, 0, 0);
        h.getLevel().addFreshEntity(snow);
        var steel = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_spin", "steel_ball"))
                .map(type -> (Projectile) type.create(h.getLevel()));
        h.assertTrue(!Boolean.getBoolean(MOD + ".requireSpin") || steel.isPresent(),
                "Missing Spin steel ball for the magnetic field test");
        steel.ifPresent(ball -> {
            ball.setPos(victim.getX() + 4.5, victim.getY() + 0.6, victim.getZ());
            ball.setNoGravity(true);
            ball.setDeltaMovement(0.5, 0, 0);
            h.getLevel().addFreshEntity(ball);
        });
        h.runAfterDelay(2, () -> {
            h.assertTrue(snow.getDeltaMovement().x < 0, "A nonmetal shot was attracted");
            h.assertTrue(arrow.getDeltaMovement().x > 0, "The field failed to turn the outgoing arrow");
            steel.ifPresent(ball -> h.assertTrue(ball.getDeltaMovement().x < 0, "The steel ball did not turn inward"));
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodTiersIncreaseMutualForce(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow control = SandGameTests.user(h);
        control.setPos(user.position().add(0, 0, 12));
        Cow left = SandGameTests.cow(h, 8, 7);
        Cow right = SandGameTests.cow(h, 16, 7);
        Cow dry = SandGameTests.cow(h, 8, 19);
        Cow partner = SandGameTests.cow(h, 16, 19);
        Magnetism.mark(control, dry);
        Magnetism.mark(control, partner);
        Blood.volleyHit(user, left);
        Blood.volleyHit(user, left);
        Blood.volleyHit(user, left);
        Blood.volleyHit(user, right);
        h.runAfterDelay(2, () -> {
            double ratio = left.getDeltaMovement().x / dry.getDeltaMovement().x;
            h.assertTrue(ratio > 2.49 && ratio < 2.52 && Magnetism.snapshot(user).getInt("tier0") == 3,
                    "Saturated plus light blood must pull at 2.5 times dry force");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void saturatedMetalStrikesFromFifteenBlocks(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow victim = SandGameTests.cow(h, 4, 9);
        // Bleeding itself lowers max health. Measure the impact against pre-hit health.
        float before = victim.getHealth();
        for (int i = 0; i < 3; i++) Blood.volleyHit(user, victim);
        ItemEntity item = new ItemEntity(h.getLevel(), victim.getX() + 14.5, victim.getY() + 0.6, victim.getZ(),
                new ItemStack(Items.IRON_BLOCK), 0, 0, 0);
        item.setNoGravity(true);
        h.getLevel().addFreshEntity(item);
        h.runAfterDelay(20, () -> {
            h.assertTrue(victim.getHealth() <= before - 6 && victim.hasEffect(ModStatusEffects.BLEEDING)
                    && item.isAlive(), "Expected heavy impact with bleeding and intact iron, damage=" + (before - victim.getHealth())
                            + ", bleeding=" + victim.hasEffect(ModStatusEffects.BLEEDING) + ", iron=" + item.isAlive());
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void reclickCancelsBloodMagnetWithoutRemovingStain(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = summon(h, user);
        Cow victim = SandGameTests.cow(h, 12, 8);
        Blood.volleyHit(user, victim);
        start(user, stand, "entity_magnets");
        h.runAfterDelay(3, () -> {
            h.assertTrue(!Magnetism.isMarked(user, victim) && Blood.tier(user, victim) == 1,
                    "A second press should end the field without washing off the blood");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodReactivationIsFreeUntilTheStainEnds(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = summon(h, user);
        StandPower power = StandPower.get(user);
        Cow victim = SandGameTests.cow(h, 12, 8);
        Blood.volleyHit(user, victim);
        h.assertTrue(Magnetism.cancelMarks(user, victim) && Blood.tier(user, victim) == 1,
                "Expected an inactive blood stain");
        power.setStamina(50);
        castNow(user, stand, "entity_magnets");
        h.assertTrue(Magnetism.isMarked(user, victim) && Blood.tier(user, victim) == 1 && power.getStamina() == 50,
                "Reactivating a stained target charged stamina or altered its tier");
        var effects = power.userStandEffects;
        var drops = effects.getEffectTargeting(ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get(), victim).orElseThrow();
        effects.removeEffect(drops);
        h.runAfterDelay(12, () -> {
            h.assertTrue(!Magnetism.isMarked(user, victim) && Blood.tier(user, victim) == 0,
                    "A free reactivation became a permanent dry mark");
            power.setStamina(50);
            castNow(user, stand, "entity_magnets");
            h.assertTrue(Magnetism.isMarked(user, victim) && power.getStamina() == 30,
                    "An ordinary dry cast must still cost 20 stamina");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void disassemblyEndsOnRelease(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = summon(h, user);
        start(user, stand, "guard_disassemble");
        h.runAfterDelay(2, () -> {
            h.assertTrue(stand.disassembling(), "Disassembly never started");
            stand.getCurStandAction().onButtonStopHold();
            h.assertTrue(!stand.disassembling(), "Disassembly continued after release");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void exhaustedGuardReleasesBeforeGrinding(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        StandPower power = StandPower.get(user);
        power.skipProgression();
        TombStandEntity stand = summon(h, user);
        var guard = power.getAbility("guard_disassemble");
        power.setStamina(20);
        var held = AbilityInput.keyPressMob(guard, user, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.HOLD);
        h.assertTrue(held != null, "The guard press was refused");
        h.runAfterDelay(3, () -> {
            var action = stand.getCurStandAction();
            h.assertTrue(stand.disassembling() && action != null && held.action == action
                    && AbilityInput.isHeldByKey(user, action), "The guard was not held");
            Arrow shot = new Arrow(EntityType.ARROW, h.getLevel());
            shot.setPos(stand.getBoundingBox().getCenter().add(2.5, 0, 0));
            shot.setDeltaMovement(-2, 0, 0);
            h.getLevel().addFreshEntity(shot);
            power.setStamina(0);
            h.assertTrue(!guard.checkSpecificConditions(power).isPositive(), "Empty stamina allowed a new guard");
            // Advance the Stand before the user's next tick can regenerate any stamina.
            stand.tick();
            h.assertTrue(!stand.disassembling() && action.isOver() && !AbilityInput.isHeldByKey(user, action),
                    "Exhaustion left the guard or its input active");
            h.assertTrue(shot.getDeltaMovement().x == -2 && power.getStamina() == 0,
                    "An unpaid tick ground the arrow or refunded stamina");
            shot.discard();
            power.setStamina(20);
            h.runAfterDelay(2, () -> {
                h.assertTrue(!stand.disassembling() && stand.getCurStandAction() == null,
                        "The old hold resumed when stamina returned");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void magneticPairsPullAndCancel(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow left = SandGameTests.cow(h, 8, 8);
        Cow right = SandGameTests.cow(h, 16, 8);
        Magnetism.mark(user, left);
        Magnetism.mark(user, right);
        h.runAfterDelay(4, () -> {
            h.assertTrue(left.getDeltaMovement().x > 0 && right.getDeltaMovement().x < 0, "Pair did not converge");
            h.assertTrue(Magnetism.snapshot(user).hasUUID("mark1"), "Missing private marker snapshot");
            Magnetism.cancelMarks(user, left);
            h.assertTrue(!Magnetism.isMarked(user, left) && Magnetism.isMarked(user, right), "Wrong mark removed");
            Magnetism.cancelMarks(user, null);
            h.assertTrue(!Magnetism.isMarked(user, right), "Field was not cleared");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void standHarmReleasesOnlyOneMagneticTarget(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow target = SandGameTests.cow(h, 12, 7);
        Cow other = SandGameTests.cow(h, 15, 8);
        double speed = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
        h.assertTrue(Magnetism.mark(user, target) && Magnetism.mark(user, other)
                && Magnetism.coat(user, target) && Magnetism.coat(user, other), "Could not mark and coat both cows");
        h.assertTrue(!Magnetism.select(user, SandGameTests.cow(h, 17, 8))
                && Magnetism.select(user, other) && Magnetism.select(user, target), "Could not bind the three cows");
        h.runAfterDelay(3, () -> {
            h.assertTrue(Magnetism.isMarked(user, target) && Magnetism.bound(user, target)
                    && target.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed, "The field ended before the zero");
            StandNullificationEvent.postStandHarm(target, target, TombOfTheBoomAddon.id("test"));
            h.assertTrue(!Magnetism.isMarked(user, target) && !Magnetism.bound(user, target)
                    && !Magnetism.isChosen(user, target) && target.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed,
                    "The target kept a mark, binding or coat");
            h.assertTrue(Magnetism.isMarked(user, other) && Magnetism.bound(user, other)
                    && other.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed, "The other cow lost its field");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void fieldPullsLooseIronAndArmor(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow victim = SandGameTests.cow(h, 12, 9);
        Cow armored = SandGameTests.cow(h, 15, 9);
        armored.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        ItemEntity item = new ItemEntity(h.getLevel(), victim.getX() - 3, victim.getY() + 0.6, victim.getZ(),
                new ItemStack(Items.IRON_INGOT), 0, 0, 0);
        item.setNoGravity(true);
        h.getLevel().addFreshEntity(item);
        float health = victim.getHealth();
        Magnetism.mark(user, victim);
        h.runAfterDelay(3, () -> h.assertTrue(item.getDeltaMovement().x > 0 && armored.getDeltaMovement().x < 0,
                "Metal and armor should both accelerate inward"));
        h.runAfterDelay(9, () -> {
            h.assertTrue(victim.getHealth() <= health - 3 && item.isAlive(), "The iron failed to strike or was consumed");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void projectilesCurveAndShareIndependently(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        StandPower power = StandPower.get(user);
        power.skipProgression();
        TombAbility guidance = (TombAbility) power.getAbility("projectile_magnets");
        h.assertTrue(guidance.isOn(power), "The guidance skill does not show that it is on");
        Cow mark = SandGameTests.cow(h, 20, 6);
        Cow victim = SandGameTests.cow(h, 12, 10);
        Magnetism.mark(user, mark);
        Arrow curved = arrow(h, user);
        h.runAfterDelay(2, () -> {
            h.assertTrue(curved.getDeltaMovement().x > 0, "Guided arrow did not curve");
            curved.discard();
            Magnetism.toggleShots(user);
            h.assertTrue(!guidance.isOn(power), "The guidance skill still shows that it is on");
            Arrow straight = arrow(h, user);
            h.runAfterDelay(2, () -> h.assertTrue(straight.getDeltaMovement().x == 0, "Aim toggle ignored"));
        });
        h.runAfterDelay(13, () -> {
            h.assertTrue(Magnetism.isMarked(user, victim), "Turning off steering also disabled spread");
            h.succeed();
        });
    }

    private static Arrow arrow(GameTestHelper h, Cow user) {
        Arrow shot = new Arrow(EntityType.ARROW, h.getLevel());
        shot.setOwner(user);
        shot.setPos(user.getX(), user.getY() + 0.7, user.getZ() + 1);
        shot.setNoGravity(true);
        shot.setDeltaMovement(0, 0, 1);
        h.getLevel().addFreshEntity(shot);
        return shot;
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bindingConnectsThenReleases(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow left = SandGameTests.cow(h, 7, 8);
        Cow right = SandGameTests.cow(h, 17, 8);
        h.assertTrue(!Magnetism.select(user, left) && Magnetism.select(user, right), "Expected two selections");
        h.runAfterDelay(3, () -> {
            h.assertTrue(Magnetism.bound(user, left) && left.getDeltaMovement().x > 0
                    && right.getDeltaMovement().x < 0, "The stretched tether has no tension");
            Magnetism.unbind(user, right);
            h.assertTrue(!Magnetism.bound(user, left), "The other endpoint kept the tether");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void sandSlowsThreeAndReleases(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow target = SandGameTests.cow(h, 12, 7);
        double speed = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double jump = target.getAttributeValue(Attributes.JUMP_STRENGTH);
        h.assertTrue(Magnetism.coat(user, target) && Magnetism.coat(user, SandGameTests.cow(h, 15, 8))
                && Magnetism.coat(user, SandGameTests.cow(h, 10, 9))
                && !Magnetism.coat(user, SandGameTests.cow(h, 10, 11)), "Unexpected sand target count");
        h.runAfterDelay(3, () -> {
            h.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed
                    && target.getAttributeValue(Attributes.JUMP_STRENGTH) < jump, "Heavy sand did not slow movement");
            Magnetism.clean(user, target);
            h.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed
                    && target.getAttributeValue(Attributes.JUMP_STRENGTH) == jump, "Sand left a modifier");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 100)
    public static void skitterCatchesAndBinds(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = summon(h, user);
        Cow victim = SandGameTests.cow(h, 12, 18);
        float health = victim.getHealth();
        double ordinary = stand.getMaxRangeForMovement(user);
        start(user, stand, "chase_target");
        h.runAfterDelay(3, () -> h.assertTrue(stand.getMaxRangeForMovement(user) == 16,
                "Autonomous pursuit must reach the full 16 blocks"));
        h.runAfterDelay(85, () -> {
            h.assertTrue(stand.getMaxRangeForMovement(user) == ordinary,
                    "The chase range survived recovery");
            h.assertTrue(victim.getHealth() == health - 2 && Magnetism.bound(user, victim),
                    "Chase did not strike and tether the quarry");
            h.succeed();
        });
    }

    // owner 2026-12-17: the chase keeps its 16 blocks with the server's 8-block melee reach limit on
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40, batch = "tomb_chase_melee_limit")
    public static void chaseKeepsItsReachUnderTheMeleeReachLimit(GameTestHelper h) {
        ModConfigSpec.ConfigValue<Boolean> limit =
                JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "limitMeleeStandReach"));
        boolean before = limit.get();
        limit.set(true);
        Cow user;
        TombStandEntity stand;
        try {
            user = SandGameTests.user(h);
            stand = summon(h, user);
            SandGameTests.cow(h, 12, 18);
            double ordinary = stand.getMaxRangeForMovement(user);
            h.assertTrue(StandMeleeReachQuery.group(stand) == MeleeReachProfile.Group.CLOSE_RANGE && ordinary <= 8,
                    "Outside the chase Tomb of the Boom is a melee Stand held to 8 blocks, got "
                            + StandMeleeReachQuery.group(stand) + " at " + ordinary);
            start(user, stand, "chase_target");
        } catch (RuntimeException | Error e) {
            limit.set(before);
            throw e;
        }
        h.runAfterDelay(3, () -> {
            try {
                h.assertTrue(StandMeleeReachQuery.group(stand) == MeleeReachProfile.Group.NONE
                                && stand.getMaxRangeForMovement(user) == 16,
                        "The chase must keep its own 16 blocks under the melee reach limit, got "
                                + StandMeleeReachQuery.group(stand) + " at " + stand.getMaxRangeForMovement(user));
            } finally {
                limit.set(before);
            }
            h.succeed();
        });
    }
}
