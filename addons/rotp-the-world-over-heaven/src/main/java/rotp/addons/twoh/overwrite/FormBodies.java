package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.function.Predicate;

import com.mojang.logging.LogUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** New bodies of any registered kind, made as the game makes one at a command. Server thread. */
public final class FormBodies {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** The one that is being fitted out. Others come into their worlds on other threads meanwhile. */
    private static final ThreadLocal<Mob> DRESSED = new ThreadLocal<>();

    private FormBodies() {}

    /** Whoever its kind brings along has no part in the change, and no undo would know of him: he does not come. */
    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGHEST, EntityJoinLevelEvent.class, event -> {
            if (event.getLevel().isClientSide()) return;
            var dressed = DRESSED.get();
            if (dressed != null && event.getLevel() == dressed.level()) event.setCanceled(true);
        });
    }

    /**
     * A new body at its place and not in the world yet. A mob has what its spawn egg gives it and what its kind comes into the
     * world with: a bow, a coat, whatever its mod prepares. Where that breaks off or leaves no room for it, it goes without.
     *
     * @param at   where it stands, in blocks
     * @param yaw  in degrees
     * @param fits whether it has room as it is
     * @return null when the kind makes none
     */
    @Nullable
    public static Entity make(ServerLevel level, EntityType<?> type, Vec3 at, float yaw, float pitch, Predicate<Entity> fits) {
        Entity plain = bare(level, type, at, yaw, pitch);
        if (!(plain instanceof Mob mob)) return plain;
        try {
            DRESSED.set(mob);
            try {
                dress(level, mob);
            } finally {
                DRESSED.remove();
            }
            alone(mob);
            // He picked a grown one, as he sees it in the list.
            mob.setBaby(false);
            mob.setHealth(mob.getMaxHealth());
            // Some look for a place of their own.
            place(mob, at, yaw, pitch);
            BornWith.mark(mob);
            if (fits.test(mob)) return mob;
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("{} is made without what its kind is born with", EntityType.getKey(type), failure);
        }
        mob.discard();
        return bare(level, type, at, yaw, pitch);
    }

    @Nullable
    private static Entity bare(ServerLevel level, EntityType<?> type, Vec3 at, float yaw, float pitch) {
        Entity made = type.create(level);
        if (made != null) place(made, at, yaw, pitch);
        return made;
    }

    private static void place(Entity body, Vec3 at, float yaw, float pitch) {
        body.moveTo(at.x, at.y, at.z, yaw, pitch);
        body.setYHeadRot(yaw);
        body.setYBodyRot(yaw);
    }

    private static void dress(ServerLevel level, Mob mob) {
        var egg = SpawnEggItem.byId(mob.getType());
        var data = egg == null ? null : egg.getDefaultInstance().get(DataComponents.ENTITY_DATA);
        if (data != null) EntityType.updateCustomEntityTag(level, null, mob, data);
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null);
    }

    /** It rides on nobody, and nobody on it. */
    private static void alone(Mob mob) {
        var mount = mob.getVehicle();
        mob.stopRiding();
        if (mount != null) mount.discard();
        for (var rider : List.copyOf(mob.getPassengers())) {
            rider.stopRiding();
            rider.discard();
        }
    }
}
