package rotp.addons.sexpistols;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.content.revolver.entity.RevolverBulletEntity;
import rotp.addons.sexpistols.content.revolver.state.RevolverSpecialChambers.ShotType;
import rotp.addons.sexpistols.registry.SexPistolsEntities;
import rotp.core.api.simulation.EntitySimulations;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RevolverBulletSimulatedCopyGameTests {
    private RevolverBulletSimulatedCopyGameTests() {}

    /**
     * King Crimson's Epitaph room ticks copies (EntitySimulations), each loaded from its entity's saved data under a UUID
     * of its own and never in the level, and replays what they do on the real entities, a removal too. A bullet's copy
     * finds its shooter's copy, whose UUID has no epoch, while the bullet carries the epoch of its real shooter: that
     * takes no copy away. A bullet of an earlier life of its shooter that is no copy still goes. The template is that
     * of the protection tests, which keeps it out of the add-on suite's run, as theirs.
     */
    @GameTest(templateNamespace = "rotp_revolver_protection", template = "empty", batch = "sexPistolsSimulatedCopy",
            timeoutTicks = 40)
    public static void aSimulatedCopyOfABulletKeepsToItsRealShootersEpoch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Cow shooter = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        ResourceLocation rule = SexPistolsIds.id("gametest_simulated_bullet");
        try {
            shooter.setNoGravity(true);
            // The shooter's death or logout, as the game records it: his bullets of before are stale from then on.
            RevolverBulletEntity.discardOwnedBy(level, shooter.getUUID());
            RevolverBulletEntity bullet = new RevolverBulletEntity(SexPistolsEntities.REVOLVER_BULLET.get(), shooter, level);
            bullet.setPos(shooter.position().add(0.0D, 4.0D, 0.0D));
            bullet.setDeltaMovement(Vec3.ZERO);
            CompoundTag saved = bullet.saveWithoutId(new CompoundTag());
            helper.assertTrue(saved.contains("SexPistolsOwnerEpoch") && !"0".equals(saved.getString("SexPistolsOwnerEpoch")),
                    "Setup: the bullet carries no later epoch of its shooter: " + saved.getString("SexPistolsOwnerEpoch"));

            Cow shooterCopy = EntityType.COW.create(level);
            CompoundTag shooterData = shooter.saveWithoutId(new CompoundTag());
            shooterData.putUUID("UUID", UUID.randomUUID());
            shooterCopy.load(shooterData);
            CompoundTag data = saved.copy();
            data.putUUID("UUID", UUID.randomUUID());
            data.putUUID("Owner", shooterCopy.getUUID());
            data.putUUID("SexPistolsOwner", shooterCopy.getUUID());
            RevolverBulletEntity copy = SexPistolsEntities.REVOLVER_BULLET.get().create(level);
            copy.load(data);
            // what a lookup in the room answers: the shooter's copy
            copy.setOwner(shooterCopy);
            EntitySimulations.register(rule, entity -> entity == copy || entity == shooterCopy);
            try {
                copy.tick();
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            helper.assertTrue(!copy.isRemoved(),
                    "A copy of a bullet went for the epoch of its shooter's copy: its removal is replayed on the real bullet");

            bullet.tick();
            helper.assertTrue(!bullet.isRemoved(), "Control: a bullet of its shooter's present life went");
            RevolverBulletEntity.discardOwnedBy(level, shooter.getUUID());
            bullet.tick();
            helper.assertTrue(bullet.isRemoved(), "Control: a bullet of an earlier life of its shooter stayed");
        }
        finally {
            EntitySimulations.unregister(rule);
            shooter.discard();
        }
        helper.succeed();
    }

    // A piercing shot's copy starting its shot without its owner in the room stays; one that is no copy goes.
    @GameTest(templateNamespace = "rotp_revolver_protection", template = "empty",
            batch = "sexPistolsSimulatedCopyPiercing", timeoutTicks = 40)
    public static void aSimulatedCopyOfAPiercingShotWhoseOwnerIsNotInTheRoomStays(GameTestHelper helper) {
        CompoundTag data = ownerlessBullet(helper, ShotType.PIERCING);
        data.putBoolean("PiercingInitialized", false);
        assertOwnerlessCopyStays(helper, data, helper.absoluteVec(new Vec3(1.5D, 12.5D, 1.5D)),
                new Vec3(0.0D, 0.0D, 0.5D), "a piercing shot");
        helper.succeed();
    }

    // An encirclement shot's copy hitting a wall without its owner in the room stays; one that is no copy goes.
    @GameTest(templateNamespace = "rotp_revolver_protection", template = "empty",
            batch = "sexPistolsSimulatedCopyEncirclementStart", timeoutTicks = 40)
    public static void aSimulatedCopyOfAnEncirclementShotHittingAWallWithoutItsOwnerStays(GameTestHelper helper) {
        BlockPos wall = new BlockPos(1, 2, 3);
        helper.setBlock(wall, Blocks.STONE);
        try {
            CompoundTag data = ownerlessBullet(helper, ShotType.ENCIRCLEMENT);
            assertOwnerlessCopyStays(helper, data, helper.absoluteVec(new Vec3(1.5D, 2.5D, 2.5D)),
                    new Vec3(0.0D, 0.0D, 0.6D), "an encirclement shot hitting a wall");
        }
        finally {
            helper.setBlock(wall, Blocks.AIR);
        }
        helper.succeed();
    }

    // An encirclement's copy going on without its owner in the room stays, its members as they are; one that is no copy
    // ends.
    @GameTest(templateNamespace = "rotp_revolver_protection", template = "empty",
            batch = "sexPistolsSimulatedCopyEncirclementTick", timeoutTicks = 40)
    public static void aSimulatedCopyOfAnEncirclementWhoseOwnerIsNotInTheRoomStays(GameTestHelper helper) {
        CompoundTag data = ownerlessBullet(helper, ShotType.ENCIRCLEMENT);
        data.putBoolean("EncirclementActive", true);
        data.putBoolean("EncirclementMembersReturned", false);
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 12.5D, 1.5D));
        data.putDouble("EncirclementCenterX", at.x);
        data.putDouble("EncirclementCenterY", at.y);
        data.putDouble("EncirclementCenterZ", at.z);
        assertOwnerlessCopyStays(helper, data, at, Vec3.ZERO, "an encirclement");
        helper.succeed();
    }

    // The saved data of a special shot whose owner is in no level (the room's copies are not), with the epoch an owner
    // unknown to the record has.
    private static CompoundTag ownerlessBullet(GameTestHelper helper, ShotType type) {
        RevolverBulletEntity bullet = SexPistolsEntities.REVOLVER_BULLET.get().create(helper.getLevel());
        CompoundTag data = bullet.saveWithoutId(new CompoundTag());
        data.putUUID("SexPistolsOwner", UUID.randomUUID());
        data.putString("SexPistolsOwnerEpoch", "0");
        data.putInt("SexPistolsSpecialShotType", type.ordinal());
        return data;
    }

    private static void assertOwnerlessCopyStays(GameTestHelper helper, CompoundTag data, Vec3 at, Vec3 motion,
            String what) {
        RevolverBulletEntity copy = loadedBullet(helper, data, at, motion);
        RevolverBulletEntity plain = loadedBullet(helper, data, at, motion);
        ResourceLocation rule = SexPistolsIds.id("gametest_simulated_special_shot");
        EntitySimulations.register(rule, entity -> entity == copy);
        try {
            copy.tick();
        }
        finally {
            EntitySimulations.unregister(rule);
        }
        plain.tick();
        helper.assertTrue(!copy.isRemoved(), "A copy of " + what
                + " whose owner is not in the room went: its removal is replayed on the real bullet");
        helper.assertTrue(plain.isRemoved(), "Control: " + what + " that is no copy went on without its owner");
    }

    private static RevolverBulletEntity loadedBullet(GameTestHelper helper, CompoundTag saved, Vec3 at, Vec3 motion) {
        CompoundTag data = saved.copy();
        data.putUUID("UUID", UUID.randomUUID());
        RevolverBulletEntity bullet = SexPistolsEntities.REVOLVER_BULLET.get().create(helper.getLevel());
        bullet.load(data);
        bullet.setPos(at.x, at.y, at.z);
        bullet.setDeltaMovement(motion);
        return bullet;
    }
}
