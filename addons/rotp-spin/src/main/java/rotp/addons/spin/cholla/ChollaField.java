package rotp.addons.spin.cholla;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.ChollaConfig;
import rotp.core.api.timestop.StoppedTime;

/** Transient, dimension-local index. Only the plants themselves save stock and timers. */
@EventBusSubscriber(modid = SpinAddon.MOD_ID)
public class ChollaField {
    private final Long2ObjectOpenHashMap<Patch> patches = new Long2ObjectOpenHashMap<>();
    private final List<ChollaBlockEntity> broken = new ArrayList<>();

    void finishStrike(ChollaBlockEntity plant) {
        broken.add(plant);
    }

    public static ChollaField get(ServerLevel level) {
        return level.getData(ChollaContent.FIELD);
    }

    void add(ChollaBlockEntity plant) {
        if (plant.isRemoved()) return;
        long key = ChunkPos.asLong(plant.getBlockPos());
        Patch patch = patches.get(key);
        if (patch == null) {
            patch = new Patch();
            patches.put(key, patch);
        }
        if (!patch.plants.contains(plant)) patch.plants.add(plant);
    }

    void remove(ChollaBlockEntity plant) {
        long key = ChunkPos.asLong(plant.getBlockPos());
        Patch patch = patches.get(key);
        if (patch != null && patch.plants.remove(plant) && patch.plants.isEmpty()) patches.remove(key);
    }

    static boolean awake(ServerLevel level, Vec3 point) {
        return level.hasNearbyAlivePlayer(point.x, point.y, point.z, ChollaConfig.ACTIVE_RADIUS.get());
    }

    static boolean active(ServerLevel level) {
        return !level.players().isEmpty() && level.hasData(ChollaContent.FIELD)
                && !get(level).patches.isEmpty() && ChollaConfig.ENABLED.get() && ChollaConfig.ACTIVE_RADIUS.get() > 0;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.hasData(ChollaContent.FIELD)) return;
        ChollaField field = get(level);
        if (active(level)) field.tick(level);
        field.broken.removeIf(plant -> {
            if (!ChollaConfig.ENABLED.get() || !awake(level, plant.center)) return true;
            if (StoppedTime.isStillAt(level, new ChunkPos(plant.getBlockPos()))) return false;
            plant.advance(level);
            return !plant.finishingStrike();
        });
    }

    protected void tick(ServerLevel level) {
        int radius = ChollaConfig.ACTIVE_RADIUS.get();
        long now = level.getGameTime();
        for (var player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            BlockPos pos = player.blockPosition();
            for (int x = (pos.getX() - radius) >> 4; x <= (pos.getX() + radius) >> 4; x++) {
                for (int z = (pos.getZ() - radius) >> 4; z <= (pos.getZ() + radius) >> 4; z++) {
                    long key = ChunkPos.asLong(x, z);
                    Patch patch = patches.get(key);
                    if (patch == null || patch.lastTick == now || !level.shouldTickBlocksAt(key)
                            || StoppedTime.isStillAt(level, new ChunkPos(key))) continue;
                    patch.lastTick = now;
                    patch.tick(level, now % ChollaConfig.SCAN_TICKS.get() == 0);
                }
            }
        }
    }

    void visit(ServerLevel level, AABB area, Consumer<ChollaBlockEntity> action) {
        for (int x = Mth.floor(area.minX) >> 4; x <= Mth.floor(area.maxX) >> 4; x++) {
            for (int z = Mth.floor(area.minZ) >> 4; z <= Mth.floor(area.maxZ) >> 4; z++) {
                long key = ChunkPos.asLong(x, z);
                Patch patch = patches.get(key);
                if (patch == null || !level.shouldTickBlocksAt(key)) continue;
                for (var plant : patch.plants) {
                    if (plant.armed() && awake(level, plant.center)) action.accept(plant);
                }
            }
        }
    }

    @SubscribeEvent
    public static void blast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !active(level)) return;
        Explosion burst = event.getExplosion();
        boolean wind = burst.getDirectSourceEntity() instanceof AbstractWindCharge;
        if (!wind && burst.getBlockInteraction() != Explosion.BlockInteraction.KEEP
                && burst.getBlockInteraction() != Explosion.BlockInteraction.TRIGGER_BLOCK) return;
        Vec3 center = burst.center();
        double radius = wind ? ChollaConfig.WIND.get() : ChollaConfig.BLAST.get();
        if (radius <= 0) return;
        Vec3 motion = wind ? burst.getDirectSourceEntity().getDeltaMovement() : Vec3.ZERO;
        var signal = ChollaVolley.wind(level, center, motion, true);
        get(level).visit(level, new AABB(center, center).inflate(radius), plant -> {
            if (plant.center.distanceToSqr(center) <= radius * radius) plant.offer(signal);
        });
    }

    private static final class Patch {
        final List<ChollaBlockEntity> plants = new ArrayList<>();
        long lastTick = Long.MIN_VALUE;

        void tick(ServerLevel level, boolean scan) {
            List<Entity> nearby = null;
            for (ChollaBlockEntity plant : plants) {
                if (!awake(level, plant.center)) continue;
                if (scan && plant.armed()) {
                    if (nearby == null) nearby = sample(level);
                    var signal = ChollaAirflow.detect(level, plant.center, nearby);
                    if (signal != null) plant.offer(signal);
                }
                plant.advance(level);
            }
        }

        private List<Entity> sample(ServerLevel level) {
            AABB area = new AABB(plants.getFirst().getBlockPos());
            for (int i = 1; i < plants.size(); i++) area = area.minmax(new AABB(plants.get(i).getBlockPos()));
            return level.getEntities((Entity) null, area.inflate(ChollaAirflow.range()), ChollaAirflow::candidate);
        }
    }
}
