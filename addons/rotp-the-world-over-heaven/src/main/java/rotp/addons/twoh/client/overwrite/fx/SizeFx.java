package rotp.addons.twoh.client.overwrite.fx;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.BodySize;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The body size's light feedback (limits\size\HANDOFF-CLIENT.md, its trigger points): the size layer the server syncs
 * through Pehkui is watched on the living bodies near the camera, so every viewer sees the same thing. A larger size
 * throws a gold ring outward from the feet, a smaller one draws a silver ring in, a return to ×1 (a restore, an expiry)
 * lets a few pale motes rise; a growth that moved the body (pushed out of blocks) leaves a puff where it stood. A refusal
 * for want of room is the caster's own: a small red ring closing on the crosshair target, else on himself. Vanilla
 * particles only, so the particle setting thins them.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class SizeFx {
    /** How far from the camera bodies are watched. */
    static final double RANGE = 48;
    static final int RING = 16;

    private static final ParticleOptions GOLD = new DustParticleOptions(new Vector3f(0.94F, 0.74F, 0.25F), 1.0F);
    private static final ParticleOptions SILVER = new DustParticleOptions(new Vector3f(0.80F, 0.78F, 0.90F), 1.0F);
    private static final ParticleOptions PALE = new DustParticleOptions(new Vector3f(1.0F, 0.97F, 0.88F), 0.8F);
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(0.86F, 0.14F, 0.18F), 1.0F);

    private record Seen(float scale, Vec3 pos) {}

    private static final Map<Integer, Seen> SEEN = new HashMap<>();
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
        Map<Integer, Seen> now = new HashMap<>();
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box)) {
            float scale = type.getScaleData(body).getScale();
            Seen was = SEEN.get(body.getId());
            now.put(body.getId(), new Seen(scale, body.position()));
            if (was == null || body.isInvisible()) {
                continue;
            }
            SizeChange change = SizeChange.of(was.scale(), scale);
            if (change != SizeChange.NONE) {
                play(level, body, change, was.pos());
            }
        }
        SEEN.clear();
        SEEN.putAll(now);
    }

    private static void play(ClientLevel level, LivingEntity body, SizeChange change, Vec3 before) {
        Vec3 feet = body.position();
        double r = SizeChange.radius(body.getBbWidth());
        double y = feet.y + 0.1;
        for (int i = 0; i < RING; i++) {
            double a = 2.0 * Math.PI * i / RING;
            double cx = Math.cos(a);
            double cz = Math.sin(a);
            switch (change) {
                case GROW -> level.addParticle(GOLD, feet.x + cx * r, y, feet.z + cz * r, cx * 0.12, 0.02, cz * 0.12);
                case SHRINK -> level.addParticle(SILVER, feet.x + cx * r * 1.8, y, feet.z + cz * r * 1.8, -cx * 0.08,
                        0.0, -cz * 0.08);
                case RESTORE -> {
                    if (i % 2 == 0) {
                        level.addParticle(PALE, feet.x + cx * r, y, feet.z + cz * r, 0.0, 0.06, 0.0);
                    }
                }
                default -> {}
            }
        }
        if (change.pushed(before.distanceTo(feet))) {
            for (int i = 0; i < 8; i++) {
                double a = 2.0 * Math.PI * i / 8;
                level.addParticle(ParticleTypes.POOF, before.x + Math.cos(a) * 0.3, before.y + 0.4,
                        before.z + Math.sin(a) * 0.3, 0.0, 0.02, 0.0);
            }
        }
    }

    /** The caster's refusal for want of room: on the body under the crosshair, else on himself. */
    public static void refused() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        Entity at = mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity living
                ? living : mc.player;
        Vec3 feet = at.position();
        double r = SizeChange.radius(at.getBbWidth()) * 1.4;
        for (int i = 0; i < 12; i++) {
            double a = 2.0 * Math.PI * i / 12;
            level.addParticle(RED, feet.x + Math.cos(a) * r, feet.y + at.getBbHeight() * 0.5, feet.z + Math.sin(a) * r,
                    -Math.cos(a) * 0.05, 0.0, -Math.sin(a) * 0.05);
        }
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
