package rotp.addons.kingcrimson.client.epitaph;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;

/**
 * Under the crosshair's attack indicator, from the clip on: Epitaph's icon and the seconds until what it showed
 * happens; gone at 0.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class EpitaphClipCountdown implements LayeredDraw.Layer {
    private static final int CRIMSON = 0xFFDC143C;
    private static final int ICON_SIZE = EpitaphHudPlacement.ICON_SIZE;
    private static final int GAP = 3;
    /** The ability whose icon the active skin of King Crimson gives; without one the seconds stand alone. */
    private static final ResourceLocation ABILITY = KingCrimsonAddon.id("kingcrimson_epitaph");

    // Looked up again only for another skin or after a resource reload, not every frame.
    private static StandSkin iconSkin;
    private static TextureAtlasSprite icon;
    private static boolean iconKnown;

    @SubscribeEvent
    public static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> iconKnown = false);
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null) {
            return;
        }
        String seconds = EpitaphClipClient.countdown(deltaTracker.getGameTimeDeltaPartialTick(false));
        if (seconds == null) {
            return;
        }
        Component text = Component.translatable("rotp_kingcrimson.hud.epitaph_countdown", seconds);
        TextureAtlasSprite icon = icon();
        int width = minecraft.font.width(text) + (icon != null ? ICON_SIZE + GAP : 0);
        int left = graphics.guiWidth() / 2 - width / 2;
        int top = EpitaphHudPlacement.countdownTop(graphics.guiHeight());
        if (icon != null) {
            graphics.blit(left, top - 2, 0, ICON_SIZE, ICON_SIZE, icon);
            left += ICON_SIZE + GAP;
        }
        graphics.drawString(minecraft.font, text, left, top, CRIMSON);
    }

    private static TextureAtlasSprite icon() {
        StandSkinsLoader loader = StandSkinsLoader.getInstance();
        StandSkin skin = kingCrimsonSkin(loader);
        if (!iconKnown || skin != iconSkin) {
            iconSkin = skin;
            TextureAtlasSprite found = skin != null ? loader.abilityIcons.getAbilityIcon(ABILITY, skin) : null;
            icon = found != null && !loader.abilityIcons.isMissing(found) ? found : null;
            iconKnown = true;
        }
        return icon;
    }

    /** The viewer's own skin when it is one of King Crimson's, else King Crimson's default. */
    private static StandSkin kingCrimsonSkin(StandSkinsLoader loader) {
        StandSkin current = StandSkinsLoader.getCurSkin();
        if (current != null && KingCrimsonAddon.KING_CRIMSON.getId().equals(current.standTypeId)) {
            return current;
        }
        return loader.getDefaultSkin(KingCrimsonAddon.KING_CRIMSON.getId());
    }
}
