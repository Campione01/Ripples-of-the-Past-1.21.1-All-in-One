package rotp.addons.mandom.client.rewind;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.api.client.render.ClientRenderCompatibility;

import rotp.addons.mandom.network.RewindTracePayload;
import rotp.addons.mandom.presentation.RewindTimeline;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The rewinds being echoed right now (afterimages and ground pulse), in a fixed set of preallocated slots: a fifth
 * rewind in the same moment takes the oldest slot.
 */
final class MandomRewindEchoes {
    private static final int SLOTS = 4;
    private static final float LIFETIME = Math.max(RewindTimeline.PULSE_TICKS, RewindTimeline.AFTERIMAGE_TICKS);
    private static final RewindEcho[] ECHOES = new RewindEcho[SLOTS];
    private static long serial;

    static {
        for (int i = 0; i < SLOTS; i++) {
            ECHOES[i] = new RewindEcho();
        }
    }

    private MandomRewindEchoes() {}

    /** The user's own echo waits for his view to land; everyone else's plays at once. */
    static void claim(ClientLevel level, RewindTracePayload payload, double now, boolean self) {
        RewindEcho echo = null;
        for (RewindEcho candidate : ECHOES) {
            if (self && candidate.used && candidate.local) {
                echo = candidate;
                break;
            }
        }
        if (echo == null) {
            for (RewindEcho candidate : ECHOES) {
                if (!candidate.used) {
                    echo = candidate;
                    break;
                }
            }
        }
        if (echo == null) {
            echo = ECHOES[0];
            for (RewindEcho candidate : ECHOES) {
                if (candidate.claimed < echo.claimed) {
                    echo = candidate;
                }
            }
        }
        echo.fill(payload, self, ++serial);
        echo.shaderPack = ClientRenderCompatibility.snapshot().irisShaderPackInUse();
        MandomRewindPulse.scan(level, echo);
        if (!self) {
            echo.start = now;
        }
    }

    static void startLocal(double now) {
        for (RewindEcho echo : ECHOES) {
            if (echo.used && echo.local && Double.isNaN(echo.start)) {
                echo.start = now;
            }
        }
    }

    static void tick(double now) {
        for (RewindEcho echo : ECHOES) {
            if (echo.playing() && now - echo.start > LIFETIME + 1.0F) {
                echo.free();
            }
        }
    }

    static boolean any() {
        for (RewindEcho echo : ECHOES) {
            if (echo.used) {
                return true;
            }
        }
        return false;
    }

    static void render(
            Minecraft minecraft, Camera camera, PoseStack poseStack, double now, MultiBufferSource.BufferSource buffers) {
        ClientLevel level = minecraft.level;
        LocalPlayer viewer = minecraft.player;
        if (level == null || viewer == null) {
            return;
        }
        Vec3 eye = camera.getPosition();
        PoseStack.Pose base = poseStack.last();
        for (RewindEcho echo : ECHOES) {
            if (echo.playing() && now >= echo.start) {
                MandomRewindPulse.render(echo, (float) (now - echo.start), base, eye.x, eye.y, eye.z, buffers);
            }
        }
        for (RewindEcho echo : ECHOES) {
            if (!echo.playing() || now < echo.start) {
                continue;
            }
            Entity entity = level.getEntity(echo.entityId);
            if (entity == null) {
                continue;
            }
            boolean firstPersonSelf = entity == camera.getEntity() && !camera.isDetached();
            MandomRewindAfterimages.render(echo, (float) (now - echo.start), entity, viewer, firstPersonSelf, base,
                    eye.x, eye.y, eye.z, buffers);
        }
    }

    static void reset() {
        for (RewindEcho echo : ECHOES) {
            echo.free();
        }
    }
}
