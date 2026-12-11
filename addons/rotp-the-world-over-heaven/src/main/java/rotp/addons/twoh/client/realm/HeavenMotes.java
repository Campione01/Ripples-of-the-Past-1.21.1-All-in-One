package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Square star dust: in the realm about six a second rise from the glass within ten blocks of the camera (REALM-FX.md 4.3.7),
 * and bursts of it where someone vanished or the Stand blinked away. Drawn here, not as particles, and never synchronised.
 * Each mote shrinks in pixel steps, two texels, one, gone.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenMotes {
    private static final int MAX = 256;
    private static final float PER_TICK = 0.3F;
    private static final float AREA = 10.0F;
    private static final int[] COLORS = {0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xC9A7F0, 0xF4C95D};

    private static final class Mote {
        double x;
        double y;
        double z;
        double vx;
        double vy;
        double vz;
        float age;
        float life;
        int rgb;
    }

    private static final List<Mote> MOTES = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static float carry;

    private HeavenMotes() {}

    static void clear() {
        MOTES.clear();
        carry = 0;
    }

    /** Client tick. {@code gather} pulls the realm's dust toward {@code toward} (the early ending's gathering). */
    static void tick(boolean inRealm, Vec3 camera, float gather, Vec3 toward) {
        if (inRealm) {
            carry += PER_TICK;
            while (carry >= 1.0F) {
                carry -= 1.0F;
                double a = RANDOM.nextDouble() * Math.PI * 2.0;
                double r = Math.sqrt(RANDOM.nextDouble()) * AREA;
                spawn(camera.x + Math.cos(a) * r, HeavenRealm.FLOOR_TOP + 0.05, camera.z + Math.sin(a) * r,
                        0.0, 0.02 + RANDOM.nextDouble() * 0.02, 0.0, 50 + RANDOM.nextInt(41));
            }
        }
        for (int i = MOTES.size() - 1; i >= 0; i--) {
            Mote m = MOTES.get(i);
            m.age += 1.0F;
            if (m.age >= m.life) {
                MOTES.remove(i);
                continue;
            }
            if (gather > 0.0F) {
                double dx = toward.x - m.x;
                double dy = toward.y + 1.0 - m.y;
                double dz = toward.z - m.z;
                double k = 0.08 * gather;
                m.vx += dx * k * 0.1;
                m.vy += dy * k * 0.1;
                m.vz += dz * k * 0.1;
                m.vx *= 0.85;
                m.vy *= 0.85;
                m.vz *= 0.85;
            }
            m.x += m.vx;
            m.y += m.vy;
            m.z += m.vz;
        }
    }

    /** A burst where something vanished or blinked away: {@code count} motes rising and spreading a little. */
    static void burst(Vec3 at, int count, float height, int lifeTicks) {
        for (int i = 0; i < count; i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2.0;
            double s = 0.02 + RANDOM.nextDouble() * 0.03;
            spawn(at.x + Math.cos(a) * 0.2, at.y + RANDOM.nextDouble() * height, at.z + Math.sin(a) * 0.2,
                    Math.cos(a) * s, 0.04 + RANDOM.nextDouble() * 0.04, Math.sin(a) * s, lifeTicks);
        }
    }

    private static void spawn(double x, double y, double z, double vx, double vy, double vz, int life) {
        if (MOTES.size() >= MAX) MOTES.remove(0);
        Mote m = new Mote();
        m.x = x;
        m.y = y;
        m.z = z;
        m.vx = vx;
        m.vy = vy;
        m.vz = vz;
        m.life = life;
        m.rgb = COLORS[RANDOM.nextInt(COLORS.length)];
        MOTES.add(m);
    }

    static void render(MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Vec3 camera, float partial) {
        if (MOTES.isEmpty()) return;
        RenderType type = RenderType.eyes(HeavenRealm.MOTE);
        VertexConsumer out = buffers.getBuffer(type);
        for (Mote m : MOTES) {
            float t = (m.age + partial) / m.life;
            // two texels for the first 60%, one for the next 30%, then gone
            float half = t < 0.6F ? 1.0F / 16.0F : (t < 0.9F ? 0.5F / 16.0F : 0.0F);
            if (half <= 0.0F) continue;
            float light = t < 0.1F ? t / 0.1F : 1.0F;
            float x = (float) (m.x + m.vx * partial - camera.x);
            float y = (float) (m.y + m.vy * partial - camera.y);
            float z = (float) (m.z + m.vz * partial - camera.z);
            HeavenDraw.mote(out, pose, x, y, z, half, m.rgb, light * 0.9F);
        }
        buffers.endBatch(type);
    }
}
