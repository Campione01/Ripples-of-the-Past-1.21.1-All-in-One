package rotp.addons.tusk.entity;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.tusk.TuskAddon;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class Act3HoleLimit {
    public static final int MAX_HOLES = 10;
    private static final Map<Level, Map<UUID, Set<NailHoleEntity>>> HOLES = new IdentityHashMap<>();

    private Act3HoleLimit() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof NailHoleEntity hole)
                || hole.getAct() != TuskAddon.ACT_3 || hole.isEntryHole()) {
            return;
        }
        LivingEntity owner = hole.getUser();
        if (owner == null) {
            return;
        }

        Set<NailHoleEntity> owned = HOLES.computeIfAbsent(event.getLevel(), level -> new HashMap<>())
                .computeIfAbsent(owner.getUUID(), id -> new HashSet<>());
        owned.removeIf(Entity::isRemoved);
        owned.add(hole);
        while (owned.size() > MAX_HOLES) {
            NailHoleEntity oldest = owned.stream()
                    .min(Comparator.comparingLong(NailHoleEntity::createdAt).thenComparingInt(Entity::getId))
                    .orElseThrow();
            owned.remove(oldest);
            oldest.discard();
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof NailHoleEntity hole) {
            Map<UUID, Set<NailHoleEntity>> byOwner = HOLES.get(event.getLevel());
            if (byOwner != null) {
                byOwner.values().removeIf(owned -> {
                    owned.remove(hole);
                    return owned.isEmpty();
                });
                if (byOwner.isEmpty()) {
                    HOLES.remove(event.getLevel());
                }
            }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        HOLES.remove(event.getLevel());
    }
}
