package rotp.addons.tomboftheboom.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.SandProjectile;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SandGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;

    private SandGameTests() {}

    static Cow cow(GameTestHelper helper, int x, int z) {
        Cow cow = helper.spawn(EntityType.COW, new BlockPos(x, 3, z));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        cow.setYRot(0.0F);
        cow.setYHeadRot(0.0F);
        cow.setXRot(0.0F);
        return cow;
    }

    static Cow user(GameTestHelper helper) {
        Cow user = cow(helper, 12, 3);
        var power = PowerClass.STAND.attachGet(user);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(TombOfTheBoomAddon.STAND.get())).applied()
                && TombOfTheBoomAddon.hasStand(user), "Could not give the fixture cow Tomb of the Boom");
        return user;
    }

    private static List<SandProjectile> fire(GameTestHelper helper, Cow user, boolean blood) {
        float before = user.getHealth();
        helper.assertTrue(blood ? SandProjectile.volley(user, null, true) : SandProjectile.volley(user),
                "Failed to fire the volley");
        List<SandProjectile> shards = helper.getLevel().getEntitiesOfClass(SandProjectile.class,
                user.getBoundingBox().inflate(1), shot -> shot.getOwner() == user);
        helper.assertTrue(shards.size() == 5, "Expected five user-owned shards");
        helper.assertTrue(user.getHealth() == before - (blood ? 1 : 0), "Wrong payment for the entire volley");
        helper.assertTrue(shards.stream().allMatch(s -> s.isBloodLaced() == blood
                && Math.abs(s.getDeltaMovement().length() - 1.8) < 0.0001), "Wrong coating or launch speed");
        double[] angles = shards.stream().map(SandProjectile::getDeltaMovement)
                .mapToDouble(v -> Math.toDegrees(Math.atan2(v.x, v.z))).sorted().toArray();
        for (int i = 0; i < angles.length; i++) {
            helper.assertTrue(Math.abs(angles[i] - (i - 2) * 3.0) < 0.01, "Expected a symmetric 12-degree fan");
        }
        return shards;
    }

    private static SandProjectile center(GameTestHelper helper, Cow user, boolean blood) {
        List<SandProjectile> shots = fire(helper, user, blood);
        for (SandProjectile shot : shots) {
            if (Math.abs(shot.getDeltaMovement().x) > 0.01) shot.discard();
        }
        return shots.stream().filter(s -> !s.isRemoved()).findFirst().orElseThrow();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void sandVolleyMarksOnImpact(GameTestHelper helper) {
        Cow user = user(helper);
        Cow victim = cow(helper, 12, 10);
        float health = victim.getHealth();
        SandProjectile center = center(helper, user, false);
        SandProjectile restored = new SandProjectile(SandProjectile.TYPE.get(), helper.getLevel());
        restored.load(center.saveWithoutId(new CompoundTag()));
        helper.assertTrue(restored.getOwner() == user && !restored.isBloodLaced(), "Reload changed a dry shard");
        helper.runAfterDelay(1, () -> helper.assertTrue(victim.getHealth() == health && !Magnetism.isMarked(user, victim),
                "The mark arrived before the physical projectile"));
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(center.isRemoved() && Math.abs(victim.getHealth() - (health - 2.5F)) < 0.001F,
                    "One needle must deal 2.5 damage and disappear");
            helper.assertTrue(victim.getLastDamageSource() instanceof DamageSourceModified hit
                    && Math.abs(hit.jojo_ripples$knockbackMultiplier() - 0.1F) < 0.001F, "Wrong impact knockback");
            helper.assertTrue(Magnetism.isMarked(user, victim) && Blood.tier(user, victim) == 0,
                    "Dry needles must apply ordinary magnetism without a blood stain");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void sandVolleyStopsAtEighteenBlocks(GameTestHelper helper) {
        Cow user = user(helper);
        Cow far = cow(helper, 12, 22);
        float health = far.getHealth();
        List<SandProjectile> shards = fire(helper, user, false);
        Vec3 start = shards.getFirst().position();
        helper.runAfterDelay(12, () -> {
            // Nine full steps at velocities (1.8, -0.03*t), then only the rest of the 18-block arc.
            double remaining = 18.0;
            for (int tick = 0; tick < 9; tick++) remaining -= Math.hypot(1.8, 0.03 * tick);
            double fraction = remaining / Math.hypot(1.8, 0.27);
            for (SandProjectile shard : shards) {
                Vec3 path = shard.position().subtract(start);
                helper.assertTrue(shard.isRemoved()
                        && Math.abs(path.horizontalDistance() - 1.8 * (9 + fraction)) < 0.001
                        && Math.abs(path.y + 0.03 * (36 + 9 * fraction)) < 0.001,
                        "Wrong gravity or range at the end of the flight");
            }
            helper.assertTrue(far.getHealth() == health && !Magnetism.isMarked(user, far), "A distant victim was struck");
            helper.succeed();
        });
    }

    // The needles fly 18 blocks for a user of size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40, skyAccess = true, batch = "tomb_volley_size")
    public static void sandVolleyFliesByTheUsersBodySize(GameTestHelper helper) {
        Cow user = user(helper);
        user.setXRot(-90.0F);
        for (double size : new double[] {0.5, 1.0, 2.0}) {
            user.getAttribute(Attributes.SCALE).setBaseValue(size);
            helper.assertTrue(SandProjectile.volley(user), "Failed to fire the volley at size " + size);
            List<SandProjectile> shards = helper.getLevel().getEntitiesOfClass(SandProjectile.class,
                    user.getBoundingBox().inflate(3), shot -> shot.getOwner() == user);
            helper.assertTrue(shards.size() == 5, "Expected five user-owned shards, got " + shards.size());
            double expected = 18.0 * Math.sqrt(size);
            for (SandProjectile shard : shards) {
                double flown = 0;
                for (int tick = 0; tick < 40 && !shard.isRemoved(); tick++) {
                    Vec3 before = shard.position();
                    helper.getLevel().tickNonPassenger(shard);
                    flown += shard.position().distanceTo(before);
                }
                helper.assertTrue(shard.isRemoved() && Math.abs(flown - expected) < 0.01,
                        "At size " + size + " a needle flew " + flown + " blocks instead of " + expected);
            }
        }
        user.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void sandVolleyStopsAtSolidCover(GameTestHelper helper) {
        Cow user = user(helper);
        Cow victim = cow(helper, 12, 10);
        float health = victim.getHealth();
        for (int x = 11; x <= 13; x++) {
            for (int y = 3; y <= 4; y++) {
                helper.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
            }
        }
        List<SandProjectile> shards = fire(helper, user, false);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(shards.stream().allMatch(SandProjectile::isRemoved)
                    && victim.getHealth() == health && !Magnetism.isMarked(user, victim),
                    "Solid cover must block every needle and its mark");
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(12, 3, 6));
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(12, 4, 6));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodVolleyPaysOnceAndStacksOnce(GameTestHelper helper) {
        Cow user = user(helper);
        Cow victim = cow(helper, 12, 7);
        victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        victim.setHealth(40);
        List<SandProjectile> shards = fire(helper, user, true);
        SandProjectile restored = new SandProjectile(SandProjectile.TYPE.get(), helper.getLevel());
        restored.load(shards.getFirst().saveWithoutId(new CompoundTag()));
        helper.assertTrue(restored.getOwner() == user && restored.isBloodLaced(), "Reload lost the blood coating");
        helper.assertTrue(Blood.tier(user, victim) == 0, "The blood cost triggered an early splash");
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(shards.stream().allMatch(SandProjectile::isRemoved)
                    && Math.abs(victim.getHealth() - 27.5F) < 0.001F, "All five hits must deal damage");
            helper.assertTrue(Blood.tier(user, victim) == 1 && Magnetism.isMarked(user, victim),
                    "The first fan must apply one blood stack and magnetize the victim");
            fire(helper, user, true);
        });
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(Blood.tier(user, victim) == 2, "A second volley must get its own blood stack");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodVolleyMarksEachVictimSeparately(GameTestHelper helper) {
        Cow user = user(helper);
        Cow left = cow(helper, 11, 14);
        Cow right = cow(helper, 13, 14);
        fire(helper, user, true);
        helper.runAfterDelay(10, () -> {
            for (Cow victim : List.of(left, right)) {
                helper.assertTrue(victim.getHealth() < victim.getMaxHealth() && Blood.tier(user, victim) == 1,
                        "One victim consumed another victim's blood stack");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodVolleyRefusesLethalPayment(GameTestHelper helper) {
        Cow user = user(helper);
        user.setHealth(1.5F);
        helper.assertTrue(!SandProjectile.volley(user, null, true) && user.getHealth() == 1.5F
                && helper.getLevel().getEntitiesOfClass(SandProjectile.class, user.getBoundingBox().inflate(1)).isEmpty(),
                "An unaffordable volley spent health or spawned a shard");
        user.setHealth(2.0F);
        fire(helper, user, true).forEach(SandProjectile::discard);
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void aBloodVolleyStoppedAtSpawnCostsNoBlood(GameTestHelper helper) {
        Cow user = user(helper);
        float health = user.getHealth();
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> guard = event -> {
            if (event.getEntity() instanceof SandProjectile shard && shard.getOwner() == user) event.setCanceled(true);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, false,
                net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, guard);
        try {
            helper.assertTrue(!SandProjectile.volley(user, null, true) && user.getHealth() == health,
                    "A volley that never left still cost blood");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(guard);
        }
        helper.succeed();
    }

    private static void checkFirstStep(GameTestHelper helper, Cow user, boolean blood, double expectedAngle) {
        SandProjectile shot = center(helper, user, blood);
        Vec3 start = shot.position();
        Vec3 heading = shot.getDeltaMovement().normalize();
        // Execute one real projectile tick before moving the same marked target across the radius.
        shot.tick();
        Vec3 step = shot.position().subtract(start);
        double cosine = Math.clamp(heading.dot(step.normalize()), -1.0, 1.0);
        helper.assertTrue(Math.abs(Math.toDegrees(Math.acos(cosine)) - expectedAngle) < 0.001
                        && Math.abs(step.length() - 1.8) < 0.001 && (expectedAngle == 0 || step.x > 0),
                "Wrong first turn or speed for the target's mark and distance");
        shot.discard();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodVolleyTurnsOnlyTowardNearbyMarks(GameTestHelper helper) {
        Cow user = user(helper);
        Cow target = cow(helper, 17, 9);
        checkFirstStep(helper, user, true, 0);
        Magnetism.mark(user, target);
        checkFirstStep(helper, user, false, 0);
        checkFirstStep(helper, user, true, 6);
        target.setPos(target.position().add(0, 0, 1));
        checkFirstStep(helper, user, true, 0);
        target.setPos(target.position().subtract(0, 0, 1));
        Blood.volleyHit(user, target);
        Magnetism.cancelMarks(user, target);
        helper.assertTrue(!Magnetism.isMarked(user, target) && Blood.tier(user, target) == 1,
                "Expected a blood stain without active magnetism");
        checkFirstStep(helper, user, true, 6);
        helper.succeed();
    }
}
