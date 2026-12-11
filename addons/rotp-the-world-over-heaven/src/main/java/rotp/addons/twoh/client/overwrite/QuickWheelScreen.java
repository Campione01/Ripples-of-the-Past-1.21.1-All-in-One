package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwState.LatestDead;
import rotp.addons.twoh.client.overwrite.page.PageHover;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;

/**
 * The quick wheel (frontend brief 6), drawn as the core's ability selection wheel draws itself (AbilitySelectionWheel):
 * its texture in eight sectors counted from the top counter-clockwise, white at a quarter (half, and 1.1 times, under
 * the pointer), the presets' icons at 75 from the centre, the digits at 90 in the Stand skin's colour, and the hovered
 * slot's name, target, price and the waiting reminder in the core's paper tooltip. An empty slot keeps its sector and
 * draws no icon (coordinator, 2026-11-26). A preset the Saint's Corpse holds back (a threshold he does not meet) is
 * drawn dimmed with the lock, and its tooltip says what it takes; the limits the parts set, and what relaxes them
 * ({@link CorpseCaps}), wait in the hover window. Letting go of the key that opened it picks the sector under the pointer;
 * over the hub nothing; a number key picks that slot; Escape closes. The pick goes to the server as a slot number only.
 */
public final class QuickWheelScreen extends Screen implements ScreenLetsUseWASD {
    private static final ResourceLocation CORE_WHEEL =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/ability_wheel.png");
    private static final int SIZE = 256;
    private static final int SLOTS = 8;
    private static final int HUB = 26;
    private static final int ICON_DISTANCE = 75;
    private static final int DIGIT_DISTANCE = 90;

    @Nullable
    private final ClientKey openedBy;
    private ResourceLocation texture = CORE_WHEEL;
    private int textColour = 0xFFF3DB35;
    private int hovered = -1;
    /** The slot's limits wait in the page's hover window, left of the pointer. */
    private final PageHover hover = new PageHover();

    private QuickWheelScreen(@Nullable ClientKey openedBy) {
        super(Component.translatable("gui.rotp_twoh.wheel.title"));
        this.openedBy = openedBy;
    }

    /** Called each client tick: opens the wheel for the quick-wheel press while its key is down and no screen is open. */
    public static void clientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientKey key = OwInput.takeQuickWheel(minecraft.screen == null && !OwState.twohDisabled());
        if (key != null) {
            minecraft.setScreen(new QuickWheelScreen(key));
        }
    }

    @Override
    protected void init() {
        hover.reset();
        StandSkin skin = StandSkinsLoader.getCurSkin();
        if (skin != null) {
            texture = skin.getTexture(CORE_WHEEL);
            textColour = skin.getColor();
        }
        int waiting = waiting();
        if (waiting > 0) {
            OwHud.say(Component.translatable("gui.rotp_twoh.wheel.waiting", waiting), false);
        }
    }

    private static int waiting() {
        Page page = OwState.page();
        return OwState.armed() != null ? OwState.armed().waiting() : page != null ? page.assignments().size() : 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ScreenLetsUseWASD.syncMovementKeys(minecraft);
        if (OwState.twohDisabled()) {
            onClose();
            return;
        }
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2;
        int cy = height / 2;
        hovered = OwText.wheelSector(mouseX - cx, mouseY - cy, HUB, SIZE, SLOTS);
        List<Preset> presets = OwState.presets();
        PoseStack pose = g.pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float angle0 = 0;
        float step = -2 * (float) Math.PI / SLOTS;
        float fill = -1F / SLOTS;
        for (int i = 0; i < SLOTS; i++) {
            boolean hi = i == hovered;
            if (hi) {
                pose.pushPose();
                pose.translate(cx, cy, 0);
                pose.scale(1.1F, 1.1F, 1);
                pose.translate(-cx, -cy, 10);
            }
            BlitFloat.blitRadial(pose, minecraft, texture, cx - SIZE / 2F, cy - SIZE / 2F, SIZE, SIZE, 0, angle0, fill,
                    hi ? 0x80FFFFFF : 0x40FFFFFF);
            if (hi) {
                pose.popPose();
            }
            angle0 += step;
        }
        RenderSystem.enableBlend();
        for (int i = 0; i < SLOTS; i++) {
            Preset preset = i < presets.size() ? presets.get(i) : null;
            OpDef op = preset != null && !preset.empty() ? OwState.defs().op(preset.opIndex()).orElse(null) : null;
            WorldModel.RuleDef rule = preset != null && preset.world() != null
                    ? WorldModel.def(preset.world().ruleIndex()) : null;
            if (op == null && rule != null) {
                double[] at = OwText.wheelSectorCentre(i, SLOTS, ICON_DISTANCE);
                g.blitSprite(rule.icon(), cx + (int) Math.round(at[0]) - 8, cy + (int) Math.round(at[1]) - 8, 16, 16);
            }
            if (op != null) {
                double[] at = OwText.wheelSectorCentre(i, SLOTS, ICON_DISTANCE);
                int ix = cx + (int) Math.round(at[0]) - 8;
                int iy = cy + (int) Math.round(at[1]) - 8;
                boolean locked = CorpseCaps.locked(CorpseCaps.of(op.id()), CorpsePower.mask());
                if (locked) {
                    // the core's look of a move that cannot be used (PowerHudControlsElement.UNUSABLE_ICON_TINT)
                    g.setColor(0.2F, 0.2F, 0.2F, 0.5F);
                }
                g.blitSprite(op.icon(), ix, iy, 16, 16);
                g.setColor(1F, 1F, 1F, 1F);
                if (locked) {
                    PaperKit.glyph(g, PaperKit.Glyph.LOCK, ix + 9, iy + 9, 0xFFFFFFFF);
                }
            }
            double[] digitAt = OwText.wheelSectorCentre(i, SLOTS, DIGIT_DISTANCE);
            String digit = Integer.toString(i + 1);
            g.drawCenteredString(font, digit, cx + (int) Math.round(digitAt[0]),
                    cy + (int) Math.round(digitAt[1]) - font.lineHeight / 2, textColour);
        }
        RenderSystem.disableBlend();
        hover.begin(mouseX, mouseY);
        if (hovered >= 0) {
            Preset preset = hovered < presets.size() ? presets.get(hovered) : null;
            List<FormattedCharSequence> lines = tooltip(preset);
            TooltipParams.set(TooltipParams.paperStyle());
            g.renderTooltip(font, lines, mouseX, mouseY);
            hover.here("slot " + hovered, limits(preset));
        }
        hover.end(g, width, height, true);
    }

    /** The slot's limits from the Saint's Corpse with all their steps, for the hover window. */
    private static List<Component> limits(@Nullable Preset preset) {
        List<Component> out = new ArrayList<>();
        OpDef op = preset != null && !preset.empty() ? OwState.defs().op(preset.opIndex()).orElse(null) : null;
        if (op != null) {
            for (CorpseCaps.Cap cap : CorpseCaps.of(op.id()).caps()) {
                out.add(Component.translatable("gui.rotp_twoh.cap.limit", CorpseCaps.line(cap, CorpsePower.mask(),
                        CorpseCaps.ALL_STEPS)));
            }
        }
        return out;
    }

    /** The hovered slot in the core's paper tooltip: its name in black, then target and price, then the reminder. */
    private List<FormattedCharSequence> tooltip(@Nullable Preset preset) {
        List<Component> lines = new ArrayList<>();
        OpDef op = preset != null && !preset.empty() ? OwState.defs().op(preset.opIndex()).orElse(null) : null;
        WorldModel.RuleDef rule = preset != null && preset.world() != null
                ? WorldModel.def(preset.world().ruleIndex()) : null;
        if (op == null && rule != null) {
            // a world rule pinned from the World tab: its name and option, where and how, and its price
            WorldModel.Order order = preset.world();
            lines.add(rule.nameWith(order).copy().withStyle(ChatFormatting.BLACK));
            lines.add(Component.translatable("gui.rotp_twoh.world.zone_line", WorldModel.scopeLabel(order.scope(),
                    order.radius(), null, true), order.form().label(), OwText.price(WorldPricing.quote(order,
                            WorldModel.view().dimensionCount()).opening())).withStyle(ChatFormatting.DARK_GRAY));
        }
        else if (op == null) {
            lines.add(Component.translatable("gui.rotp_twoh.wheel.empty_slot").withStyle(ChatFormatting.BLACK));
        }
        else {
            lines.add(op.name().copy().withStyle(ChatFormatting.BLACK));
            CorpseCaps.Entry corpse = CorpseCaps.of(op.id());
            int parts = CorpsePower.mask();
            if (CorpseCaps.locked(corpse, parts)) {
                lines.add(corpse.gate().needs().copy().withStyle(ChatFormatting.DARK_GRAY));
            }
            if (isRevive(op)) {
                LatestDead dead = OwState.latestDead();
                lines.add((dead == null ? Component.translatable("gui.rotp_twoh.wheel.nobody")
                        : Component.translatable("gui.rotp_twoh.wheel.revive_line", dead.name(),
                                OwText.souls(dead.price()))).withStyle(ChatFormatting.DARK_GRAY));
            }
            else {
                Component destination = rotp.addons.twoh.client.overwrite.page.PositionPicker.pinned(preset.position());
                if (destination != null) {
                    // where a pinned position operation goes (C9): the server keeps it with this slot
                    lines.add(destination.copy().withStyle(ChatFormatting.DARK_GRAY));
                }
                long price = priceForCrosshair(op, preset);
                Component target = crosshairName();
                if (price >= 0 && target != null) {
                    lines.add(Component.translatable("gui.rotp_twoh.wheel.for", target, OwText.souls(price))
                            .withStyle(ChatFormatting.DARK_GRAY));
                }
            }
        }
        int waiting = waiting();
        if (waiting > 0) {
            lines.add(Component.translatable("gui.rotp_twoh.wheel.waiting", waiting).withStyle(ChatFormatting.DARK_GRAY));
        }
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component line : lines) {
            out.addAll(font.split(line, Math.max(1, width / 2 - 12)));
        }
        return out;
    }

    private static boolean isRevive(OpDef op) {
        return "revive".equals(op.id().getPath());
    }

    /** The marked living thing under the crosshair, as the page's mark list knows it. */
    @Nullable
    private MarkRow crosshairMark() {
        Page page = OwState.page();
        if (page == null || !(minecraft.hitResult instanceof EntityHitResult hit)) {
            return null;
        }
        Entity entity = hit.getEntity();
        for (MarkRow row : page.marks()) {
            if (row.entityId() == entity.getId()) {
                return row;
            }
        }
        return null;
    }

    @Nullable
    private Component crosshairName() {
        MarkRow row = crosshairMark();
        return row != null ? row.name() : null;
    }

    private long priceForCrosshair(OpDef op, Preset preset) {
        MarkRow row = crosshairMark();
        if (row != null) {
            long price = OwPricing.price(new OwPricing.Query(op, TargetKind.MARK, row.row(), preset.magnitude(),
                    preset.option(), false, -1, 0, preset.position(), -1));
            if (price >= 0) {
                return price;
            }
        }
        return preset.priceForCrosshair();
    }

    // ---------------------------------------------------------------------------------------------- input
    private void pick(int slot) {
        List<Preset> presets = OwState.presets();
        if (slot >= 0 && slot < presets.size() && !presets.get(slot).empty()) {
            OwRequests.presetPick(slot);
        }
        onClose();
    }

    private boolean releases(InputConstants.Type type, int value) {
        if (openedBy == null) {
            return true;
        }
        InputConstants.Key key = openedBy.getVanillaKey();
        return key == null || key.getType() == type && key.getValue() == value;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_8) {
            pick(key - GLFW.GLFW_KEY_1);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (releases(InputConstants.Type.KEYSYM, key)) {
            pick(hovered);
            return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (releases(InputConstants.Type.MOUSE, button)) {
            pick(hovered);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }
}
