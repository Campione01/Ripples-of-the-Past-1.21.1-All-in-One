package rotp.addons.scarymonsters.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

/**
 * The channel and flight bars' pictures (owner 2026-11-26 「更原版風一點」): vanilla's horse jump bar from the resource
 * packs in use, recoloured to the theme cyan at every reload, so a pack that redraws the jump bar redraws ours too and
 * the mod ships no copy of Mojang's art. Before the first reload, or with a pack that lacks the sprites, vanilla's own
 * jump bar is drawn instead.
 */
public final class CyanBarSprites {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation BACKGROUND_SOURCE =
            ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/jump_bar_background.png");
    private static final ResourceLocation PROGRESS_SOURCE =
            ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/jump_bar_progress.png");
    private static final ResourceLocation COOLDOWN_SOURCE =
            ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/jump_bar_cooldown.png");
    private static final ResourceLocation VANILLA_BACKGROUND = ResourceLocation.withDefaultNamespace("hud/jump_bar_background");
    private static final ResourceLocation VANILLA_COOLDOWN = ResourceLocation.withDefaultNamespace("hud/jump_bar_cooldown");
    private static final ResourceLocation VANILLA_PROGRESS = ResourceLocation.withDefaultNamespace("hud/jump_bar_progress");
    private static final ResourceLocation BACKGROUND = ScaryMonstersAddon.id("dynamic/hud/channel_bar_background");
    private static final ResourceLocation PROGRESS = ScaryMonstersAddon.id("dynamic/hud/channel_bar_progress");
    private static final ResourceLocation COOLDOWN = ScaryMonstersAddon.id("dynamic/hud/channel_bar_cooldown");
    // a spent flyer's bar: the jump bar's cooldown look, in the theme cyan dulled further than the background
    private static final float COOLDOWN_SATURATION = 0.35F;
    // the duller background, as on the passed mockup (local mockup)
    private static final float BACKGROUND_SATURATION = 0.7F;

    private static Picture background;
    private static Picture progress;
    private static Picture cooldown;

    private CyanBarSprites() {}

    /** A recoloured picture and its own size, which a high-resolution pack may make larger than 182 x 5. */
    private record Picture(ResourceLocation id, int width, int height) {}

    public static void reload(ResourceManager manager) {
        background = recolour(manager, BACKGROUND_SOURCE, BACKGROUND, BACKGROUND_SATURATION);
        progress = recolour(manager, PROGRESS_SOURCE, PROGRESS, 1.0F);
        cooldown = recolour(manager, COOLDOWN_SOURCE, COOLDOWN, COOLDOWN_SATURATION);
    }

    private static Picture recolour(ResourceManager manager, ResourceLocation source, ResourceLocation target,
            float saturation) {
        Optional<Resource> resource = manager.getResource(source);
        if (resource.isEmpty()) return null;
        try (InputStream in = resource.get().open()) {
            NativeImage image = NativeImage.read(NativeImage.Format.RGBA, in);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    image.setPixelRGBA(x, y, DinosaurPresentation.cyanBarPixel(image.getPixelRGBA(x, y), saturation));
                }
            }
            Minecraft.getInstance().getTextureManager().register(target, new DynamicTexture(image));
            return new Picture(target, image.getWidth(), image.getHeight());
        }
        catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Scary Monsters: no cyan bar from {}, vanilla's jump bar is drawn instead", source, e);
            return null;
        }
    }

    static void background(GuiGraphics graphics, int x, int y) {
        int width = ScaryMonstersOverlay.BAR_WIDTH;
        int height = ScaryMonstersOverlay.BAR_HEIGHT;
        if (background == null) {
            graphics.blitSprite(VANILLA_BACKGROUND, x, y, width, height);
            return;
        }
        graphics.blit(background.id(), x, y, width, height, 0.0F, 0.0F, background.width(), background.height(),
                background.width(), background.height());
    }

    /** A spent flyer's whole bar, in place of the fill. */
    static void cooldown(GuiGraphics graphics, int x, int y) {
        int width = ScaryMonstersOverlay.BAR_WIDTH;
        int height = ScaryMonstersOverlay.BAR_HEIGHT;
        if (cooldown == null) {
            graphics.blitSprite(VANILLA_COOLDOWN, x, y, width, height);
            return;
        }
        graphics.blit(cooldown.id(), x, y, width, height, 0.0F, 0.0F, cooldown.width(), cooldown.height(),
                cooldown.width(), cooldown.height());
    }

    /** The bar's fill, the given GUI pixels wide from the left. */
    static void progress(GuiGraphics graphics, int x, int y, int filled) {
        if (filled <= 0) return;
        int width = ScaryMonstersOverlay.BAR_WIDTH;
        int height = ScaryMonstersOverlay.BAR_HEIGHT;
        if (progress == null) {
            graphics.blitSprite(VANILLA_PROGRESS, width, height, 0, 0, x, y, filled, height);
            return;
        }
        graphics.blit(progress.id(), x, y, filled, height, 0.0F, 0.0F, filled * progress.width() / width,
                progress.height(), progress.width(), progress.height());
    }
}
