package rotp.addons.stickyfingers.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stickyfingers.StickyFingersAddon;
import rotp.addons.stickyfingers.entity.DetachedBodyPartEntity;
import rotp.addons.stickyfingers.entity.StickyFingersExtendedPunchEntity;
import rotp.core.api.simulation.EntitySimulations;

@GameTestHolder(StickyFingersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StickyFingersSimulatedCopyGameTests {
    private StickyFingersSimulatedCopyGameTests() {}

    // King Crimson's Epitaph room ticks copies (EntitySimulations), loaded from their entity's saved data under a UUID of
    // their own and never in the level, and replays their removal on the real entity: the copy of a detached part is no
    // part the record lost. A part that is no copy and that the record does not hold still goes.
    @GameTest(template = "empty", batch = "rotp_stfn_simulated_copy", timeoutTicks = 40)
    public static void aSimulatedCopyOfADetachedPartDoesNotTakeItselfAway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ZipperCombatData data = ZipperCombatData.get(level);
        ResourceLocation rule = StickyFingersAddon.id("gametest_simulated_part");
        List<Entity> spawned = new ArrayList<>();
        DetachedBodyPartEntity part = new DetachedBodyPartEntity(StickyFingersAddon.PLAYER_ARM.get(), level);
        try {
            Mob owner = creature(helper, new Vec3(0.5D, 2.0D, 0.5D), spawned);
            Mob target = creature(helper, new Vec3(2.5D, 2.0D, 2.5D), spawned);
            part.moveTo(target.getX(), target.getY() + 0.5D, target.getZ(), 0.0F, 0.0F);
            helper.assertTrue(data.registerDetachedPart(level, owner, target, DetachedPartType.LEFT_ARM, part),
                    "Setup: could not take off the left arm");
            helper.assertTrue(level.addFreshEntity(part), "Setup: could not add the detached part");
            CompoundTag saved = part.saveWithoutId(new CompoundTag());
            DetachedBodyPartEntity copy = loadedUnder(level, part, saved, UUID.randomUUID());
            DetachedBodyPartEntity stale = loadedUnder(level, part, saved, UUID.randomUUID());
            EntitySimulations.register(rule, entity -> entity == copy);
            try {
                copy.tick();
                stale.tick();
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            helper.assertTrue(!copy.isRemoved(),
                    "A copy of a detached part took itself away: its removal is replayed on the real part");
            helper.assertTrue(stale.isRemoved(), "Control: a part the record does not hold stayed");
            helper.assertTrue(!part.isRemoved() && data.isPartActive(part.getUUID()), "The real part or its record went");
        }
        finally {
            EntitySimulations.unregister(rule);
            data.recoverPart(level, part.getUUID(), ZipperCombatCloseReason.RECOVERED);
            part.discard();
            spawned.forEach(Entity::discard);
        }
        helper.succeed();
    }

    // A returning part's copy at its target cannot close the real part's record: recovery of a part the record lacks takes
    // that part away, and the room's lookup of the copy's UUID answers the copy (here: the copy stands in the level under
    // its own UUID). It stays. The real part returning to its target is recovered as before.
    @GameTest(template = "empty", batch = "rotp_stfn_simulated_copy_returning", timeoutTicks = 40)
    public static void aSimulatedCopyOfAReturningPartAtItsTargetStays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ZipperCombatData data = ZipperCombatData.get(level);
        ResourceLocation rule = StickyFingersAddon.id("gametest_simulated_returning_part");
        List<Entity> spawned = new ArrayList<>();
        DetachedBodyPartEntity part = new DetachedBodyPartEntity(StickyFingersAddon.PLAYER_ARM.get(), level);
        try {
            Mob owner = creature(helper, new Vec3(0.5D, 2.0D, 0.5D), spawned);
            Mob target = creature(helper, new Vec3(2.5D, 2.0D, 2.5D), spawned);
            Vec3 atTarget = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
            part.moveTo(atTarget.x, atTarget.y, atTarget.z, 0.0F, 0.0F);
            helper.assertTrue(data.registerDetachedPart(level, owner, target, DetachedPartType.LEFT_ARM, part),
                    "Setup: could not take off the left arm");
            helper.assertTrue(level.addFreshEntity(part), "Setup: could not add the detached part");
            part.startReturning();
            CompoundTag saved = part.saveWithoutId(new CompoundTag());
            DetachedBodyPartEntity copy = loadedUnder(level, part, saved, UUID.randomUUID());
            copy.moveTo(atTarget.x, atTarget.y, atTarget.z, 0.0F, 0.0F);
            helper.assertTrue(copy.isReturning() && level.addFreshEntity(copy),
                    "Setup: the copy does not return or could not stand in the level");
            spawned.add(copy);
            EntitySimulations.register(rule, entity -> entity == copy);
            try {
                copy.tick();
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            helper.assertTrue(!copy.isRemoved(),
                    "A returning copy at its target took itself away: its removal is replayed on the real part");
            helper.assertTrue(data.isPartActive(part.getUUID()) && !part.isRemoved(), "The real part or its record went");
            part.tick();
            helper.assertTrue(part.isRemoved() && !data.isPartActive(part.getUUID()),
                    "Control: the real part at its target was not recovered");
        }
        finally {
            EntitySimulations.unregister(rule);
            data.recoverPart(level, part.getUUID(), ZipperCombatCloseReason.RECOVERED);
            part.discard();
            spawned.forEach(Entity::discard);
        }
        helper.succeed();
    }

    // An extended punch's copy whose owner (the Stand, never a copy in the room by its own UUID) is not found stays, flying or
    // latched on a living target; one that is no copy goes.
    @GameTest(template = "empty", batch = "rotp_stfn_simulated_copy_punch", timeoutTicks = 40)
    public static void aSimulatedCopyOfAnExtendedPunchWhoseOwnerIsNotInTheRoomStays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceLocation rule = StickyFingersAddon.id("gametest_simulated_punch");
        List<Entity> spawned = new ArrayList<>();
        try {
            Mob latched = creature(helper, new Vec3(2.5D, 2.0D, 2.5D), spawned);
            StickyFingersExtendedPunchEntity punch = new StickyFingersExtendedPunchEntity(
                    StickyFingersAddon.STICKY_FINGERS_EXTENDED_PUNCH_ENTITY.get(), level);
            Vec3 air = helper.absoluteVec(new Vec3(1.5D, 12.5D, 1.5D));
            punch.moveTo(air.x, air.y, air.z, 0.0F, 0.0F);
            CompoundTag flying = punch.saveWithoutId(new CompoundTag());
            CompoundTag onTarget = flying.copy();
            onTarget.putUUID("AttachedEntity", latched.getUUID());
            Entity flyingCopy = loadedUnder(level, punch, flying, UUID.randomUUID());
            Entity latchedCopy = loadedUnder(level, punch, onTarget, UUID.randomUUID());
            Entity flyingPlain = loadedUnder(level, punch, flying, UUID.randomUUID());
            Entity latchedPlain = loadedUnder(level, punch, onTarget, UUID.randomUUID());
            EntitySimulations.register(rule, entity -> entity == flyingCopy || entity == latchedCopy);
            try {
                flyingCopy.tick();
                latchedCopy.tick();
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            flyingPlain.tick();
            latchedPlain.tick();
            helper.assertTrue(!flyingCopy.isRemoved(),
                    "A flying punch's copy without its owner went: its removal is replayed on the real punch");
            helper.assertTrue(!latchedCopy.isRemoved(),
                    "A latched punch's copy without its owner went: its removal is replayed on the real punch");
            helper.assertTrue(flyingPlain.isRemoved() && latchedPlain.isRemoved(),
                    "Control: a punch that is no copy stayed without its owner");
        }
        finally {
            spawned.forEach(Entity::discard);
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static <T extends Entity> T loadedUnder(ServerLevel level, T source, CompoundTag saved,
            UUID uuid) {
        CompoundTag copied = saved.copy();
        copied.putUUID("UUID", uuid);
        Entity loaded = source.getType().create(level);
        loaded.load(copied);
        return (T) loaded;
    }

    private static Mob creature(GameTestHelper helper, Vec3 relative, List<Entity> spawned) {
        Mob mob = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(mob != null, "Setup: could not create a zombie");
        Vec3 at = helper.absoluteVec(relative);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Setup: could not add a zombie");
        spawned.add(mob);
        return mob;
    }
}
