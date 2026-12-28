package rotp.addons.tusk.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskSelectActPayload;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.utils.CjkText;
import rotp.addons.tusk.state.TuskEvolution;

/**
 * 0.8.0 ChangeActScreen: the ACT wheel. While its key is held the pointer picks a slot (up ACT1, right ACT2, left ACT3,
 * down ACT4; the centre keeps the current ACT); releasing the key switches. Opened with no held key (a custom keybind
 * the wheel cannot read), it stays up until a click picks the slot or Escape closes it. The player keeps walking.
 */
public final class ChangeActScreen extends Screen implements ScreenLetsUseWASD {
    private static final ResourceLocation ATLAS = TuskAddon.id("textures/gui/tusk_acts.png");
    // R775 PFB-5: each slot shows that ACT's Stand portrait, the icon its HUD shows (stand_skins/tusk_act_N stand_icon)
    private static final ResourceLocation[] ICONS = {
        TuskAddon.id("textures/power/act1.png"), TuskAddon.id("textures/power/act2.png"),
        TuskAddon.id("textures/power/act3.png"), TuskAddon.id("textures/power/act4.png")
    };
    private static final int[] ICON_SIZES = { 16, 32, 32, 64 };
    private static final int PORTRAIT = 16;
    private static final float LOCKED_SHADE = 0.3F;
    private static final String[] ACT_NAMES = { "gui.rotp_t.first", "gui.rotp_t.second", "gui.rotp_t.third", "gui.rotp_t.fourth" };
    private static final int[][] OFFSETS = { { 0, -31 }, { 31, 0 }, { -31, 0 }, { 0, 31 } };
    // the banner's inner width, inside its 125 px frame
    private static final int TITLE_WIDTH = 115;
    private static final float MIN_TITLE_SCALE = 0.6F;

    @Nullable private final BooleanSupplier held;
    private int current;
    private int hovered;
    private boolean finished;

    /** @param trigger the key that keeps the wheel up, or null for a wheel that closes on a click */
    public ChangeActScreen(@Nullable KeyMapping trigger) {
        super(Component.translatable("rotp_t.ability.tusk_select_act"));
        this.held = trigger != null ? () -> ActSelectionKeys.physicalDown(trigger) : null;
    }

    /** TuskClientHooks.openActScreen: the Select Act ability asked for the wheel. */
    public static void openFromAbility() {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.screen == null && ActSelectionKeys.available()) {
            minecraft.setScreen(new ChangeActScreen(ActSelectionKeys.heldTrigger()));
        }
    }

    @Override
    protected void init() {
        if (minecraft.player != null) {
            current = TuskAddon.act(minecraft.player);
            hovered = current;
            GLFW.glfwSetCursorPos(minecraft.getWindow().getWindow(),
                    minecraft.getWindow().getScreenWidth() / 2.0, minecraft.getWindow().getScreenHeight() / 2.0);
        }
    }

    private void hover(double x, double y) {
        hovered = ActWheelSelection.at(x - width / 2.0, y - height / 2.0, current);
    }

    private boolean stillHeld() {
        return held == null || held.getAsBoolean();
    }

    private void release() {
        if (finished) {
            return;
        }
        finished = true;
        if (ActSelectionKeys.available() && hovered != current
                && TuskAddon.state(minecraft.player).evolution().canChooseAct(hovered)) {
            PacketDistributor.sendToServer(new TuskSelectActPayload(hovered));
        }
        minecraft.setScreen(null);
    }

    @Override
    public void tick() {
        if (!ActSelectionKeys.available()) {
            onClose();
        }
        else if (!stillHeld()) {
            release();
        }
    }

    @Override
    public void mouseMoved(double x, double y) {
        hover(x, y);
        super.mouseMoved(x, y);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        hover(x, y);
        if (held == null) {
            release();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        hover(x, y);
        if (!stillHeld()) {
            release();
        }
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (!stillHeld()) {
            release();
            return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        finished = true;
        if (minecraft != null) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        // the world stays in view behind the wheel, as in 0.8.0
    }

    @Override
    public void render(GuiGraphics gui, int x, int y, float partialTick) {
        if (finished || minecraft.player == null) {
            return;
        }
        hover(x, y);
        if (!stillHeld()) {
            release();
            return;
        }
        RenderSystem.enableBlend();
        int cx = width / 2;
        int cy = height / 2;
        gui.blit(ATLAS, cx - 62, cy - 70, 0.0F, 0.0F, 125, 24, 256, 256);
        TuskEvolution evolution = TuskAddon.state(minecraft.player).evolution();
        boolean locked = hovered != current && !evolution.canChooseAct(hovered);
        Component label = locked ? Component.translatable("gui.rotp_t.act_wheel.locked", hovered + 1)
                : Component.translatable(ACT_NAMES[hovered]);
        drawTitle(gui, label, cx, cy - 63, locked ? ActLockReasons.TITLE_COLOR : 0xFFFFFF);
        for (int act = 0; act < ICONS.length; act++) {
            slot(gui, cx + OFFSETS[act][0] - 13, cy + OFFSETS[act][1] - 13, act, evolution.canChooseAct(act));
        }
        if (locked) {
            renderLockReasons(gui, evolution, cx, cy + 65);
        }
        RenderSystem.disableBlend();
    }

    // shrunk to the banner, and cut with dots if even that is too wide
    private void drawTitle(GuiGraphics gui, Component label, int cx, int y, int color) {
        int textWidth = font.width(label);
        if (textWidth <= TITLE_WIDTH) {
            gui.drawCenteredString(font, label, cx, y, color);
            return;
        }
        float scale = Math.max(MIN_TITLE_SCALE, TITLE_WIDTH / (float) textWidth);
        String text = label.getString();
        int room = (int) (TITLE_WIDTH / scale);
        if (font.width(text) > room) {
            text = font.plainSubstrByWidth(text, room - font.width("...")) + "...";
        }
        gui.pose().pushPose();
        gui.pose().translate(cx, y + (1.0F - scale) * font.lineHeight / 2.0F, 0.0F);
        gui.pose().scale(scale, scale, 1.0F);
        gui.drawCenteredString(font, text, 0, 0, color);
        gui.pose().popPose();
    }

    // on the vanilla tooltip's dark frame, so the red lines read over any world behind the wheel
    private void renderLockReasons(GuiGraphics gui, TuskEvolution evolution, int cx, int y) {
        int wrap = ActLockReasons.wrapWidth(width);
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> gaps = new ArrayList<>();
        int widest = 0;
        for (var reason : ActLockReasons.of(hovered, evolution.meetsResolve(hovered), evolution.isGateLocked(hovered),
                ModList.get().isLoaded("rotp_spin"))) {
            String text = Component.translatable(reason.key(), reason.args().toArray()).getString();
            for (var line : ActLockReasons.lines(text, wrap, font::width,
                    (piece, room) -> CjkText.split(font, Component.literal(piece), room))) {
                lines.add(line);
                gaps.add(0);
                widest = Math.max(widest, font.width(line));
            }
            if (!gaps.isEmpty()) {
                gaps.set(gaps.size() - 1, ActLockReasons.REASON_GAP);
            }
        }
        if (lines.isEmpty()) {
            return;
        }
        int height = lines.size() * font.lineHeight;
        for (int i = 0; i < gaps.size() - 1; i++) {
            height += gaps.get(i);
        }
        TooltipRenderUtil.renderTooltipBackground(gui, cx - widest / 2, y, widest, height - 1, 0);
        gui.pose().pushPose();
        gui.pose().translate(0.0F, 0.0F, 1.0F);
        for (int i = 0; i < lines.size(); i++) {
            gui.drawCenteredString(font, lines.get(i), cx, y, ActLockReasons.REASON_COLOR);
            y += font.lineHeight + gaps.get(i);
        }
        gui.pose().popPose();
    }

    private void slot(GuiGraphics gui, int x, int y, int act, boolean enabled) {
        gui.blit(ATLAS, x, y, 144.0F, 26.0F, 26, 26, 256, 256);
        if (enabled && hovered == act) {
            gui.blit(ATLAS, x, y, 170.0F, 26.0F, 26, 26, 256, 256);
        }
        // a locked ACT keeps its portrait, shaded, instead of a lock glyph
        if (!enabled) {
            gui.setColor(LOCKED_SHADE, LOCKED_SHADE, LOCKED_SHADE, 1.0F);
        }
        int inset = (26 - PORTRAIT) / 2;
        int size = ICON_SIZES[act];
        gui.blit(ICONS[act], x + inset, y + inset, PORTRAIT, PORTRAIT, 0.0F, 0.0F, size, size, size, size);
        gui.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
