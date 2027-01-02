package rotp.addons.tomboftheboom.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.addons.tomboftheboom.TombStandEntity;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChainGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;

    private ChainGameTests() {}

    private static void bind(GameTestHelper h, Cow user, Cow first, Cow second) {
        h.assertTrue(!Magnetism.select(user, first) && Magnetism.select(user, second), "Could not bind both ends");
    }

    private static void saturate(GameTestHelper h, Cow user, Cow target) {
        for (int i = 0; i < 3; i++) Blood.volleyHit(user, target);
        h.assertTrue(Blood.tier(user, target) == 3, "Expected three blood stacks");
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 25)
    public static void bloodTightensAnExistingChain(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow left = SandGameTests.cow(h, 8, 8);
        Cow right = SandGameTests.cow(h, 15, 8);
        bind(h, user, left, right);
        h.runAfterDelay(3, () -> {
            h.assertTrue(left.getDeltaMovement().x == 0 && right.getDeltaMovement().x == 0, "Dry slack was too short");
            // Only one target is magnetic, so no magnetic pair can supply the observed impulse.
            saturate(h, user, right);
        });
        h.runAfterDelay(6, () -> {
            h.assertTrue(left.getDeltaMovement().x > 0 && right.getDeltaMovement().x < 0,
                    "Blood on the second endpoint did not tighten the existing chain");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 25)
    public static void saturatedChainPullsSeventyFivePercentHarder(GameTestHelper h) {
        Cow dry = SandGameTests.user(h);
        Cow wet = SandGameTests.user(h);
        wet.setPos(wet.position().add(0, 0, 13));
        Cow dryLeft = SandGameTests.cow(h, 4, 7);
        Cow wetLeft = SandGameTests.cow(h, 4, 12);
        bind(h, dry, dryLeft, SandGameTests.cow(h, 20, 7));
        bind(h, wet, wetLeft, SandGameTests.cow(h, 20, 12));
        saturate(h, wet, wetLeft);
        h.runAfterDelay(2, () -> {
            // Both distances exceed the quartic cap for the entire sample, with identical drag.
            double reference = dryLeft.getDeltaMovement().x;
            h.assertTrue(reference > 0 && Math.abs(wetLeft.getDeltaMovement().x / reference - 1.75) < 0.01,
                    "Saturated pull must add 25 percent per tier after the dry cap");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 260)
    public static void variationPinsOneTargetForTwelveSeconds(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = TombGameTests.summon(h, user);
        StandPower power = StandPower.get(user);
        var bars = power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup.hotbars;
        var slot = bars.getFirst().slots.get(3);
        var variation = slot.get(InputKey.Modifier.SHIFT);
        h.assertTrue(bars.size() == 1 && "magnet_binding".equals(slot.get(null).get(InputMethod.CLICK))
                && variation != null && "ground_pin".equals(variation.get(InputMethod.CLICK)),
                "Slot 4 must bind normally and pin with the remappable Variation key in both schemes");
        Cow target = SandGameTests.cow(h, 12, 8);
        BlockPos floor = new BlockPos(12, 2, 8);
        h.setBlock(floor, Blocks.STONE);
        Vec3 start = target.position();
        user.setShiftKeyDown(false);
        TombGameTests.start(user, stand, variation.get(InputMethod.CLICK));
        h.runAfterDelay(4, () -> {
            h.assertTrue(Magnetism.bound(user, target) && "ground_pin".equals(stand.tombAnimation()),
                    "Variation without sneaking did not pin the first target");
            h.assertTrue(power.isAbilityOnCooldown("magnet_binding") && power.isAbilityOnCooldown("ground_pin"),
                    "The pin must share the binding cooldown");
            move(target, start.add(4, 0, 0));
        });
        h.runAfterDelay(7, () -> {
            h.assertTrue(target.getDeltaMovement().x == 0, "Pin pulled inside its four-block slack");
            move(target, start.add(8, 0, 0));
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(target.getDeltaMovement().x < 0 && Math.abs(target.getDeltaMovement().z) < 0.001,
                    "Pin failed to pull toward the original ground point");
            move(target, start);
        });
        h.runAfterDelay(238, () -> h.assertTrue(Magnetism.bound(user, target), "Pin expired early"));
        h.runAfterDelay(245, () -> {
            h.assertTrue(!Magnetism.bound(user, target), "Pin outlived twelve seconds");
            h.assertBlockPresent(Blocks.STONE, floor);
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void slotFourReclickReleasesAimedOrAll(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = TombGameTests.summon(h, user);
        StandPower power = StandPower.get(user);
        Cow first = SandGameTests.cow(h, 12, 8);
        h.setBlock(new BlockPos(12, 2, 8), Blocks.STONE);
        user.setShiftKeyDown(true);
        TombGameTests.castNow(user, stand, "magnet_binding");
        h.assertTrue(!Magnetism.bound(user, first), "Sneaking alone pinned the first selection");
        move(first, first.position().add(-3, 0, 0));
        Cow second = SandGameTests.cow(h, 12, 8);
        h.runAfterDelay(3, () -> {
            h.assertTrue(Magnetism.isChosen(user, first), "The first selection was lost");
            TombGameTests.castNow(user, stand, "magnet_binding");
            h.assertTrue(Magnetism.bound(user, first) && Magnetism.bound(user, second)
                    && power.isAbilityOnCooldown("ground_pin"), "The second selection failed to bind both ends");
        });
        h.runAfterDelay(16, () -> {
            Cow other = SandGameTests.cow(h, 18, 8);
            h.setBlock(new BlockPos(18, 2, 8), Blocks.STONE);
            h.assertTrue(Magnetism.pin(user, other), "Could not set up a separate pin");
            float before = power.getStamina();
            TombGameTests.castNow(user, stand, "magnet_binding");
            h.assertTrue(!Magnetism.bound(user, first) && !Magnetism.bound(user, second)
                    && Magnetism.bound(user, other), "An aimed reclick must release only the aimed tether");
            h.assertTrue(power.getStamina() == before && !power.isAbilityOnCooldown("magnet_binding"),
                    "Releasing a binding charged a cast");
            user.setXRot(-90);
            TombGameTests.castNow(user, stand, "magnet_binding");
            h.assertTrue(!Magnetism.bound(user, other) && power.getStamina() == before,
                    "An empty reclick must clear all bindings for free");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20)
    public static void pinReleasesWhenSupportIsRemoved(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow target = SandGameTests.cow(h, 12, 8);
        BlockPos floor = new BlockPos(12, 2, 8);
        h.setBlock(floor, Blocks.STONE);
        h.assertTrue(Magnetism.pin(user, target), "Solid floor did not accept a pin");
        h.runAfterDelay(2, () -> {
            h.assertTrue(Magnetism.bound(user, target), "Pin failed to hold on stone");
            h.setBlock(floor, Blocks.AIR);
        });
        h.runAfterDelay(5, () -> {
            h.assertTrue(!Magnetism.bound(user, target), "A broken support left a floating pin");
            h.succeed();
        });
    }

    private static net.neoforged.neoforge.common.ModConfigSpec.DoubleValue setting(Class<?> owner, String name) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return (net.neoforged.neoforge.common.ModConfigSpec.DoubleValue) field.get(null);
        } catch (ReflectiveOperationException missing) {
            throw new AssertionError(missing);
        }
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20)
    public static void bindingsThatCouldNeverHoldAreRefused(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow west = SandGameTests.cow(h, 2, 8);
        Cow east = SandGameTests.cow(h, 23, 8);
        h.assertTrue(!Magnetism.select(user, west) && !Magnetism.select(user, east) && !Magnetism.bound(user, west),
                "Two ends farther apart than the chain can reach were bound");
        // The body is just inside the reach and floats three blocks over its ground point, which is not.
        Cow edge = SandGameTests.cow(h, 12, 12);
        h.setBlock(new BlockPos(12, 2, 12), Blocks.STONE);
        edge.setPos(edge.position().add(0, 3, 0));
        user.setPos(edge.position().add(0, 0, -(rotp.addons.tomboftheboom.ChainConfig.range() - 0.1)));
        h.assertTrue(!Magnetism.pin(user, edge) && !Magnetism.bound(user, edge),
                "A pin took a ground point outside the user's reach");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20)
    public static void theFieldLeavesArmoredSpectatorsAlone(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow victim = SandGameTests.cow(h, 12, 9);
        var watcher = new net.neoforged.neoforge.common.util.FakePlayer(h.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "TombWatcher"));
        watcher.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        watcher.setPos(victim.position().add(3, 0, 0));
        watcher.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        h.assertTrue(h.getLevel().addFreshEntity(watcher), "Could not add the spectator");
        Magnetism.mark(user, victim);
        h.runAfterDelay(3, () -> {
            try {
                h.assertTrue(watcher.getDeltaMovement().lengthSqr() == 0, "The field pulled a spectator in iron");
            } finally {
                watcher.discard();
            }
            h.succeed();
        });
    }

    private static net.minecraft.world.entity.projectile.Arrow sharedArrow(GameTestHelper h, Cow user) {
        var shot = new net.minecraft.world.entity.projectile.Arrow(EntityType.ARROW, h.getLevel());
        shot.setOwner(user);
        shot.setPos(user.getX(), user.getY() + 0.7, user.getZ() + 1);
        shot.setNoGravity(true);
        h.assertTrue(h.getLevel().addFreshEntity(shot), "Could not launch the arrow");
        return shot;
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20)
    public static void aCancelledImpactSpreadsNoMagnetism(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        StandPower.get(user).skipProgression();
        Cow victim = SandGameTests.cow(h, 12, 10);
        var shot = sharedArrow(h, user);
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.ProjectileImpactEvent> guard = event -> {
            if (event.getProjectile() == shot) event.setCanceled(true);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOW, false,
                net.neoforged.neoforge.event.entity.ProjectileImpactEvent.class, guard);
        try {
            h.assertTrue(net.neoforged.neoforge.event.EventHooks.onProjectileImpact(shot,
                    new net.minecraft.world.phys.EntityHitResult(victim)), "The protection did not cancel the hit");
            h.assertTrue(!Magnetism.isMarked(user, victim), "A cancelled hit still magnetised its victim");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(guard);
            shot.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20)
    public static void aReloadedSharingShotStillSpreadsMagnetism(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        StandPower.get(user).skipProgression();
        Cow victim = SandGameTests.cow(h, 12, 10);
        var shot = sharedArrow(h, user);
        var saved = shot.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        shot.discard();
        var restored = new net.minecraft.world.entity.projectile.Arrow(EntityType.ARROW, h.getLevel());
        restored.load(saved);
        h.assertTrue(!net.neoforged.neoforge.event.EventHooks.onProjectileImpact(restored,
                new net.minecraft.world.phys.EntityHitResult(victim)) && Magnetism.isMarked(user, victim),
                "A shot reloaded from disk forgot that it shares magnetism");
        h.succeed();
    }

    // Its own batch: claw marks are switched off for every user while it runs.
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20, batch = "tomb_claw_marks_off")
    public static void clawMarksSwitchedOffEvictNothing(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        var held = new java.util.ArrayList<Cow>();
        for (int i = 0; i < rotp.addons.tomboftheboom.TombConfig.maxMarks(); i++) {
            Cow marked = SandGameTests.cow(h, 6 + i % 12, 8 + i / 12);
            h.assertTrue(Magnetism.mark(user, marked), "Could not fill the marks");
            held.add(marked);
        }
        Cow clawed = SandGameTests.cow(h, 12, 14);
        net.neoforged.neoforge.common.ModConfigSpec.IntValue ticks;
        try {
            var field = rotp.addons.tomboftheboom.TombConfig.class.getDeclaredField("TOUCH_TICKS");
            field.setAccessible(true);
            ticks = (net.neoforged.neoforge.common.ModConfigSpec.IntValue) field.get(null);
        } catch (ReflectiveOperationException missing) {
            throw new AssertionError(missing);
        }
        int previous = ticks.get();
        ticks.set(0);
        try {
            Magnetism.touch(user, clawed);
            h.assertTrue(!Magnetism.isMarked(user, clawed) && held.stream().allMatch(cow -> Magnetism.isMarked(user, cow)),
                    "A switched-off claw mark still replaced a held mark");
        } finally {
            ticks.set(previous);
        }
        h.succeed();
    }

    // Its own batch: the costs are raised for every user while it runs.
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 20, batch = "tomb_exhausted_upkeep")
    public static void chainsAndCoatsFallAwayWhenUpkeepCannotBePaid(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow left = SandGameTests.cow(h, 8, 8);
        Cow right = SandGameTests.cow(h, 15, 8);
        Cow coated = SandGameTests.cow(h, 12, 6);
        bind(h, user, left, right);
        h.assertTrue(Magnetism.coat(user, coated), "Could not coat the fixture");
        Cow pairWest = SandGameTests.cow(h, 10, 6);
        Cow pairEast = SandGameTests.cow(h, 14, 6);
        h.assertTrue(Magnetism.mark(user, pairWest) && Magnetism.mark(user, pairEast), "Could not mark the dry pair");
        var upkeep = setting(rotp.addons.tomboftheboom.ChainConfig.class, "upkeep");
        var coating = setting(rotp.addons.tomboftheboom.TombConfig.class, "COATING_COST");
        var pairing = setting(rotp.addons.tomboftheboom.TombConfig.class, "PAIR_COST");
        double chain = upkeep.get();
        double coat = coating.get();
        double pair = pairing.get();
        upkeep.set(1000.0);
        coating.set(1000.0);
        pairing.set(1000.0);
        StandPower.get(user).setStamina(0);
        h.runAfterDelay(3, () -> {
            try {
                h.assertTrue(pairWest.getDeltaMovement().lengthSqr() == 0 && pairEast.getDeltaMovement().lengthSqr() == 0,
                        "A dry pair pulled although its upkeep could not be paid");
                h.assertTrue(!Magnetism.bound(user, left) && !Magnetism.bound(user, right),
                        "A chain held although its upkeep could not be paid");
                h.assertTrue(!Magnetism.clean(user, coated), "A coat held although its upkeep could not be paid");
            } finally {
                upkeep.set(chain);
                coating.set(coat);
                pairing.set(pair);
            }
            h.succeed();
        });
    }

    private static void move(LivingEntity entity, Vec3 point) {
        entity.setPos(point);
        entity.setDeltaMovement(Vec3.ZERO);
    }

    private static double speed(LivingEntity entity) {
        return entity.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 150)
    public static void chaseTrailSlowsCrossingsThenFades(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = TombGameTests.summon(h, user);
        Cow quarry = SandGameTests.cow(h, 12, 12);
        TombGameTests.start(user, stand, "chase_target");
        h.runAfterDelay(12, () -> {
            Vec3 track = stand.position();
            h.runAfterDelay(42, () -> {
                h.assertTrue(Magnetism.bound(user, quarry), "Chase never reached its quarry");
                Magnetism.unbind(user, quarry);
                move(quarry, track.add(6, 0, 0));
                cross(h, user, track);
            });
        });
    }

    // R778: a field meets the same body every tick, and whoever turns it away pays for every answer: they are only asked.
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 60)
    public static void theMagnetAndTheTrailOnlyAskWhoeverIsProof(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        TombStandEntity stand = TombGameTests.summon(h, user);
        SandGameTests.cow(h, 12, 12);
        TombGameTests.start(user, stand, "chase_target");
        h.runAfterDelay(12, () -> {
            Cow proof = SandGameTests.cow(h, 19, 5);
            Cow witness = SandGameTests.cow(h, 19, 9);
            Cow magnet = SandGameTests.cow(h, 19, 12);
            double normal = speed(proof);
            for (Cow armored : List.of(proof, witness)) {
                armored.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                move(armored, stand.position());
            }
            move(magnet, stand.position().add(3, 0, 0));
            h.assertTrue(Magnetism.mark(user, magnet), "Premise: no magnet beside the trail");
            Refusal refusal = new Refusal(proof);
            var registration = PowerEffectImmunity.register(Refusal.OWNER, 0, refusal);
            PowerEffectImmunity.protect(Refusal.OWNER, proof);
            h.runAfterDelay(4, () -> {
                registration.close();
                h.assertTrue(speed(witness) < normal && witness.getDeltaMovement().horizontalDistanceSqr() > 0,
                        "Premise: both fields must take hold of the other body");
                h.assertTrue(speed(proof) == normal && proof.getDeltaMovement().equals(Vec3.ZERO),
                        "A field took hold of whoever is proof against it");
                h.assertTrue(refusal.tests >= 4 && refusal.commits == 0, "The fields asked " + refusal.tests
                        + " times and were answered " + refusal.commits + " times");
                h.succeed();
            });
        });
    }

    private static final class Refusal implements PowerEffectImmunity.Provider {
        static final ResourceLocation OWNER = TombOfTheBoomAddon.id("gametest_refusal");
        final Cow holder;
        int tests;
        int commits;

        Refusal(Cow holder) { this.holder = holder; }

        @Override public PowerEffectImmunity.Mode mode() { return PowerEffectImmunity.Mode.VOID; }
        @Override public boolean protects(Entity entity) { return entity == holder; }

        @Override public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
            tests++;
            return PowerEffectImmunity.Verdict.VOID;
        }

        @Override public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
            commits++;
            return PowerEffectImmunity.Verdict.VOID;
        }
    }

    private static void cross(GameTestHelper h, Cow user, Vec3 track) {
        double ownerSpeed = speed(user);
        move(user, track);
        h.runAfterDelay(3, () -> {
            h.assertTrue(speed(user) == ownerSpeed, "Caster was slowed by its own trail");
            move(user, track.add(-4, 0, 0));
            Wolf pet = h.spawn(EntityType.WOLF, new BlockPos(4, 3, 4));
            pet.setNoGravity(true);
            pet.setNoAi(true);
            pet.setOwnerUUID(user.getUUID());
            pet.setTame(true, false);
            double petSpeed = speed(pet);
            move(pet, track);
            h.runAfterDelay(3, () -> {
                h.assertTrue(speed(pet) == petSpeed, "Caster's pet was slowed");
                move(pet, track.add(-6, 0, 0));
            });
        });
        Cow crossing = SandGameTests.cow(h, 19, 5);
        double normal = speed(crossing);
        h.runAfterDelay(26, () -> {
            h.assertTrue(speed(crossing) == normal, "Trail slowed a distant target");
            move(crossing, track.add(-1, 0, 0));
            // No-AI fixtures skip travel, so move across the recorded footprint directly.
            crossing.move(MoverType.SELF, new Vec3(1, 0, 0));
        });
        h.runAfterDelay(29, () -> {
            h.assertTrue(Math.abs(speed(crossing) - normal * 0.75) < 0.00001,
                    "Expected crossing speed " + normal * 0.75 + ", got " + speed(crossing));
            move(crossing, track.add(4, 0, 0));
        });
        h.runAfterDelay(51, () -> {
            Cow late = SandGameTests.cow(h, 19, 9);
            double initial = speed(late);
            move(late, track);
            h.runAfterDelay(3, () -> h.assertTrue(speed(late) == initial, "An expired trail still slowed newcomers"));
        });
        h.runAfterDelay(65, () -> h.assertTrue(speed(crossing) < normal, "Slow expired before two seconds"));
        h.runAfterDelay(72, () -> {
            h.assertTrue(speed(crossing) == normal, "Trail left a movement modifier behind");
            h.succeed();
        });
    }
}
