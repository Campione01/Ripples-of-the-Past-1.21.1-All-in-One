package rotp.addons.twoh.overwrite.conversion.interop;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MorphStandGameTests {
    private static final double EPSILON = 1.0E-6;

    private MorphStandGameTests() {}

    @GameTest(template = "empty", batch = "twohMorphStand")
    public static void morphIdleStandClearsGhastAndKeepsBatDefault(GameTestHelper helper) {
        var user = ownerInOpenSpace(helper);
        var power = PowerClass.STAND.attachGet(user);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        helper.assertTrue(type.summon(user, power), "Could not summon the test Stand");
        var stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null && stand.isFollowingUser() && stand.offsetFromUser.isIdle(),
                "The summoned Stand did not start as an idle follower");

        float defaultWidth = user.getBbWidth();
        float defaultHeight = user.getBbHeight();
        Vec3 normal = stand.position().subtract(user.position());
        close(helper, stand.offsetFromUser.idleOffset, normal, "Unmorphed idle position");
        double attackReach = StandMeleeReach.maxReach(stand, user, false);
        double remoteReach = stand.getMaxRangeForMovement(user);

        helper.assertTrue(ConversionMorphs.apply(user, EntityType.BAT, false), "Could not apply the bat form");
        helper.assertTrue(user.getBbWidth() < defaultWidth, "The bat did not have a narrower collision box");
        stand.updatePosition(user);
        close(helper, normal, stand.position().subtract(user.position()), "Bat idle position");

        var punch = (EntityActionType) power.getAbility("punch");
        var action = punch.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
        stand.getStandActionComponent().setAction(action, user, SyncType.NO_SYNC);
        helper.assertTrue(stand.getCurStandAction() == action && !action.isOver(), "The test punch was not active");
        // Even an active action that uses the idle relative offset keeps the core's ordinary action scaling.
        stand.offsetFromUser.setOffset(stand.offsetFromUser.idleOffset, StandOffsetFromUser.Rotations.HEAD);
        close(helper, scaled(normal, user.getBbWidth() / defaultWidth, user.getBbHeight() / defaultHeight),
                stand.offsetFromUser.getPosition(user).subtract(user.position()), "Bat action offset");
        stand.getStandActionComponent().setAction(null, user, SyncType.NO_SYNC);
        stand.stopRetraction();

        helper.assertTrue(ConversionMorphs.apply(user, EntityType.GHAST, false), "Could not apply the ghast form");
        helper.assertTrue(user.getBbWidth() == 4.0F && user.getBbHeight() == 4.0F,
                "The ghast did not have its 4 by 4 collision box");
        stand.updatePosition(user);
        Vec3 ghastIdle = scaled(normal, user.getBbWidth() / defaultWidth, user.getBbHeight() / defaultHeight);
        close(helper, ghastIdle, stand.position().subtract(user.position()), "Ghast idle position");
        helper.assertTrue(!stand.getBoundingBox().intersects(user.getBoundingBox()),
                "The following Stand was inside the ghast's collision box");

        stand.setManuallyControlled(true);
        helper.assertTrue(stand.isManuallyControlled() && !stand.isFollowingUser(), "The morphed user lost manual control");
        helper.assertTrue(StandMeleeReach.maxReach(stand, user, false) == attackReach
                && stand.getMaxRangeForMovement(user) == remoteReach, "Morph changed melee or remote reach");
        Vec3 idlePosition = user.position().add(ghastIdle);
        Vec3 outward = ghastIdle.normalize();
        stand.setPos(idlePosition.add(outward.scale(3.0D)));
        stand.setManuallyControlled(false);
        stand.updatePosition(user);
        helper.assertTrue(stand.isBeingRetracted() && stand.getDeltaMovement().dot(outward) < 0,
                "Releasing manual control did not start a return toward the ghast idle position");
        stand.setPos(idlePosition.add(outward));
        helper.assertTrue(!stand.isCloseToUser(), "The return fixture was inside the core's normal arrival radius");
        stand.updatePosition(user);
        helper.assertTrue(!stand.isBeingRetracted() && stand.isFollowingUser(),
                "The Stand did not resume following when it reached the enlarged idle position");
        stand.updatePosition(user);
        close(helper, ghastIdle, stand.position().subtract(user.position()), "Ghast idle position after manual return");

        helper.assertTrue(ConversionMorphs.clear(user), "Could not clear the ghast form");
        stand.updatePosition(user);
        close(helper, normal, stand.position().subtract(user.position()), "Restored idle position");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohMorphStand")
    public static void morphShortRangeStandReturnsFromGhastMovementLimit(GameTestHelper helper) {
        var user = ownerInOpenSpace(helper);
        user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standMovesBeyondEffectiveRange = false;
        var power = PowerClass.STAND.attachGet(user);
        var type = ModStands.STAR_PLATINUM.get();
        power.setStand(type);
        helper.assertTrue(type.summon(user, power), "Could not summon the short-range Stand");
        var stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "The short-range Stand was missing");
        double range = stand.getMaxRangeForMovement(user);
        helper.assertTrue(ConversionMorphs.apply(user, EntityType.GHAST, false), "Could not apply the ghast form");
        Vec3 idlePosition = stand.offsetFromUser.getPosition(user);
        helper.assertTrue(idlePosition.distanceTo(user.position()) > range + 2.0D,
                "The native movement limit did not keep this Stand outside the enlarged arrival radius");

        stand.setManuallyControlled(true);
        stand.move(MoverType.SELF, idlePosition.subtract(stand.position()));
        helper.assertTrue(Math.abs(stand.position().distanceTo(user.position()) - range) < EPSILON
                && !stand.isCloseToUser(), "The Stand did not stop at its ordinary movement range");
        stand.setManuallyControlled(false);
        stand.updatePosition(user);
        helper.assertTrue(stand.isFollowingUser(), "The short-range Stand could not finish returning at its movement limit");
        helper.succeed();
    }

    private static TwohMockPlayer ownerInOpenSpace(GameTestHelper helper) {
        var user = new TwohMockPlayer(helper);
        var origin = helper.absolutePos(BlockPos.ZERO);
        // Keep the large idle offset within the owner's chunk so the core's ticking-chunk fallback cannot mask it.
        user.setPos((origin.getX() & ~15) + 8.5, origin.getY() + 6, (origin.getZ() & ~15) + 8.5);
        user.setYRot(0);
        user.setXRot(0);
        return user;
    }

    private static Vec3 scaled(Vec3 relative, float widthRatio, float heightRatio) {
        return relative.multiply(widthRatio, heightRatio, widthRatio);
    }

    private static void close(GameTestHelper helper, Vec3 expected, Vec3 actual, String subject) {
        helper.assertTrue(expected.distanceTo(actual) < EPSILON, subject + " expected " + expected + " but was " + actual);
    }
}
