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
 * The Big Bang (DESIGN B.1 S4): from the point the void collapsed to, a fireball fills the sky and cools into the first
 * stars (program rotp_mih:universe_big_bang), as far as CinematicTimeline.bigBang says. Its white peak, where the cut
 * falls, is the overlay's white-out over everything.
 */
@OnlyIn(Dist.CLIENT)
public final class BigBangSky {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ShaderInstance program;

    private BigBangSky() {}

    public static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("universe_big_bang"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the universe's Big Bang; its sky falls back to plain colours.", failure);
        }
    }

    static boolean ready() {
        return UniverseSkyPass.ready(program);
    }

    static boolean draw(Matrix4fc view, Matrix4fc projection, UniverseSkyPass.Mask mask, Vector3fc holeDirection,
            float bang, float seconds) {
        return UniverseSkyPass.draw(program, view, projection, mask, holeDirection, seconds,
                shader -> shader.safeGetUniform("Bang").set(bang));
    }
}
