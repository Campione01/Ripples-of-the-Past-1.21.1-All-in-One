package rotp.addons.oasis.building;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.ground.SunkItem;
import rotp.addons.oasis.ground.Sunken;
import rotp.core.api.world.StandingPlaces;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Whoever is where columns move in one tick: nobody has a block in them afterwards who had none before. */
final class Bystanders {
    private static final double CONTACT = 1.0E-5;

    private final ServerLevel level;
    /** Those who had room, and how far the column they stand on goes; 0 for whoever stands on none. */
    private final Map<Entity, Integer> bodies = new LinkedHashMap<>();

    Bystanders(ServerLevel level) {
        this.level = level;
    }

    /**
     * Before a column moves.
     *
     * @param rows how far it rises; below 0 if it goes down
     */
    void look(BlockPos base, ColumnMove column, int rows) {
        AABB place = new AABB(base).expandTowards(0, column.rows(), 0);
        for (Entity body : level.getEntities((Entity) null, place, body -> isBystander(body, base.getY()))) {
            if (bodies.containsKey(body) || hasRoom(body, body.position())) {
                bodies.merge(body, column.carries(body.getY()) ? rows : 0, (one, other) -> Math.abs(one) >= Math.abs(other) ? one : other);
            }
        }
    }

    // Whom the soft ground has it brings up itself, but its wearer's own side only wades in it.
    private static boolean isBystander(Entity body, int groundY) {
        if (body.isRemoved() || body.isPassenger() || body.noPhysics || body.isSpectator() || body instanceof BlockAttachedEntity
                || body instanceof StandEntity || body instanceof Projectile || body instanceof ItemEntity item && SunkItem.find(item) != null) {
            return false;
        }
        return !(body instanceof LivingEntity living) || !(Sunken.find(living) instanceof Sunken sunken)
                || sunken.way() == Sunken.Way.WAIST && living.getEyeY() > groundY;
    }

    /** After all columns of this tick have moved. */
    void settle() {
        bodies.forEach((body, rows) -> {
            // Whoever stands on what goes down falls after it, if nothing comes down on them.
            if (body.isRemoved() || rows <= 0 && hasRoom(body, body.position())) {
                return;
            }
            // One who wades in the column comes to stand on it.
            Vec3 place = rows != 0 ? roomFrom(body, body.getY() + rows, 1) : null;
            if (place == null && !hasRoom(body, body.position())) {
                place = roomFrom(body, body.getY(), level.getHeight());
                if (place == null) {
                    OasisAddon.LOGGER.warn("No free place above {} at {} in {}", body, body.position(), level.dimension().location());
                }
            }
            if (place != null) {
                put(body, place);
            }
        });
        bodies.clear();
    }

    private boolean hasRoom(Entity body, Vec3 feet) {
        return level.noBlockCollision(body, body.getBoundingBox().move(feet.subtract(body.position())).deflate(CONTACT));
    }

    /** The lowest place with room for a body from this height on, at most so many blocks above it. */
    @Nullable
    private Vec3 roomFrom(Entity body, double lowest, int blocks) {
        Vec3 feet = new Vec3(body.getX(), lowest, body.getZ());
        if (hasRoom(body, feet)) {
            return feet;
        }
        double highest = Math.min(lowest + blocks, StandingPlaces.ceiling(level, body.getY()) - body.getBbHeight());
        for (BlockPos.MutableBlockPos cell = BlockPos.containing(feet).mutable(); cell.getY() <= highest; cell.move(Direction.UP)) {
            double floor = level.getBlockFloorHeight(cell);
            feet = new Vec3(feet.x, cell.getY() + (Double.isInfinite(floor) ? 0 : Math.max(0, floor)), feet.z);
            if (feet.y >= lowest && feet.y <= highest && hasRoom(body, feet)) {
                return feet;
            }
        }
        return null;
    }

    private static void put(Entity body, Vec3 feet) {
        body.resetFallDistance();
        if (body instanceof ServerPlayer player) {
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        }
        else {
            body.moveTo(feet.x, feet.y, feet.z);
        }
    }
}
