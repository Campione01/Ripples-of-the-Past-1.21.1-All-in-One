package rotp.addons.twoh.client.overwrite.fx;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.BodySize;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The flare of a changed body size ({@link OwFx#flare}; limits\size\HANDOFF-CLIENT.md, its trigger points): the size layer
 * the server syncs through Pehkui is watched on the living bodies near the camera, so every viewer sees the same thing, also
 * when a size runs out by itself.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class SizeFx {
    /** How far from the camera bodies are watched. */
    static final double RANGE = 48;
    /** A size change smaller than this is the easing or a rounding, not a write. */
    static final float NOTICE = 0.01F;

    /** By the body's id the scale it had in the last tick. */
    private static final Map<Integer, Float> SEEN = new HashMap<>();
    @Nullable
    private static ClientLevel seenLevel;

    private SizeFx() {}

    @Nullable
    private static ScaleType type() {
        return ScaleRegistries.SCALE_TYPES.get(BodySize.SCALE_TYPE);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        ScaleType type = type();
        if (level == null || type == null || mc.isPaused()) {
            if (level == null) {
                clear();
            }
            return;
        }
        if (level != seenLevel) {
            clear();
            seenLevel = level;
        }
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        AABB box = new AABB(camera, camera).inflate(RANGE);
        Map<Integer, Float> now = new HashMap<>();
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box)) {
            float scale = type.getScaleData(body).getScale();
            Float was = SEEN.get(body.getId());
            now.put(body.getId(), scale);
            if (was != null && !body.isInvisible() && Math.abs(scale - was) >= NOTICE) {
                OwFx.flare(body);
            }
        }
        SEEN.clear();
        SEEN.putAll(now);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    static void clear() {
        SEEN.clear();
        seenLevel = null;
    }
}
