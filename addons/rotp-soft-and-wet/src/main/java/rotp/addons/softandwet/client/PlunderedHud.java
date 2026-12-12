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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import rotp.addons.softandwet.plunder.PlunderedState;

/**
 * What a Soft and Wet bubble has taken from the local player, shown to that player: one tile per plundered kind, in
 * the frame of the vanilla effect icons, top right under the effect rows that are showing, with the kind's icon and a
 * thin bar of the time left; the last three seconds blink as vanilla effects do. A newly taken kind is named once on
 * the action bar. The tile goes when the bubble pops or the
 * time runs out (PlunderedState, synced by the backend to the player and those who track them).
 */
public final class PlunderedHud implements LayeredDraw.Layer {
    private static final ResourceLocation FRAME = ResourceLocation.withDefaultNamespace("hud/effect_background");
    private static final int TILE = 24;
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
        int top = top(mc, player);
        MutableComponent taken = null;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int x = g.guiWidth() - TILE - 1;
        Map<Long, Long> seen = new HashMap<>();
        for (PlunderedState.Entry entry : state.entries()) {
            long left = Math.max(0, entry.expiresAt() - now);
            long id = entry.bubbleId().getLeastSignificantBits() ^ entry.kind().id();
            if (!firstSeenLeft.containsKey(id) && !seen.containsKey(id)) {
                Component name = Component.translatable("rotp_sw.plunder." + PlunderWheelLayout.key(entry.kind()));
                taken = taken == null ? name.copy() : taken.append(", ").append(name);
            }
            long first = Math.max(left, firstSeenLeft.getOrDefault(id, left));
            seen.put(id, first);
            boolean blinkOff = left <= 60 && (left / 5) % 2 == 1;
            g.blitSprite(FRAME, x, top, TILE, TILE);
            if (!blinkOff) {
                TextureAtlasSprite icon = SwHudArt.kindIcon(entry.kind());
                g.blit(x + 4, top + 3, 0, 16, 16, icon);
            }
            float ratio = first > 0 ? (float) left / first : 0;
            int barWidth = Math.round(16 * ratio);
            g.fill(x + 4, top + 20, x + 20, top + 21, 0x80101820);
            g.fill(x + 4, top + 20, x + 4 + barWidth, top + 21, 0xFF9CD3EA);
            x -= TILE + 1;
        }
        firstSeenLeft.clear();
        firstSeenLeft.putAll(seen);
        RenderSystem.disableBlend();
        if (taken != null) {
            mc.gui.setOverlayMessage(Component.translatable("rotp_sw.plundered.taken", taken), false);
        }
    }

    // under the vanilla effect rows that Gui#renderEffects draws this frame
    private static int top(Minecraft mc, LocalPlayer player) {
        boolean beneficial = false;
        boolean harmful = false;
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (!effect.showIcon() || !IClientMobEffectExtensions.of(effect).isVisibleInGui(effect)) {
                continue;
            }
            if (effect.getEffect().value().isBeneficial()) {
                beneficial = true;
            } else {
                harmful = true;
            }
        }
        return SwHudPlacement.plunderedTop(beneficial, harmful, mc.isDemo());
    }
}
