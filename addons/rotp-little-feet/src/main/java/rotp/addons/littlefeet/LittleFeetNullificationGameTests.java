package rotp.addons.littlefeet;

import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.littlefeet.scale.LittleFeetScaleService;
import rotp.addons.littlefeet.scale.LittleFeetScaleTypes;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(LittleFeetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LittleFeetNullificationGameTests {
    // Own batch: the nullification sweeps the box of everything in it, so no other test's cell may stand inside.
    private static final String BATCH = "rotp_littlefeet_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private LittleFeetNullificationGameTests() {}

    // R773 LF1: a creature another owner shrank, and a user who shrank himself, are back at their size, and the grown
    // creature leaves the wall it is in; a creature out of the box and one the caster shrank stay small and leased.
    @GameTest(template = "empty", timeoutTicks = 40, batch = BATCH)
    public static void anotherOwnersShrinkEndsAndTheGrownCreatureLeavesTheWall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // above the test's own barrier blocks, so the free air and the one ceiling block are the fixture's
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 6.0D, 1.5D));
        double chunkOffset = centre.x - Math.floor(centre.x / 16.0D) * 16.0D;
        double farX = chunkOffset < 8.0D ? centre.x + 4.0D : centre.x - 4.0D;
        BlockPos ceiling = BlockPos.containing(centre).above();
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "LFNullifyUser"));
        Cow inWall = cow(level, centre);
        Cow outside = cow(level, new Vec3(farX, centre.y, centre.z));
        Cow castersOwn = cow(level, centre);
        try {
            level.setBlock(ceiling, Blocks.STONE.defaultBlockState(), 3);
            user.setPos(centre.x, centre.y, centre.z);
            user.setNoGravity(true);
            level.addNewPlayer(user);
            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(LittleFeetAddon.LITTLE_FEET.get()))
                            .status() == StandPowerTransitions.Status.APPLIED,
                    "Fixture: Little Feet was not granted");
            LittleFeetScaleService.setSelfSmall(user);
            shrinkBy(user, inWall);
            shrinkBy(user, outside);
            shrinkBy(caster, castersOwn);
            helper.assertTrue(small(user) && small(inWall) && small(outside) && small(castersOwn)
                            && LittleFeetScaleService.isOwnedTarget(inWall),
                    "Fixture: the shrinks did not go on");
            helper.assertTrue(level.noCollision(inWall),
                    "Fixture: the small cow does not fit where it stands: " + inWall.getBoundingBox());
            helper.assertTrue(!level.noCollision(inWall, inWall.getType().getDimensions().makeBoundingBox(inWall.position())),
                    "Fixture: the grown cow would fit where the small one stands: " + inWall.position());
            Vec3 before = inWall.position();

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!LittleFeetScaleService.isOwnedTarget(inWall) && !small(inWall),
                    "The creature another owner shrank is still small or leased");
            helper.assertTrue(level.noCollision(inWall) && inWall.getBoundingBox().getYsize() > 1.0D
                            && !inWall.position().equals(before),
                    "The grown creature was not moved out of the wall: " + inWall.getBoundingBox());
            helper.assertTrue(!small(user),
                    "The other user's own shrink is still on: " + scale(user));
            helper.assertTrue(LittleFeetScaleService.isOwnedTarget(outside) && small(outside),
                    "A creature out of the box was let go");
            helper.assertTrue(LittleFeetScaleService.isOwnedTarget(castersOwn) && small(castersOwn),
                    "The caster's own shrink ended");
        }
        finally {
            level.setBlock(ceiling, Blocks.AIR.defaultBlockState(), 3);
            for (LivingEntity creature : new LivingEntity[] {inWall, outside, castersOwn}) {
                LittleFeetScaleService.clearEntity(creature);
                creature.discard();
            }
            LittleFeetScaleService.clearEntity(caster);
            LittleFeetScaleService.clearEntity(user);
            level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    // A nullification of one target frees that target of another's cut, whoever nullifies, itself too; its own cut on
    // somebody else and its own shrink stay.
    @GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_littlefeet_target_nullification")
    public static void aFreedTargetGrowsBackAndKeepsWhatIsItsOwn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 6.0D, 1.5D));
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        Zombie other = EntityType.ZOMBIE.create(level);
        other.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        Cow target = cow(level, at);
        Cow held = cow(level, at);
        try {
            shrinkBy(other, target);
            shrinkBy(target, held);
            helper.assertTrue(small(target) && small(held), "Fixture: the shrinks did not go on");

            StandNullificationEvent.postStandTarget(caster, target, DISABLER);
            helper.assertTrue(!LittleFeetScaleService.isOwnedTarget(target) && !small(target),
                    "The target of another user's nullification is still small or leased: " + scale(target));
            helper.assertTrue(LittleFeetScaleService.isOwnedTarget(held) && small(held),
                    "The target's own cut on another creature ended");

            shrinkBy(other, target);
            LittleFeetScaleService.setSelfSmall(target);
            helper.assertTrue(LittleFeetScaleService.isOwnedTarget(target) && small(target),
                    "Fixture: the second shrinks did not go on");

            StandNullificationEvent.postStandTarget(target, target, DISABLER);
            helper.assertTrue(!LittleFeetScaleService.isOwnedTarget(target),
                    "One who nullifies for itself is still leased by the other owner");
            helper.assertTrue(small(target), "The target's own shrink ended: " + scale(target));
            helper.assertTrue(LittleFeetScaleService.isOwnedTarget(held) && small(held),
                    "The nullifier's own cut on another creature ended");

            LittleFeetScaleService.setSelfNormal(target);
            helper.assertTrue(!small(target), "The other owner's cut still counts under the own shrink: " + scale(target));
        }
        finally {
            for (LivingEntity creature : new LivingEntity[] {target, held}) {
                LittleFeetScaleService.clearEntity(creature);
                creature.discard();
            }
            LittleFeetScaleService.clearEntity(caster);
            LittleFeetScaleService.clearEntity(other);
        }
        helper.succeed();
    }

    // A creature the caster's lease also cuts keeps the size the cuts share; the caller hears "back at its size" only of a
    // creature that was smaller and is back: not of one a lease had not cut yet, nor of a self-shrunk user a cut still holds.
    @GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_littlefeet_release_report")
    public static void aCastersSurvivingCutKeepsTheSizeAndOnlyARealReturnIsReported(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        Zombie other = EntityType.ZOMBIE.create(level);
        other.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        Cow shared = cow(level, at);
        Cow pending = cow(level, at);
        Cow selfSmall = cow(level, at);
        Predicate<UUID> casters = id -> id.equals(caster.getUUID());
        try {
            LittleFeetScaleService.shrinkAfterHit(caster, shared);
            shrinkBy(other, shared);
            boolean sharedBack = LittleFeetScaleService.releaseResizedByOthers(shared, casters);
            helper.assertTrue(LittleFeetScaleService.isOwnedTarget(shared) && small(shared),
                    "The caster's cut went with the other owner's: leased " + LittleFeetScaleService.isOwnedTarget(shared)
                            + ", scale " + scale(shared));
            helper.assertTrue(!sharedBack, "A creature the caster's cut still holds was reported back at its size");

            LittleFeetScaleService.shrinkAfterHit(other, pending);
            helper.assertTrue(!small(pending), "Fixture: the hit cut at once");
            helper.assertTrue(!LittleFeetScaleService.releaseResizedByOthers(pending, casters)
                            && !LittleFeetScaleService.isOwnedTarget(pending),
                    "A lease that had not cut yet was reported as a size given back, or stayed");

            shrinkBy(caster, selfSmall);
            LittleFeetScaleService.setSelfSmall(selfSmall);
            helper.assertTrue(scale(selfSmall) <= LittleFeetScaleService.MIN_SCALE + 1.0E-4F,
                    "Fixture: the self shrink did not go on: " + scale(selfSmall));
            boolean selfBack = LittleFeetScaleService.releaseResizedByOthers(selfSmall, casters);
            helper.assertTrue(!selfBack && LittleFeetScaleService.isOwnedTarget(selfSmall) && small(selfSmall),
                    "A self-shrunk user the caster's cut still holds was reported back at his size: reported "
                            + selfBack + ", scale " + scale(selfSmall));
        }
        finally {
            for (LivingEntity creature : new LivingEntity[] {shared, pending, selfSmall}) {
                LittleFeetScaleService.clearEntity(creature);
                creature.discard();
            }
            LittleFeetScaleService.clearEntity(caster);
            LittleFeetScaleService.clearEntity(other);
        }
        helper.succeed();
    }

    private static Cow cow(ServerLevel level, Vec3 at) {
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        level.addFreshEntity(cow);
        return cow;
    }

    private static void shrinkBy(LivingEntity owner, Cow target) {
        LittleFeetScaleService.shrinkAfterHit(owner, target);
        // Seed the cut at its minimum without marking the cow as a self-shrunk user.
        var scale = LittleFeetScaleTypes.scale().getScaleData(target);
        scale.setScale(LittleFeetScaleService.MIN_SCALE);
        scale.tick();
        target.refreshDimensions();
    }

    private static float scale(LivingEntity entity) {
        return LittleFeetScaleTypes.scale().getScaleData(entity).getTargetScale();
    }

    private static boolean small(LivingEntity entity) {
        return scale(entity) < 1.0F;
    }
}
