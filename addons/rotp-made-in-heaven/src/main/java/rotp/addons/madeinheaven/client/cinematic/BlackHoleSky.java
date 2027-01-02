package rotp.addons.madeinheaven.client.cinematic;

import java.io.IOException;

import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The black hole that forms where the sky was (DESIGN B.1 S2-S3): its shadow, photon ring and accretion disk, the stars
 * behind bent around it (program rotp_mih:universe_black_hole), as whole as CinematicTimeline.hole says.
 */
@OnlyIn(Dist.CLIENT)
public final class BlackHoleSky {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ShaderInstance program;

    private BlackHoleSky() {}

    public static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("universe_black_hole"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the universe's black hole; its sky falls back to plain colours.", failure);
        }
    }

    static boolean ready() {
        return UniverseSkyPass.ready(program);
    }

    static boolean draw(Matrix4fc view, Matrix4fc projection, UniverseSkyPass.Mask mask, Vector3fc holeDirection,
            float hole, float seconds) {
        return UniverseSkyPass.draw(program, view, projection, mask, holeDirection, seconds,
                shader -> shader.safeGetUniform("Hole").set(hole));
    }
}
