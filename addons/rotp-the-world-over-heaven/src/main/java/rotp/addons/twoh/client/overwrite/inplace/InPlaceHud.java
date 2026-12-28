package rotp.addons.twoh.client.overwrite.inplace;

import java.util.List;
import java.util.Set;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.core.api.client.hud.SkillFrames;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The two parts of Reality Overwrite that stand on the screen in the middle of a fight: the words beside a target, under the
 * crosshair and everything else of the HUD, and the strip of quick writes over the hotbar. The player may move either in the
 * HUD's layout; words that he moved stay where he put them.
 */
public final class InPlaceHud {
    static final String LINES = "rotp_twoh:overwrite_lines";
    static final String STRIP = "rotp_twoh:overwrite_strip";
    /** Neither makes room for the other: they are never up together for longer than a fade. */
    static final Set<String> IDS = Set.of(LINES, STRIP);

    private InPlaceHud() {}

    /** Once, as the client's HUD layers are registered. */
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, layer("overwrite_lines"), InPlaceHud::lines);
        // after the hearts and the armour, whose height this frame says how high it stands
        event.registerAbove(VanillaGuiLayers.EXPERIENCE_LEVEL, layer("overwrite_strip"), InPlaceHud::strip);
        HudLayout.register(HudSpec.builder(LINES, TheWorldOverHeavenAddon.MOD_ID)
                .anchor(new HudAnchor(HudRef.SCREEN, 0.5F, 0.5F, 0, 0, false))
                .box(InPlaceHud::sampleBox).visible(TargetLines::isOpen).relevant(OwHud::isTwohUser).tags("stand:twoh")
                .preview((g, frame, box) -> sample(g, box)).build());
        HudLayout.register(HudSpec.builder(STRIP, TheWorldOverHeavenAddon.MOD_ID)
                .anchor(HudAnchor.BOTTOM_CENTRE)
                .box(frame -> StripPainter.box(frame.width(), frame.height())).visible(QuickStrip::isOpen)
                .relevant(OwHud::isTwohUser).tags("stand:twoh")
                .preview((g, frame, box) -> SkillFrames.row(g, StripPainter.rowX(box, StripPainter.MOST_CELLS),
                        StripPainter.rowY(box), StripPainter.MOST_CELLS, SkillFrames.Material.PLATINUM, 1)).build());
    }

    private static ResourceLocation layer(String name) {
        return TheWorldOverHeavenAddon.id(name);
    }

    /** Where the parts of the mods' HUD were drawn last, but for those with these ids. Client thread. */
    public static List<HudBox> drawn(Set<String> without) {
        return HudLayout.specs().stream().map(HudSpec::id).filter(id -> !without.contains(id)).map(HudLayout::placed)
                .filter(placed -> placed != null && placed.shown() && placed.frame() >= HudLayout.frameNumber() - 1)
                .map(HudLayout.Placed::screenBox).toList();
    }

    private static void lines(GuiGraphics g, DeltaTracker delta) {
        if (InPlace.shown()) {
            TargetLines.draw(g);
        }
    }

    private static void strip(GuiGraphics g, DeltaTracker delta) {
        if (InPlace.shown() && QuickStrip.isOpen()) {
            StripPainter.draw(g);
        }
    }

    // ---------------------------------------------------------------------------------------------- in the layout's editor
    private static List<Component> sampleWords() {
        return List.of(EntityType.ZOMBIE.getDescription(), Component.translatable("gui.rotp_twoh.lines.health", 12),
                Component.translatable("gui.rotp_twoh.lines.hostile", EntityType.VILLAGER.getDescription()));
    }

    private static HudBox sampleBox(HudFrame frame) {
        int width = sampleWords().stream().mapToInt(frame::textWidth).max().orElse(0);
        return new HudBox(frame.width() / 2 + LinesLook.ASIDE_X, frame.height() / 2 + LinesLook.ASIDE_Y, width,
                sampleWords().size() * LinesLook.ROW);
    }

    private static void sample(GuiGraphics g, HudBox box) {
        int y = box.y();
        for (Component words : sampleWords()) {
            g.drawString(Minecraft.getInstance().font, words, box.x(), y, 0xFF000000 | LinesLook.TRUE);
            y += LinesLook.ROW;
        }
    }
}
