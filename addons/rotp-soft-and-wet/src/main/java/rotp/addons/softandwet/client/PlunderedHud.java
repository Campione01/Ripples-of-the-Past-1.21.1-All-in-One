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
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;

/**
 * What a Soft and Wet bubble has taken from the local player, shown to that player: one tile per plundered kind, in
 * the frame of the vanilla effect icons, top right under the effect rows that are showing (the core's top-right stack
 * places the row there), with the kind's icon and a thin bar of the time left; the last three seconds blink as vanilla
 * effects do. The tile goes when the bubble pops or the time runs out (PlunderedState, synced by the backend to the
 * player and those who track them).
 */
public final class PlunderedHud implements LayeredDraw.Layer {
    public static final String ID = "rotp_sw:plundered";
    private static final ResourceLocation FRAME = ResourceLocation.withDefaultNamespace("hud/effect_background");
    private static final int TILE = SwHudPlacement.TILE;
    private Map<Long, Long> firstSeenLeft = new HashMap<>();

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
        int top = SwHudPlacement.tilesTop(mc.isDemo());
        Map<Long, Long> seen = new HashMap<>();
        try (Placement p = HudLayout.place(g, ID, box(g.guiWidth(), top, state.entries().size()))) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            int x = g.guiWidth() - TILE - 1;
            for (PlunderedState.Entry entry : state.entries()) {
                long left = Math.max(0, entry.expiresAt() - now);
                long id = entry.bubbleId().getLeastSignificantBits() ^ entry.kind().id();
                long first = Math.max(left, firstSeenLeft.getOrDefault(id, left));
                seen.put(id, first);
                if (p.shown()) {
                    boolean blinkOff = left <= 60 && (left / 5) % 2 == 1;
                    renderTile(g, x, top, blinkOff ? null : entry.kind(), first > 0 ? (float) left / first : 0);
                }
                x -= TILE + 1;
            }
            RenderSystem.disableBlend();
        }
        firstSeenLeft = seen;
    }

    static HudBox box(int guiWidth, int top, int count) {
        return HudBox.ofEdges(SwHudPlacement.tilesLeft(guiWidth, count), top, guiWidth - 1, top + TILE);
    }

    static boolean shown() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && !mc.options.hideGui && !PlunderedState.get(mc.player).entries().isEmpty();
    }

    static HudBox defaultBox(int guiWidth) {
        Minecraft mc = Minecraft.getInstance();
        int count = mc.player != null ? PlunderedState.get(mc.player).entries().size() : 0;
        return box(guiWidth, SwHudPlacement.tilesTop(mc.isDemo()), count > 0 ? count : 2);
    }

    /** Two tiles, sight and sound, the first with half of its time left. */
    static void preview(GuiGraphics g, int guiWidth) {
        int top = SwHudPlacement.tilesTop(Minecraft.getInstance().isDemo());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        renderTile(g, guiWidth - TILE - 1, top, PlunderKind.SIGHT, 0.5F);
        renderTile(g, guiWidth - 2 * TILE - 2, top, PlunderKind.SOUND, 1F);
        RenderSystem.disableBlend();
    }

    private static void renderTile(GuiGraphics g, int x, int top, PlunderKind kind, float ratio) {
        g.blitSprite(FRAME, x, top, TILE, TILE);
        if (kind != null) {
            TextureAtlasSprite icon = SwHudArt.kindIcon(kind);
            g.blit(x + 4, top + 3, 0, 16, 16, icon);
        }
        int barWidth = Math.round(16 * ratio);
        g.fill(x + 4, top + 20, x + 20, top + 21, 0x80101820);
        g.fill(x + 4, top + 20, x + 4 + barWidth, top + 21, 0xFF9CD3EA);
    }
}
