package rotp.addons.tusk.client;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskSelectActPayload;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.addons.tusk.state.TuskEvolution;

/**
 * 0.8.0 ChangeActScreen: the ACT wheel. While its key is held the pointer picks a slot (up ACT1, right ACT2, left ACT3,
 * down ACT4; the centre keeps the current ACT); releasing the key switches. Opened with no held key (a custom keybind
 * the wheel cannot read), it stays up until a click picks the slot or Escape closes it. The player keeps walking.
 */
public final class ChangeActScreen extends Screen implements ScreenLetsUseWASD {
    private static final ResourceLocation ATLAS = TuskAddon.id("textures/gui/tusk_acts.png");
    private static final ResourceLocation LOCKED = TuskAddon.id("textures/gui/act_wheel/locked.png");
    private static final ResourceLocation[] ICONS = {
        TuskAddon.id("textures/gui/act_wheel/act1.png"), TuskAddon.id("textures/gui/act_wheel/act2.png"),
        TuskAddon.id("textures/gui/act_wheel/act3.png"), TuskAddon.id("textures/gui/act_wheel/act4.png")
    };
    private static final String[] ACT_NAMES = { "gui.rotp_t.first", "gui.rotp_t.second", "gui.rotp_t.third", "gui.rotp_t.fourth" };
    private static final int[][] OFFSETS = { { 0, -31 }, { 31, 0 }, { -31, 0 }, { 0, 31 } };

    @Nullable private final BooleanSupplier held;
    private final Component triggerLabel;
    private int current;
    private int hovered;
    private boolean finished;

    /** @param trigger the key that keeps the wheel up, or null for a wheel that closes on a click */
    public ChangeActScreen(@Nullable KeyMapping trigger) {
        super(Component.translatable("rotp_t.ability.tusk_select_act"));
        this.held = trigger != null ? () -> ActSelectionKeys.physicalDown(trigger) : null;
        this.triggerLabel = trigger != null ? trigger.getTranslatedKeyMessage() : Component.empty();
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
        gui.drawCenteredString(font, label, cx, cy - 63, locked ? ActLockReasons.TITLE_COLOR : 0xFFFFFF);
        for (int act = 0; act < ICONS.length; act++) {
            slot(gui, cx + OFFSETS[act][0] - 13, cy + OFFSETS[act][1] - 13, act, evolution.canChooseAct(act));
        }
        Component hint = held != null ? Component.translatable("gui.rotp_t.act_wheel.hint", triggerLabel)
                : Component.translatable("gui.rotp_t.act_wheel.hint_click");
        gui.drawCenteredString(font, hint, cx, cy + 53, 0xDDDDDD);
        if (locked) {
            renderLockReasons(gui, evolution, cx, cy + 65);
        }
        RenderSystem.disableBlend();
    }

    private void renderLockReasons(GuiGraphics gui, TuskEvolution evolution, int cx, int y) {
        int wrap = ActLockReasons.wrapWidth(width);
        for (var reason : ActLockReasons.of(hovered, evolution.meetsResolve(hovered), evolution.isGateLocked(hovered))) {
            for (var line : font.split(Component.translatable(reason.key(), reason.args().toArray()), wrap)) {
                gui.drawCenteredString(font, line, cx, y, ActLockReasons.REASON_COLOR);
                y += font.lineHeight;
            }
            y += ActLockReasons.REASON_GAP;
        }
    }

    private void slot(GuiGraphics gui, int x, int y, int act, boolean enabled) {
        gui.blit(ATLAS, x, y, 144.0F, 26.0F, 26, 26, 256, 256);
        if (enabled && hovered == act) {
            gui.blit(ATLAS, x, y, 170.0F, 26.0F, 26, 26, 256, 256);
        }
        if (enabled) {
            gui.blit(ICONS[act], x + 3, y + 3, 20, 20, 0.0F, 0.0F, 64, 64, 64, 64);
        }
        else {
            gui.blit(LOCKED, x + 4, y + 4, 0.0F, 0.0F, 18, 18, 18, 18);
        }
    }
}
