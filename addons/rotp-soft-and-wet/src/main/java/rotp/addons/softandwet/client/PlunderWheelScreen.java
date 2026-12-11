package rotp.addons.softandwet.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Vector2i;
import org.joml.Vector2ic;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPayloads;
import rotp.addons.softandwet.SoftAndWetSelection;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The plunder wheel (DESIGN.md 6.3), drawn as the core's ability wheel draws itself (AbilitySelectionWheel): the core's
 * wheel texture in eight sectors from the top, counter-clockwise; a quarter white, half white and 1.1 times under the
 * pointer; the kind icons at 75 from the centre, the number keys at 90 in the Stand skin's colour; the hovered kind's
 * name, its effect in one line and, when locked, the resolve it needs, in the core's paper tooltip, placed clear of the
 * icons and number keys as the core places its own (PlunderWheelLayout#tooltipAt). A locked kind is
 * drawn as the core draws a move that cannot be used, with the lock, and cannot be picked. The kind in use carries a
 * small star beside its icon.
 *
 * Letting go of the key that opened it picks the sector under the pointer (over the hub: no change); a hotbar number key
 * picks that sector; a click picks; Escape closes. Movement keys keep working. The pick goes to the server as an index
 * (SoftAndWetPayloads.PlunderPick), which checks it again.
 */
public final class PlunderWheelScreen extends Screen implements ScreenLetsUseWASD {
    private static final ResourceLocation CORE_WHEEL =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/ability_wheel.png");
    private static final int UNUSABLE_R = 51;

    @Nullable private final ClientKey openedBy;
    @Nullable private StandSkin skin;
    private ResourceLocation texture = CORE_WHEEL;
    private int digitColour = 0xFFADD8E6;
    private int hovered = -1;
    private boolean releasedEarly;
    private final PlunderWheelLayout.DetailClock detailClock = new PlunderWheelLayout.DetailClock();

    PlunderWheelScreen(@Nullable ClientKey openedBy) {
        super(Component.translatable("rotp_sw.wheel.title"));
        this.openedBy = openedBy;
    }

    @Override
    protected void init() {
        // a quick press that ended before the wheel came up keeps the current kind (closed on the next tick, not
        // from inside the screen change that is opening it)
        releasedEarly = openedBy != null && !InputHandler.getInstance().isHeld(openedBy, null);
        skin = StandSkinsLoader.getCurSkin();
        if (skin != null) {
            texture = skin.getTexture(CORE_WHEEL);
            digitColour = skin.getColor();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    private int resolve() {
        StandPower power = minecraft != null && minecraft.player != null ? StandPower.get(minecraft.player) : null;
        return power != null ? power.getHighestResolveLevel() : 0;
    }

    private boolean unlocked(int sector) {
        return SoftAndWetSelection.isUnlocked(sector, resolve());
    }

    private int current() {
        return minecraft != null && minecraft.player != null
                ? minecraft.player.getData(SoftAndWetAddon.PLUNDER_SELECTION) : -1;
    }

    @Override
    public void tick() {
        if (releasedEarly || minecraft == null || minecraft.player == null
                || !SoftAndWetAddon.hasSoftAndWet(minecraft.player)) {
            onClose();
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ScreenLetsUseWASD.syncMovementKeys(minecraft);
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2;
        int cy = height / 2;
        int sector = PlunderWheelLayout.sectorAt(mouseX - cx, mouseY - cy);
        hovered = sector >= 0 && unlocked(sector) ? sector : -1;
        PoseStack pose = g.pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int size = PlunderWheelLayout.RADIUS * 2;
        float angle0 = 0;
        float step = -2 * (float) Math.PI / PlunderWheelLayout.SECTORS;
        float fill = -1F / PlunderWheelLayout.SECTORS;
        for (int i = 0; i < PlunderWheelLayout.SECTORS; i++) {
            boolean hi = i == hovered;
            if (hi) {
                pose.pushPose();
                pose.translate(cx, cy, 0);
                pose.scale(1.1F, 1.1F, 1);
                pose.translate(-cx, -cy, 10);
            }
            BlitFloat.blitRadial(pose, minecraft, texture, cx - size / 2F, cy - size / 2F, size, size, 0,
                    angle0, fill, hi ? 0x80FFFFFF : 0x40FFFFFF);
            if (hi) {
                pose.popPose();
            }
            angle0 += step;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int current = current();
        List<int[]> obstacles = new ArrayList<>();
        for (int i = 0; i < PlunderWheelLayout.SECTORS; i++) {
            PlunderKind kind = PlunderWheelLayout.kindOf(i);
            double[] at = PlunderWheelLayout.sectorCentre(i, PlunderWheelLayout.ICON_DISTANCE);
            int ix = cx + (int) Math.round(at[0]) - 8;
            int iy = cy + (int) Math.round(at[1]) - 8;
            obstacles.add(new int[] {ix, iy, 16, 16});
            TextureAtlasSprite icon = SwHudArt.kindIcon(kind);
            boolean locked = !unlocked(i);
            if (locked) {
                // the core's look of a move that cannot be used (PowerHudControlsElement.UNUSABLE_ICON_TINT)
                g.setColor(UNUSABLE_R / 255F, UNUSABLE_R / 255F, UNUSABLE_R / 255F, 0.5F);
            }
            g.blit(ix, iy, 0, 16, 16, icon);
            g.setColor(1F, 1F, 1F, 1F);
            if (locked) {
                PaperKit.glyph(g, PaperKit.Glyph.LOCK, ix + 9, iy + 9, 0xFFFFFFFF);
            } else if (i == current) {
                SwHudArt.smallStar(g, ix + 13, iy - 2);
            }
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            double[] digitAt = PlunderWheelLayout.sectorCentre(i, PlunderWheelLayout.DIGIT_DISTANCE);
            String digit = digitLabel(i);
            int dx = cx + (int) Math.round(digitAt[0]);
            int dy = cy + (int) Math.round(digitAt[1]) - font.lineHeight / 2;
            int digitWidth = font.width(digit);
            obstacles.add(new int[] {dx - digitWidth / 2, dy, digitWidth + 1, font.lineHeight + 1});
            g.drawCenteredString(font, digit, dx, dy, digitColour);
        }
        RenderSystem.disableBlend();
        boolean detailsDue = detailClock.due(sector, Util.getMillis());
        if (sector >= 0) {
            TooltipParams.set(TooltipParams.paperStyle());
            ClientTooltipPositioner positioner = (screenWidth, screenHeight, x, y, tooltipWidth, tooltipHeight) -> {
                Vector2ic pos = DefaultTooltipPositioner.INSTANCE.positionTooltip(screenWidth, screenHeight, x, y,
                        tooltipWidth, tooltipHeight);
                int margin = PlunderWheelLayout.TOOLTIP_MARGIN;
                int[] at = PlunderWheelLayout.tooltipAt(screenWidth, screenHeight,
                        Mth.clamp(pos.x(), margin, Math.max(margin, screenWidth - tooltipWidth - margin)),
                        Mth.clamp(pos.y(), margin, Math.max(margin, screenHeight - tooltipHeight - margin)),
                        tooltipWidth, tooltipHeight, obstacles);
                return new Vector2i(at[0], at[1]);
            };
            g.renderTooltip(font, tooltip(sector, detailsDue), positioner, mouseX, mouseY);
        }
    }

    private String digitLabel(int sector) {
        var keys = minecraft.options.keyHotbarSlots;
        return sector < keys.length ? keys[sector].getTranslatedKeyMessage().getString() : Integer.toString(sector + 1);
    }

    private List<FormattedCharSequence> tooltip(int sector, boolean detailsDue) {
        PlunderKind kind = PlunderWheelLayout.kindOf(sector);
        String key = "rotp_sw.plunder." + PlunderWheelLayout.key(kind);
        List<Component> lines = new ArrayList<>();
        lines.add(text(key).withStyle(ChatFormatting.BLACK));
        lines.add(text(key + ".desc").withStyle(ChatFormatting.DARK_GRAY));
        if (detailsDue) {
            lines.add(Component.translatable(key + ".hover").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!unlocked(sector)) {
            lines.add(Component.translatable("rotp_sw.wheel.locked", kind.resolveLevel())
                    .withStyle(ChatFormatting.DARK_RED));
        } else if (sector == current()) {
            lines.add(Component.translatable("rotp_sw.wheel.current").withStyle(ChatFormatting.DARK_BLUE));
        }
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component line : lines) {
            out.addAll(font.split(line, Math.max(60, width / 3)));
        }
        return out;
    }

    private MutableComponent text(String key) {
        return skin != null ? skin.translatable(key) : Component.translatable(key);
    }

    private void pick(int sector) {
        if (sector >= 0 && unlocked(sector) && sector != current()) {
            PacketDistributor.sendToServer(new SoftAndWetPayloads.PlunderPick(sector));
        }
        onClose();
    }

    private boolean openedByMouse() {
        return openedBy != null && "MOUSE".equals(openedBy.type.name());
    }

    private boolean isOpeningKey(int value, boolean mouse) {
        if (openedBy == null) {
            return true;
        }
        var key = openedBy.getVanillaKey();
        return key == null || openedByMouse() == mouse && key.getValue() == value;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        var keys = minecraft.options.keyHotbarSlots;
        for (int i = 0; i < PlunderWheelLayout.SECTORS && i < keys.length; i++) {
            if (keys[i].matches(keyCode, scanCode)) {
                pick(unlocked(i) ? i : -1);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (!openedByMouse() && isOpeningKey(keyCode, false)) {
            pick(hovered);
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (openedByMouse() && isOpeningKey(button, true)) {
            pick(hovered);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!openedByMouse() || !isOpeningKey(button, true)) {
            int sector = PlunderWheelLayout.sectorAt(mouseX - width / 2.0, mouseY - height / 2.0);
            if (sector >= 0 && unlocked(sector)) {
                pick(sector);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
