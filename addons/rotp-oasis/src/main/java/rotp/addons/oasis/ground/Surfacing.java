package rotp.addons.oasis.ground;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.core.api.world.StandingPlaces;

/** The one way out of the ground, for whatever reason it hardens. Server only. */
public final class Surfacing {
    /** Above this he rather goes back to where he last stood than on through a mountain. */
    private static final int NEAR_BLOCKS = 24;
    /** Nobody is moved home for less. */
    private static final double HOME_BLOCKS = 0.01;

    private Surfacing() {}

    /** Forgets the body and, if it is in the ground, puts it on the nearest free place; one with a home goes there from below it. */
    static void bringUp(LivingEntity body) {
        Sunken sunken = Sunken.find(body);
        Vec3 lastFree = sunken != null ? sunken.lastFree : null;
        Vec3 home = sunken != null ? sunken.home : null;
        // From here on the body feels the blocks as they are.
        body.removeData(OasisAddon.SUNKEN);
        Level level = body.level();
        boolean goesHome = home != null && body.getY() < home.y - HOME_BLOCKS && fits(body, home);
        if (!goesHome && fits(body, body.position())) {
            return;
        }
        Vec3 place = goesHome ? home : above(body, NEAR_BLOCKS);
        // Not into lava or fire if he last stood somewhere better.
        if (lastFree != null && (place == null || burns(body, place) && !burns(body, lastFree)) && fits(body, lastFree)) {
            place = lastFree;
        }
        if (place == null) {
            place = above(body, level.getMaxBuildHeight() - body.getBlockY());
        }
        if (place == null) {
            OasisAddon.LOGGER.warn("No free place above {} at {} in {}", body, body.position(), level.dimension().location());
            return;
        }
        body.setDeltaMovement(Vec3.ZERO);
        body.resetFallDistance();
        if (body instanceof ServerPlayer player && player.connection != null && !player.hasDisconnected()) {
            player.connection.teleport(place.x, place.y, place.z, player.getYRot(), player.getXRot());
        }
        else {
            body.moveTo(place.x, place.y, place.z);
        }
    }

    private static Vec3 above(LivingEntity body, int blocks) {
        BlockPos.MutableBlockPos pos = body.blockPosition().mutable();
        int ceiling = StandingPlaces.ceiling(body.level(), body.getY());
        for (int i = 0; i <= blocks && pos.getY() < ceiling; i++, pos.move(0, 1, 0)) {
            double floor = body.level().getBlockFloorHeight(pos);
            if (Double.isInfinite(floor)) {
                floor = 0;
            }
            Vec3 feet = new Vec3(body.getX(), pos.getY() + Math.max(0, floor), body.getZ());
            if (feet.y >= body.getY() && feet.y + body.getBbHeight() <= ceiling && fits(body, feet)) {
                return feet;
            }
        }
        return null;
    }

    private static boolean fits(LivingEntity body, Vec3 feet) {
        return body.level().noBlockCollision(body, boxAt(body, feet));
    }

    private static boolean burns(LivingEntity body, Vec3 feet) {
        return body.level().getBlockStates(boxAt(body, feet))
                .anyMatch(state -> state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE));
    }

    private static AABB boxAt(LivingEntity body, Vec3 feet) {
        return body.getBoundingBox().move(feet.subtract(body.position())).deflate(1.0E-5);
    }
}
