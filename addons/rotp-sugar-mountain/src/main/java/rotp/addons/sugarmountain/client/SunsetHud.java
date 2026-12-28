package rotp.addons.sugarmountain.client;

import javax.annotation.Nullable;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import rotp.addons.sugarmountain.SugarMountainAddon;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_layout.Placement;

/** The number of the spring's rewards still unspent, in red under the effect icons in the last minute before sunset. */
@EventBusSubscriber(modid = SugarMountainAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SunsetHud {
    public static final String ID = "rotp_sugarmountain:sunset_ledger";
    private static final String KEY = "hud.rotp_sugarmountain.ledger";
    private static final int RED = 0xFF6A5A;

    private SunsetHud() {}

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(SugarMountainAddon.id("sunset_ledger"), SunsetHud::render);
        HudLayout.register(HudSpec.builder(ID, SugarMountainAddon.MOD_ID)
                .anchor(HudAnchor.TOP_RIGHT).stack(HudStack.TOP_RIGHT, HudTier.PERSISTENT)
                .tags("any")
                .box(frame -> {
                    Component line = line();
                    return box(frame.width(), frame.textWidth(line != null ? line : sample()), frame.lineHeight());
                })
                .visible(() -> line() != null).relevant(() -> SpringClient.latest() != null)
                .preview((graphics, frame, box) -> graphics.drawString(Minecraft.getInstance().font, sample(), box.x(),
                        box.y(), 0xFFFFFFFF, true))
                .build());
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        Component line = mc.options.hideGui ? null : line();
        if (line == null) {
            return;
        }
        HudBox box = box(graphics.guiWidth(), mc.font.width(line), mc.font.lineHeight);
        try (Placement p = HudLayout.place(graphics, ID, box)) {
            if (p.shown()) {
                graphics.drawString(mc.font, line, box.x(), box.y(), 0xFFFFFFFF, true);
            }
        }
    }

    @Nullable
    private static Component line() {
        Minecraft mc = Minecraft.getInstance();
        SpringView view = SpringClient.latest();
        if (view == null || mc.level == null || !view.dimension().equals(mc.level.dimension().location().toString())
                || !SunsetReadout.shown(view.ticksLeft(mc.level.getGameTime()), view.outstanding())) {
            return null;
        }
        return Component.translatable(KEY, view.outstanding()).withColor(RED);
    }

    private static Component sample() {
        return Component.translatable(KEY, 2).withColor(RED);
    }

    /** Right-aligned on vanilla's first effect row; the top-right stack moves it under the rows that show. */
    static HudBox box(int guiWidth, int textWidth, int lineHeight) {
        return new HudBox(guiWidth - 1 - textWidth, 1, textWidth, lineHeight);
    }
}
