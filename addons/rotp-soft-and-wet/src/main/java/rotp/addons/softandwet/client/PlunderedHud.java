package rotp.addons.softandwet.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.softandwet.plunder.PlunderedState;

/**
 * What a Soft and Wet bubble has taken from the local player, shown to that player: one tile per plundered kind, in
 * the frame and place of the vanilla effect icons (top right, under their two rows), with the kind's icon and a thin
 * bar of the time left; the last three seconds blink as vanilla effects do. The tile goes when the bubble pops or the
 * time runs out (PlunderedState, synced by the backend to the player and those who track them).
 */
public final class PlunderedHud implements LayeredDraw.Layer {
    private static final ResourceLocation FRAME = ResourceLocation.withDefaultNamespace("hud/effect_background");
    private static final int TILE = 24;
    private static final int TOP = 53;
    private final Map<Long, Long> firstSeenLeft = new HashMap<>();

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }
        PlunderedState state = PlunderedState.get(player);
        if (state.entries().isEmpty()) {
            firstSeenLeft.clear();
            return;
        }
        long now = player.level().getGameTime();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int x = g.guiWidth() - TILE - 1;
        Map<Long, Long> seen = new HashMap<>();
        for (PlunderedState.Entry entry : state.entries()) {
            long left = Math.max(0, entry.expiresAt() - now);
            long id = entry.bubbleId().getLeastSignificantBits() ^ entry.kind().id();
            long first = Math.max(left, firstSeenLeft.getOrDefault(id, left));
            seen.put(id, first);
            boolean blinkOff = left <= 60 && (left / 5) % 2 == 1;
            g.blitSprite(FRAME, x, TOP, TILE, TILE);
            if (!blinkOff) {
                TextureAtlasSprite icon = SwHudArt.kindIcon(entry.kind());
                g.blit(x + 4, TOP + 3, 0, 16, 16, icon);
            }
            float ratio = first > 0 ? (float) left / first : 0;
            int barWidth = Math.round(16 * ratio);
            g.fill(x + 4, TOP + 20, x + 20, TOP + 21, 0x80101820);
            g.fill(x + 4, TOP + 20, x + 4 + barWidth, TOP + 21, 0xFF9CD3EA);
            x -= TILE + 1;
        }
        firstSeenLeft.clear();
        firstSeenLeft.putAll(seen);
        RenderSystem.disableBlend();
    }
}
