package rotp.addons.oasis.ground;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Things that lie on soft ground. One with the mark {@link SunkItem} does not tick by itself: both sides move it, and its
 * lifetime stands still; on a client it only goes on turning. Nobody keeps a list, so a loaded or rewound one needs nothing more than its mark.
 */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class SunkenItems {
    /** A heap that goes down at once is not heard thing by thing. */
    private static final int SOUNDS_AT_ONCE = 3;
    private static final double TOUCH_BLOCKS = 0.05;
    private static final double EPSILON = 2.0E-3;

    private SunkenItems() {}

    /** Server: takes in whatever has come to lie on this ground. */
    static void look(ServerLevel level, SoftField field) {
        int sounds = 0;
        for (AABB box : field.boxes()) {
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box, item -> item.onGround() && !item.isNoGravity()
                    && !item.isPassenger() && !item.hasData(OasisAddon.SUNK_ITEM) && field.holds(item.getBoundingBox(), 0)
                    && !TimeStopState.shouldFreezeOnServer(item))) {
                double rest = SoftGround.restBelow(level, item.getBoundingBox(), item.getBbHeight() + OasisSpec.ITEM_UNDER_BLOCKS, field.land);
                if (Double.isNaN(rest) || rest > item.getY() - EPSILON) {
                    continue;
                }
                item.setData(OasisAddon.SUNK_ITEM, new SunkItem(item.position(), rest, true));
                if (sounds++ < SOUNDS_AT_ONCE) {
                    level.playSound(null, item.getX(), item.getY(), item.getZ(), OasisAddon.ITEM_SINK.get(), item.getSoundSource(), 0.5F, 1);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(SunkItem.find(item) instanceof SunkItem sunk)) {
            return;
        }
        if (item.level() instanceof ServerLevel level) {
            sunk = follow(level, item, sunk);
            if (sunk == null) {
                item.removeData(OasisAddon.SUNK_ITEM);
                item.setDeltaMovement(Vec3.ZERO);
                return;
            }
        }
        else {
            ((TurningItem) item).oasis$turnOn();
        }
        event.setCanceled(true);
        double y = sunk.goesDown() ? Math.max(sunk.restY(), item.getY() - OasisSpec.ITEM_SINK_BLOCKS_PER_TICK)
                : Math.min(sunk.surfaceY(), item.getY() + OasisSpec.RISE_BLOCKS_PER_TICK);
        item.setDeltaMovement(Vec3.ZERO);
        item.setPos(item.getX(), y, item.getZ());
    }

    /** @return what holds of it now, or null if the ground has nothing to do with it any more */
    private static SunkItem follow(ServerLevel level, ItemEntity item, SunkItem sunk) {
        Vec3 place = sunk.place();
        boolean moved = Math.abs(item.getX() - place.x) > EPSILON || Math.abs(item.getZ() - place.z) > EPSILON
                || item.getY() > place.y + EPSILON;
        AABB lay = item.getBoundingBox().move(place.subtract(item.position()));
        boolean down = !moved && SunkenBodies.isSoftAt(level, lay, TOUCH_BLOCKS);
        double depth = place.y - item.getY();
        if (moved || !down && depth < EPSILON
                || depth > EPSILON && level.noBlockCollision(null, item.getBoundingBox().deflate(EPSILON / 2))) {
            return null;
        }
        if (down != sunk.goesDown()) {
            sunk = sunk.going(down);
            item.setData(OasisAddon.SUNK_ITEM, sunk);
        }
        return sunk;
    }

    // A rewind puts marks back or takes them off without telling anybody's client.
    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        for (ItemEntity item : SunkenBodies.rewound(event, ItemEntity.class)) {
            item.syncData(OasisAddon.SUNK_ITEM.get());
        }
    }
}
