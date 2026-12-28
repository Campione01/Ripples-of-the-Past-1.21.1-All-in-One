package rotp.addons.twoh.overwrite.conversion.portal;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.conversion.body.BodyGuest;
import rotp.addons.twoh.overwrite.conversion.body.BodyTouch;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Whom a walking portal takes along. It only tells the game that they stand in this portal; waiting, journey, exit and
 * refusals are the game's own. A client tells it of its own player alone, for the swirl.
 */
public final class PortalPassage {
    private PortalPassage() {}

    /** Nobody leaves the Dark Dimension this way, and the game builds the exit before a refusal can stop it. */
    static boolean isOpen(LivingEntity bearer) {
        return bearer.isAlive() && !bearer.isSpectator() && !bearer.isShiftKeyDown() && !bearer.isPassenger() && !bearer.isVehicle()
                && bearer.level().dimension() != TwohRealm.DIMENSION;
    }

    /** One tick of a bearer; nothing happens at one that is no portal. */
    public static void takeAlong(LivingEntity bearer) {
        PortalForm form = PortalForms.of(bearer);
        if (form == null || !isOpen(bearer)) return;
        PortalSpace space = form.space();
        Vec3 feet = bearer.position();
        float yaw = bearer.getYRot();
        for (Entity other : bearer.level().getEntities(bearer, space.around(feet, yaw), other -> canGo(bearer, other))) {
            if (space.touches(feet, yaw, other.getBoundingBox()) && !isBehindWall(bearer, space, other)) enter(form.kind(), other);
        }
    }

    private static boolean canGo(LivingEntity bearer, Entity other) {
        return (!other.level().isClientSide || other instanceof Player player && player.isLocalPlayer())
                && ((BodyGuest) other).twoh$touchesBlocks() && other.canUsePortal(false) && !BodyTouch.isSentBy(bearer, other)
                && other.getSelfAndPassengers().noneMatch(being -> being instanceof StandEntity || PortalForms.of(being) != null);
    }

    /** One straight line from the bearer's own body, which is never inside a wall, to the nearest point of the other. */
    private static boolean isBehindWall(LivingEntity bearer, PortalSpace space, Entity other) {
        AABB body = other.getBoundingBox();
        Vec3 feet = bearer.position();
        double middle = (Math.max(feet.y + space.bottom(), body.minY) + Math.min(feet.y + space.top(), body.maxY)) / 2;
        Vec3 from = new Vec3(feet.x, Math.min(middle, bearer.getBoundingBox().maxY), feet.z);
        Vec3 to = new Vec3(Mth.clamp(from.x, body.minX, body.maxX), Mth.clamp(from.y, body.minY, body.maxY),
                Mth.clamp(from.z, body.minZ, body.maxZ));
        return bearer.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bearer))
                .getType() != HitResult.Type.MISS;
    }

    private static void enter(PortalForm.Kind kind, Entity traveller) {
        Portal portal = kind.portal();
        PortalProcessor journey = traveller.portalProcess;
        // Two portals at once would each start the other's waiting time anew, so the first one keeps the traveller.
        if (journey != null && journey.isInsidePortalThisTick() && !journey.isSamePortal(portal)) return;
        // As the end portal block does for whoever leaves the End for the first time.
        if (kind == PortalForm.Kind.END && traveller.level().dimension() == Level.END
                && traveller instanceof ServerPlayer player && !player.seenCredits) {
            player.showEndCredits();
            return;
        }
        traveller.setAsInsidePortal(portal, traveller.blockPosition());
    }
}
