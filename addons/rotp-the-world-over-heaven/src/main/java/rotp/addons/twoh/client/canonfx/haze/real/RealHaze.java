package rotp.addons.twoh.client.canonfx.haze.real;

import java.util.List;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.addons.twoh.client.canonfx.haze.HazeLayer;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;

/**
 * The realistic version of the Haze film (CANON-FX.md 12.4.4): a scattering membrane over the eyes, in the GUI layer
 * under every HUD element, the same with any shader pack. HazeLayer keeps the classic film's timing and calls
 * {@link #render} instead of drawing while this draws. Not part of the frame's batch: it is drawn over the finished
 * frame by {@link RealHazePass}, with this frame's depth copy A when the realistic step took one.
 */
@OnlyIn(Dist.CLIENT)
public final class RealHaze implements RealFxItem {
    public static final RealHaze INSTANCE = new RealHaze();

    private final RealHazePass pass = new RealHazePass();

    private RealHaze() {}

    /** The film at the classic opacity {@code alpha} (0.45 x setting with its rise and fall), {@code time} in ticks. */
    public void render(GuiGraphics graphics, float alpha, float time) {
        RenderSystem.assertOnRenderThread();
        graphics.flush();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        try {
            pass.draw(main.getColorTextureId(), main.frameBufferId, main.width, main.height, RealFx.frameView(),
                    RealFx.frameDepthA(), alpha, time, CanonFxConfig.hazeStrength(), System.nanoTime());
        } catch (RuntimeException | LinkageError e) {
            RealFx.report("the Haze film", e);
        }
    }

    @Override
    public RealFx.Item item() {
        return RealFx.Item.HAZE;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return HazeLayer.filmOn();
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealHazePass.SPEC);
    }

    @Override
    public void tick(ClientLevel level) {
        pass.releaseIdle(System.nanoTime());
    }

    @Override
    public void close() {
        pass.close();
    }
}
