package rotp.addons.tubularbells;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Session-local trails shared by all hunters that sniffed the same body before a handoff.
 * The server owns the routes even when a balloon, its user or its victim leaves a loaded chunk.
 * Each launch still expires on its own original deadline.
 */
@org.jetbrains.annotations.ApiStatus.Internal
public final class ScentTrails {
    ScentTrails() {}
    private static final int WASH_TICKS = 60;
    private static final EquipmentSlot[] SLOTS = EquipmentSlot.values();
    private final Map<UUID, Trail> bodies = new HashMap<>();
    private final Map<UUID, Trail> trails = new HashMap<>();

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ScentTrails::toss);
        NeoForge.EVENT_BUS.addListener(ScentTrails::equipment);
        NeoForge.EVENT_BUS.addListener(ScentTrails::clearHarm);
        NeoForge.EVENT_BUS.addListener(ScentTrails::expire);
    }

    static UUID begin(ServerLevel level, LivingEntity victim, long until) {
        ScentTrails registry = level.getServer().overworld().getData(Scent.TRAILS);
        Trail trail = registry.bodies.get(victim.getUUID());
        if (trail == null || trail.until <= level.getGameTime()) {
            trail = new Trail();
            registry.bodies.put(victim.getUUID(), trail);
            registry.trails.put(trail.id, trail);
        }
        trail.until = until;
        for (EquipmentSlot slot : SLOTS) {
            trail.remember(victim, slot);
        }
        return trail.id;
    }

    @Nullable
    static UUID destination(LivingEntity user, UUID id) {
        ScentTrails registry = existing(user);
        Trail trail = registry == null ? null : registry.trails.get(id);
        // Item scent components are session-only. Never restore a lost scent to the original victim on restart.
        return trail == null ? Util.NIL_UUID : trail.destination;
    }

    @Nullable
    private static ScentTrails existing(LivingEntity living) {
        return living.level() instanceof ServerLevel level
                ? level.getServer().overworld().getExistingDataOrNull(Scent.TRAILS) : null;
    }

    private void divert(UUID victim, Trail trail, UUID destination) {
        bodies.remove(victim);
        trail.destination = destination;
        trail.equipment.clear();
    }

    private static void clearHarm(StandNullificationEvent.Others event) {
        if (!event.sparesHelp()) return;
        LivingEntity victim = event.getTarget();
        ScentTrails registry = existing(victim);
        if (registry != null) registry.wash(victim.getUUID());
    }

    private void wash(UUID victim) {
        Trail trail = bodies.get(victim);
        if (trail != null) divert(victim, trail, Util.NIL_UUID);
    }

    private static void toss(ItemTossEvent event) {
        Player victim = event.getPlayer();
        ScentTrails registry = existing(victim);
        if (registry == null || !victim.isAlive() || event.getEntity().getItem().isEmpty()) return;
        Trail trail = registry.bodies.get(victim.getUUID());
        if (trail != null && trail.until > victim.level().getGameTime()) {
            event.getEntity().setData(Scent.TOSS, victim.getUUID());
        }
    }

    // A drop captured for later insertion has no thrower. Keep its actual source on that entity alone.
    public static void mobDrop(Mob victim, @Nullable ItemEntity item) {
        if (item == null || item.isRemoved() || !(victim.level() instanceof ServerLevel)) return;
        ScentTrails registry = existing(victim);
        if (registry == null) return;
        Trail trail = registry.bodies.get(victim.getUUID());
        ScentDecoy scent = ScentDecoy.on(item.getItem());
        if (trail == null || scent == null || !trail.equipment.containsValue(scent.id())) return;
        item.setData(Scent.TOSS, victim.getUUID());
        if (item.isAddedToLevel()) added(item);
    }

    public static void added(ItemEntity item) {
        if (!(item.level() instanceof ServerLevel level) || !item.hasData(Scent.TOSS)) return;
        UUID victim = item.removeData(Scent.TOSS);
        ScentTrails registry = level.getServer().overworld().getExistingDataOrNull(Scent.TRAILS);
        if (registry == null || item.getItem().isEmpty()) return;
        Trail trail = registry.bodies.get(victim);
        if (trail != null && trail.until > level.getGameTime()) {
            registry.divert(victim, trail, ScentDecoy.mark(item, trail.until));
        }
    }

    private static void equipment(LivingEquipmentChangeEvent event) {
        LivingEntity victim = event.getEntity();
        ScentTrails registry = existing(victim);
        if (registry == null || !victim.isAlive()) return;
        Trail trail = registry.bodies.get(victim.getUUID());
        if (trail == null || trail.until <= victim.level().getGameTime()) return;
        registry.inspect(victim, trail, event.getSlot());
    }

    private void inspect(LivingEntity victim, Trail trail, EquipmentSlot slot) {
        UUID before = trail.equipment.get(slot);
        ScentDecoy after = ScentDecoy.on(victim.getItemBySlot(slot));
        if (after != null && after.id().equals(before)) return;
        if (before != null && slot.isArmor()) {
            // The equipment event reports a copy. Require the real, surviving piece, excluding a break.
            if (ScentDecoy.matches(victim, before) || !victim.level().getEntities(victim,
                    victim.getBoundingBox().inflate(4), entity -> ScentDecoy.matches(entity, before)).isEmpty()) {
                divert(victim.getUUID(), trail, before);
                return;
            }
        }
        trail.remember(victim, slot);
    }

    static void tick(ServerLevel level, LivingEntity victim) {
        ScentTrails registry = existing(victim);
        if (registry == null || registry.bodies.isEmpty() || !victim.isAlive()) return;
        Trail trail = registry.bodies.get(victim.getUUID());
        if (trail == null || trail.until <= level.getGameTime()) return;
        // Also catch armor donned and removed between two vanilla equipment comparisons.
        for (EquipmentSlot slot : SLOTS) {
            if (slot.isArmor() && trail.equipment.containsKey(slot)) {
                registry.inspect(victim, trail, slot);
                if (trail.destination != null) return;
            }
        }
        trail.wetTicks = victim.isInWater() ? trail.wetTicks + 1 : 0;
        if (trail.wetTicks >= WASH_TICKS) registry.wash(victim.getUUID());
    }

    private static void expire(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().overworld();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
        ScentTrails registry = level.getExistingDataOrNull(Scent.TRAILS);
        if (registry == null) return;
        registry.bodies.values().removeIf(trail -> trail.until <= now);
        registry.trails.values().removeIf(trail -> trail.until <= now);
        if (registry.trails.isEmpty()) level.removeData(Scent.TRAILS);
    }

    private static final class Trail {
        final UUID id = UUID.randomUUID();
        final Map<EquipmentSlot, UUID> equipment = new EnumMap<>(EquipmentSlot.class);
        long until;
        int wetTicks;
        @Nullable UUID destination;

        void remember(LivingEntity victim, EquipmentSlot slot) {
            if (!slot.isArmor() && victim instanceof Player) return;
            ItemStack stack = victim.getItemBySlot(slot);
            if (stack.isEmpty()) {
                equipment.remove(slot);
            } else {
                equipment.put(slot, ScentDecoy.mark(stack, until));
            }
        }
    }
}
