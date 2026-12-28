package rotp.addons.rokakaka;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.config.client.screen.PaperKit;

/**
 * The status overview behind its JoJo menu tab (GAMEPLAY-SUGGESTIONS 2.3 and 6) in the 1.16 Hamon window, neutral as
 * Rokakaka has no Stand: the figure at three times beside the seven zones in slots with their icons (dark once stone, a
 * yellow mark while cracked, a red one when stone, the words Intact, Cracked or Stone beside), the rock disease line, the
 * brain stone line once the 6251 has reached the brain, and the fusion line. Escape closes it.
 */
final class StatusScreen extends Screen {
    private HamonTheme theme;
    private StatusLayout layout;
    // Each zone's wrapped words and the stage and limb they were wrapped for, kept until the next init.
    @SuppressWarnings("unchecked")
    private final java.util.List<FormattedCharSequence>[] wrapped = new java.util.List[StatusLayout.ZONES];
    private final int[] wrappedFor = new int[StatusLayout.ZONES];

    StatusScreen() {
        super(Component.translatable("screen.rotp_rokakaka.status"));
    }

    @Override protected void init() {
        theme = HamonThemes.neutral();
        layout = StatusLayout.forScreen(width, height);
        java.util.Arrays.fill(wrapped, null);
    }

    @Override public boolean isPauseScreen() { return false; }

    // The narrator reads the drawn status: each zone, the disease, the brain and the fusion lines.
    @Override public Component getNarrationMessage() {
        var player = minecraft == null ? null : minecraft.player;
        if (player == null) return title;
        var state = RokakakaState.get(player);
        var parts = new java.util.ArrayList<Component>();
        parts.add(title);
        for (int zone = 0; zone < StatusLayout.ZONES; zone++) parts.add(zoneWords(state, zone));
        parts.addAll(lines(state, WallEyesFusionState.get(player)));
        return net.minecraft.network.chat.CommonComponents.joinForNarration(parts.toArray(Component[]::new));
    }

    private static Component zoneWords(RokakakaState state, int zone) {
        return Component.translatable("screen.rotp_rokakaka." + Presentation.ZONES[zone],
                Component.translatable("screen.rotp_rokakaka.stage." + state.effective(zone)));
    }

    // the disease line, the brain line once stone has reached it, and the fusion line
    private static java.util.List<Component> lines(RokakakaState state, WallEyesFusionState fusion) {
        var lines = new java.util.ArrayList<Component>(3);
        lines.add(state.diseaseStage() > 0
                ? Component.translatable("screen.rotp_rokakaka.disease", state.diseaseStage())
                : Component.translatable("screen.rotp_rokakaka.disease.none"));
        if (state.brain() > 0) lines.add(Component.translatable("screen.rotp_rokakaka.brain", state.brain()));
        if (fusion.fused) {
            lines.add(fusion.partnerComponent()
                    .map(name -> Component.translatable("screen.rotp_rokakaka.partner", name))
                    .orElseGet(() -> Component.translatable("screen.rotp_rokakaka.fused")));
        }
        return lines;
    }

    // the inside, the status, then the frame and the title
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, layout.inside());
        var player = minecraft == null ? null : minecraft.player;
        if (player != null) renderStatus(graphics, RokakakaState.get(player), WallEyesFusionState.get(player));
        HamonWindow.frame(graphics, theme, layout.window());
        HamonWindow.title(graphics, font, title, layout.window());
    }

    private void renderStatus(GuiGraphics graphics, RokakakaState state, WallEyesFusionState fusion) {
        RenderSystem.enableBlend();
        graphics.pose().pushPose();
        graphics.pose().translate(layout.figureX(), layout.figureY(), 0);
        graphics.pose().scale(StatusLayout.FIGURE_SCALE, StatusLayout.FIGURE_SCALE, 1.0F);
        RokakakaHud.figure(graphics, state, 0, 0);
        graphics.pose().popPose();
        RenderSystem.disableBlend();
        for (int zone = 0; zone < StatusLayout.ZONES; zone++) renderZone(graphics, state, zone);
        var lines = lines(state, fusion);
        iconLine(graphics, "rock_disease", lines.get(0), layout.linesY());
        boolean brain = state.brain() > 0;
        if (brain) iconLine(graphics, "neuro_petrification", lines.get(1), layout.brainY());
        if (fusion.fused) iconLine(graphics, "wall_eyes_fusion", lines.get(lines.size() - 1), layout.fusionY(brain));
    }

    // the zone's icon in a slot, a mark while it is cracked or stone, its words beside, and a temporary limb's icon
    private void renderZone(GuiGraphics graphics, RokakakaState state, int zone) {
        int x = layout.cellX(zone);
        int y = layout.cellY(zone);
        int stage = state.effective(zone);
        HamonWindow.slot(graphics, theme, x, y, stage >= 2 ? HamonWindow.Slot.CLOSED : HamonWindow.Slot.OPEN);
        icon(graphics, RokakakaHud.icon(Presentation.ZONES[zone]), x + (StatusLayout.SLOT - StatusLayout.ICON) / 2,
                y + (StatusLayout.SLOT - StatusLayout.ICON) / 2);
        if (stage > 0) HamonWindow.mark(graphics, x - 2, y - 2, stage >= 2 ? HamonWindow.Mark.RED : HamonWindow.Mark.YELLOW);
        boolean limb = zone == state.tempLimbZone;
        int key = stage * 2 + (limb ? 1 : 0);
        if (wrapped[zone] == null || wrappedFor[zone] != key) {
            wrapped[zone] = CjkText.split(font, zoneWords(state, zone), layout.textRoom(limb));
            wrappedFor[zone] = key;
        }
        var words = wrapped[zone];
        int textX = x + StatusLayout.SLOT + 4;
        int color = stage > 0 ? theme.text : theme.soft;
        int widest = 0;
        for (int i = 0; i < Math.min(2, words.size()); i++) {
            int textY = words.size() == 1 ? y + (StatusLayout.SLOT - 8) / 2 : y + 4 + i * 11;
            HamonWindow.text(graphics, font, theme, words.get(i), textX, textY, color);
            if (limb) widest = Math.max(widest, font.width(words.get(i)));
        }
        if (limb) {
            icon(graphics, RokakakaHud.icon("temporary_limb"), textX + Math.min(widest, layout.textRoom(true)) + 2, y + 5);
        }
    }

    private void iconLine(GuiGraphics graphics, String icon, Component line, int y) {
        icon(graphics, RokakakaHud.icon(icon), layout.left(), y);
        String text = PaperKit.oneLine(font, line.getString(), layout.lineRoom());
        HamonWindow.text(graphics, font, theme, Component.literal(text), layout.left() + StatusLayout.ICON + 4, y + 4,
                theme.text);
    }

    private static void icon(GuiGraphics graphics, ResourceLocation texture, int x, int y) {
        RenderSystem.enableBlend();
        graphics.blit(texture, x, y, 0, 0, StatusLayout.ICON, StatusLayout.ICON, StatusLayout.ICON, StatusLayout.ICON);
        RenderSystem.disableBlend();
    }
}
