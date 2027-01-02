package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.world.FinishedChunks;

/** Transient per-level projection. The host receipt owns the durable cells and deadlines. */
@EventBusSubscriber(modid = MOD_ID)
public final class CellPinState {
    record Layer(UUID id, String mode, BlockPos cell, long order, long until) {}
    private record Fired(UUID owner, UUID id) {}

    private static final double EDGE = 1.0E-3;
    private static final AttachmentType<CellPinState> PINS = AttachmentType.builder(CellPinState::new).build();
    private static final AttachmentType<Fired> SHOT =
            AttachmentType.builder(() -> new Fired(Util.NIL_UUID, Util.NIL_UUID)).build();
    private final Map<UUID, Map<UUID, Layer>> byMob = new HashMap<>();
    private long order;

    private CellPinState() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, entries -> {
            entries.register(ResourceLocation.fromNamespaceAndPath(MOD_ID, "cell_pins"), PINS);
            entries.register(ResourceLocation.fromNamespaceAndPath(MOD_ID, "cell_shot"), SHOT);
        });
    }

    static CellPinState get(ServerLevel level) {
        return level.getData(PINS);
    }

    long nextOrder() {
        return order + 1;
    }

    @Nullable
    static Layer active(ServerLevel level, UUID mob, String mode, long now) {
        var state = level.getExistingDataOrNull(PINS);
        if (state == null) return null;
        var layers = state.byMob.get(mob);
        if (layers == null) return null;
        Layer latest = null;
        for (Layer layer : layers.values()) {
            if (now < layer.until() && layer.mode().equals(mode) && (latest == null || layer.order() > latest.order())) {
                latest = layer;
            }
        }
        return latest;
    }

    boolean install(UUID id, Map<UUID, Layer> members, long now) {
        boolean reconnect = contains(id);
        boolean live = false;
        for (var entry : members.entrySet()) {
            UUID mob = entry.getKey();
            Layer layer = entry.getValue();
            // An unloaded member remains indexed. Only destruction or expiry removes it.
            if (reconnect && !byMob.getOrDefault(mob, Map.of()).containsKey(id)) continue;
            if (now >= layer.until()) {
                remove(id, Set.of(mob));
                continue;
            }
            order = Math.max(order, layer.order());
            byMob.computeIfAbsent(mob, ignored -> new HashMap<>()).put(id, layer);
            live = true;
        }
        return live;
    }

    boolean remove(UUID id, Set<UUID> members) {
        boolean removed = false;
        for (UUID mob : members) {
            var layers = byMob.get(mob);
            if (layers == null) continue;
            removed |= layers.remove(id) != null;
            if (layers.isEmpty()) byMob.remove(mob);
        }
        return removed;
    }

    boolean contains(UUID id) {
        return byMob.values().stream().anyMatch(layers -> layers.containsKey(id));
    }

    @SubscribeEvent
    public static void destroy(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)
                || mob.getRemovalReason() == null || !mob.getRemovalReason().shouldDestroy()) return;
        var state = level.getExistingDataOrNull(PINS);
        if (state == null) return;
        var ended = state.byMob.remove(mob.getUUID());
        if (ended == null) return;
        for (UUID id : ended.keySet()) {
            if (!state.contains(id)) OverwriteLifecycle.complete(level.getServer(), CellPinProvider.HANDLER, id);
        }
    }

    @SubscribeEvent
    public static void expire(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var state = level.getExistingDataOrNull(PINS);
        if (state == null || state.byMob.isEmpty()) return;
        long now = level.getServer().overworld().getGameTime();
        state.byMob.values().removeIf(layers -> {
            layers.values().removeIf(layer -> now >= layer.until());
            return layers.isEmpty();
        });
    }

    @SubscribeEvent
    public static void pin(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                || !mob.isAlive()) return;
        var layer = active(level, mob.getUUID(), "pin", level.getServer().overworld().getGameTime());
        if (layer == null) return;
        // Constrain only horizontal movement. Larger bodies use the center of the cell.
        double inset = Math.min(0.5, mob.getBbWidth() * 0.5);
        int x = layer.cell().getX();
        int z = layer.cell().getZ();
        double px = Mth.clamp(mob.getX(), x + inset, x + 1 - inset);
        double pz = Mth.clamp(mob.getZ(), z + inset, z + 1 - inset);
        if (px == mob.getX() && pz == mob.getZ()) return;
        if (!fits(level, mob, px, pz)) {
            // A body wider than the cell can rest off center against a wall. Then only its center stays in the cell.
            px = Mth.clamp(mob.getX(), x + EDGE, x + 1 - EDGE);
            pz = Mth.clamp(mob.getZ(), z + EDGE, z + 1 - EDGE);
            if (px == mob.getX() && pz == mob.getZ() || !fits(level, mob, px, pz)) return;
        }
        Vec3 velocity = mob.getDeltaMovement();
        mob.setDeltaMovement(px == mob.getX() ? velocity.x : 0, velocity.y, pz == mob.getZ() ? velocity.z : 0);
        mob.setPos(px, mob.getY(), pz);
        mob.hasImpulse = true;
        mob.hurtMarked = true;
    }

    private static boolean fits(ServerLevel level, Mob mob, double px, double pz) {
        var box = mob.getBoundingBox().move(px - mob.getX(), 0, pz - mob.getZ());
        var min = BlockPos.containing(box.minX, box.minY, box.minZ);
        var max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return level.isInWorldBounds(min) && level.isInWorldBounds(max) && level.getWorldBorder().isWithinBounds(min)
                && level.getWorldBorder().isWithinBounds(max) && FinishedChunks.areReadyForCollision(level, min, max)
                && level.noBlockCollision(mob, box);
    }

    @SubscribeEvent
    public static void fired(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Projectile shot) || shot.tickCount != 0
                || !(shot.getOwner() instanceof Mob owner) || owner.level() != level) return;
        var layer = active(level, owner.getUUID(), "shots", level.getServer().overworld().getGameTime());
        if (layer != null) shot.setData(SHOT, new Fired(owner.getUUID(), layer.id()));
    }

    @SubscribeEvent
    public static void redirect(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile shot) || !(shot.level() instanceof ServerLevel level)) return;
        var fired = shot.getExistingDataOrNull(SHOT);
        if (fired == null) return;
        shot.removeData(SHOT);
        if (DiscoGrid.redirected(shot) || !(shot.getOwner() instanceof Mob owner)
                || !fired.owner().equals(owner.getUUID()) || owner.level() != level) return;
        var layer = active(level, fired.owner(), "shots", level.getServer().overworld().getGameTime());
        if (layer != null && layer.id().equals(fired.id())) {
            DiscoGrid.dropProjectile(level, shot, Vec3.atBottomCenterOf(layer.cell()).add(0, 3, 0));
        }
    }
}
