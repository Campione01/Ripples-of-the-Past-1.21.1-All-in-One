package rotp.addons.tusk.client.hole;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.SurfacePath;
import rotp.addons.tusk.network.TuskRecallVisualPayload;
import rotp.core.client.util.functions.ClientUtil;

/** The recall warp: the entity shrinks into the hole and grows out at the landing (0.8.0 HoleRecallVisuals). */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class HoleRecallVisuals {
    private static final Map<Integer, TuskRecallVisualPayload> ACTIVE = new HashMap<>();
    private static ClientLevel level;

    public record Transform(Vec3 offset, float scale) {}

    private HoleRecallVisuals() {}

    public static void receive(TuskRecallVisualPayload payload) {
        ClientLevel world = Minecraft.getInstance().level;
        if (level != world) {
            ACTIVE.clear();
            level = world;
        }
        if (payload.started() < 0L) {
            ACTIVE.remove(payload.entityId());
        } else if (world != null) {
            ACTIVE.put(payload.entityId(), payload);
        }
    }

    public static boolean selfWarpEmerging(Entity entity) {
        TuskRecallVisualPayload active = ACTIVE.get(entity.getId());
        if (active == null || !active.selfWarp() || entity.level() != level) {
            return false;
        }
        long age = level.getGameTime() - active.started();
        return age >= 6L && age < 14L;
    }

    private static float smooth(float x) {
        return x * x * (3.0F - 2.0F * x);
    }

    @Nullable
    public static Transform transform(Entity entity, float partial) {
        if (entity.level() != level) {
            return null;
        }
        TuskRecallVisualPayload active = ACTIVE.get(entity.getId());
        if (active == null) {
            return null;
        }
        float age = level.getGameTime() - active.started() + partial;
        if (age < 0.0F || age >= 12.0F) {
            return null;
        }
        Vec3 actual = entity.getPosition(partial);
        Vec3 position;
        float scale;
        if (age < 6.0F) {
            float t = smooth(age / 6.0F);
            Vec3 source = level.getEntity(active.holeId()) instanceof NailHoleEntity hole && !hole.isRemoved()
                    ? hole.getPosition(ClientUtil.partialTick(hole)) : active.source();
            position = actual.lerp(source, t);
            scale = 1.0F - 0.98F * t;
        } else {
            float p = (age - 6.0F) / 6.0F;
            float t = smooth(p);
            NailHoleEntity exit = level.getEntity(active.entryId()) instanceof NailHoleEntity hole && !hole.isRemoved()
                    ? hole : null;
            boolean fromHole = active.selfWarp() && exit != null;
            Vec3 point = fromHole ? exit.getPosition(ClientUtil.partialTick(exit)) : active.entry();
            Vec3 lift = fromHole ? SurfacePath.normal(exit.getSurfaceNormal()) : new Vec3(0.0, 1.0, 0.0);
            position = point.lerp(active.landing(), t).add(lift.scale(Math.sin(Math.PI * p) * 0.45));
            scale = 0.02F + 0.98F * t;
        }
        return new Transform(position.subtract(actual), scale);
    }

    /** 0.8.0 moved the whole entity render (HoleRecallRenderMixin): here inside the living render's own scope. */
    public static void place(Entity entity, float partial, PoseStack stack) {
        Transform transform = transform(entity, partial);
        if (transform == null) {
            return;
        }
        stack.translate(transform.offset().x, transform.offset().y, transform.offset().z);
        stack.scale(transform.scale(), transform.scale(), transform.scale());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world != level) {
            ACTIVE.clear();
            level = world;
        }
        if (world != null) {
            ACTIVE.values().removeIf(active -> world.getGameTime() - active.started() > 14L);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        level = null;
    }
}
