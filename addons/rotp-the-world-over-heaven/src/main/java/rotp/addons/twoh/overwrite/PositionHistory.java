package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import javax.annotation.Nullable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.net.PositionEchoPayloads;
import rotp.addons.twoh.net.PositionEchoPayloads.Sample;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PositionHistory {
    static final int MAX_AGE = 200;
    private static final int SAMPLES = MAX_AGE + 1;
    private static final Map<LivingEntity, Frame[]> HISTORY = new WeakHashMap<>();

    private static volatile Predicate<LivingEntity> marked = entity -> false;

    private PositionHistory() {}

    public static void configureMarkLookup(Predicate<LivingEntity> lookup) {
        marked = java.util.Objects.requireNonNull(lookup);
    }

    record Frame(long tick, ResourceKey<Level> dimension, Vec3 position, float yaw, float pitch, Vec3 velocity,
                 float bodyYaw, float headYaw, Pose pose, float scale) {}

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!TwohConfig.enabled() || !(event.getEntity() instanceof LivingEntity entity)
                || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        if (entity.isAlive() && ((entity instanceof ServerPlayer player && TheWorldOverHeavenAddon.isTwoh(player))
                || marked.test(entity))) {
            capture(entity, level.getServer().overworld().getGameTime());
        } else if (!HISTORY.isEmpty()) {
            HISTORY.remove(entity);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && !HISTORY.isEmpty()) {
            HISTORY.remove(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        HISTORY.clear();
    }

    static void capture(LivingEntity entity, long tick) {
        var frames = HISTORY.computeIfAbsent(entity, ignored -> new Frame[SAMPLES]);
        frames[Math.floorMod(tick, SAMPLES)] = new Frame(tick, entity.level().dimension(), entity.position(),
                entity.getYRot(), entity.getXRot(), entity.getDeltaMovement(),
                entity.yBodyRot, entity.getYHeadRot(), entity.getPose(), entity.getScale());
    }

    @Nullable
    static Frame at(LivingEntity entity, long tick) {
        Frame[] frames = HISTORY.get(entity);
        if (frames == null) {
            return null;
        }
        Frame frame = frames[Math.floorMod(tick, SAMPLES)];
        return frame != null && frame.tick() == tick && frame.dimension().equals(entity.level().dimension())
                ? frame : null;
    }

    /** Oldest first. Keep the exact rewind frame and skip gaps without inventing intermediate poses. */
    static List<Sample> samples(LivingEntity entity, long now, int ticks) {
        var frames = new ArrayList<Frame>();
        for (int age = ticks; age > 0; age--) {
            var frame = at(entity, now - age);
            if (frame != null) frames.add(frame);
        }
        int count = Math.min(frames.size(), PositionEchoPayloads.MAX_SAMPLES);
        var result = new ArrayList<Sample>(count);
        for (int i = 0; i < count; i++) {
            var frame = frames.get(i * frames.size() / count);
            result.add(new Sample((int) (now - frame.tick()), frame.position(), frame.yaw(), frame.pitch(),
                    frame.bodyYaw(), frame.headYaw(), frame.pose(), frame.scale()));
        }
        return List.copyOf(result);
    }
}
