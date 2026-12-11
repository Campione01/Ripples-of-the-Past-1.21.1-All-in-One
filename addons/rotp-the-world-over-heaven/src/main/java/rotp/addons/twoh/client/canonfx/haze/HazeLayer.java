package rotp.addons.twoh.client.canonfx.haze;

import java.util.Optional;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.addons.twoh.client.canonfx.haze.real.RealHaze;
import rotp.addons.twoh.client.canonfx.real.RealFx;

/**
 * The film of Haze (CANON-FX.md 3.4): while the local player has {@code rotp_twoh:haze}, a milky violet layer over the
 * whole view under every HUD element, two cloud layers drifting opposite ways so it reads as a film and not as fog, and a
 * thicker rim. Drawn in the GUI, so it looks the same with or without a shader pack, and also when the HUD is hidden (it
 * belongs to the view). Nothing is drawn for other entities.
 */
@OnlyIn(Dist.CLIENT)
public final class HazeLayer implements LayeredDraw.Layer {
    public static final HazeLayer INSTANCE = new HazeLayer();
    public static final ResourceLocation EFFECT = TheWorldOverHeavenAddon.id("haze");
    static final ResourceLocation TILE = TheWorldOverHeavenAddon.id("textures/fx/canon/haze_tile.png");
    static final ResourceLocation RIM = TheWorldOverHeavenAddon.id("textures/fx/canon/haze_vignette.png");
    static final int MILK = 0xEDE6F5;
    private static final int TILE_SIZE = 128;
    private static final ResourceKey<MobEffect> KEY = ResourceKey.create(Registries.MOB_EFFECT, EFFECT);

    private static long seenSince = Long.MIN_VALUE;
    private static int fixtureUntil = Integer.MIN_VALUE;
    private static long fixtureStart;
    private static boolean rimFiltered;

    private HazeLayer() {}

    /** The isolate's fixture: a film of {@code ticks} as if the effect were on the player. */
    public static void fixture(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        fixtureStart = mc.level.getGameTime();
        fixtureUntil = (int) (fixtureStart + ticks);
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            seenSince = Long.MIN_VALUE;
            return;
        }
        float partial = delta.getGameTimeDeltaPartialTick(false);
        long now = mc.level.getGameTime();
        float remaining = remaining(player, now, partial);
        if (remaining <= 0.0F) {
            seenSince = Long.MIN_VALUE;
            return;
        }
        if (seenSince == Long.MIN_VALUE) {
            seenSince = now;
        }
        float age = now - seenSince + partial;
        float a = HazeTimeline.alpha(age, remaining, CanonFxConfig.hazeStrength());
        if (a <= 0.0F) {
            return;
        }
        if (RealFx.draws(RealFx.Item.HAZE)) {
            RealHaze.INSTANCE.render(graphics, a, (float) (now % 12800L) + partial);
            return;
        }
        draw(graphics, a, (float) (now % 12800L) + partial);
    }

    /** The film is on for the local player now (the realistic version asks at each frame's start). */
    public static boolean filmOn() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null && remaining(mc.player, mc.level.getGameTime(), 0.0F) > 0.0F;
    }

    private static float remaining(LocalPlayer player, long now, float partial) {
        if (now < fixtureUntil) {
            return fixtureUntil - now - partial;
        }
        Optional<Holder.Reference<MobEffect>> holder = BuiltInRegistries.MOB_EFFECT.getHolder(KEY);
        if (holder.isEmpty()) {
            return 0.0F;
        }
        MobEffectInstance effect = player.getEffect(holder.get());
        if (effect == null) {
            return 0.0F;
        }
        return effect.isInfiniteDuration() ? Float.MAX_VALUE : effect.getDuration() - partial;
    }

    private static void draw(GuiGraphics g, float a, float time) {
        int w = g.guiWidth();
        int h = g.guiHeight();
        float r = ((MILK >> 16) & 255) / 255.0F;
        float gr = ((MILK >> 8) & 255) / 255.0F;
        float b = (MILK & 255) / 255.0F;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.fill(0, 0, w, h, (Math.round(a * HazeTimeline.BASE * 255.0F) << 24) | MILK);
        // the clouds drift a texel every few ticks, opposite ways; their texels are GUI pixels (pixel edges at any scale)
        g.setColor(r, gr, b, a * HazeTimeline.CLOUD);
        g.blit(TILE, 0, 0, (time * 0.6F) % TILE_SIZE, (-time * 0.6F) % TILE_SIZE, w, h, TILE_SIZE, TILE_SIZE);
        g.setColor(r, gr, b, a * HazeTimeline.CLOUD);
        g.blit(TILE, 0, 0, (37.0F - time) % TILE_SIZE, (time + 71.0F) % TILE_SIZE, w, h, TILE_SIZE, TILE_SIZE);
        if (!rimFiltered) {
            Minecraft.getInstance().getTextureManager().getTexture(RIM).setFilter(true, false);
            rimFiltered = true;
        }
        g.setColor(r, gr, b, a * HazeTimeline.RIM);
        g.blit(RIM, 0, 0, w, h, 0.0F, 0.0F, 64, 64, 64, 64);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    public static void reset() {
        seenSince = Long.MIN_VALUE;
        fixtureUntil = Integer.MIN_VALUE;
        rimFiltered = false;
    }
}
