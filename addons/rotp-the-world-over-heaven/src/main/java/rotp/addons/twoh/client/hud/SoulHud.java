package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.OptionalText;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.MarkToggle;
import rotp.addons.twoh.client.overwrite.OwModel.Armed;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.WorldPick;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_power.HudElement;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.utils.tooltip.MultiLineScreenTooltip;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * The soul row of a The World Over Heaven user, as an element of the core's ability HUD (so it is dragged and saved
 * with the rest), on the row where the core draws a power's energy. It is drawn at its own place; the core's HUD
 * layout moves it when it must make room or the player moves it. In the vanilla way (owner, 2026-11-26): the glyph, the count in the game's font with its own
 * shadow, then the selected quick-write and its price as plain text. No box, no chip, no gradient. What brings souls
 * and what drains them is seen on the count alone (owner, 2026-12-22). With the host's switch off only the count
 * shows, in grey. After the count, the Saint's Corpse as ten
 * pips, one per part, grouped as a body is ({@link CorpsePower}); hovering them (with the chat open) tells how many he
 * has, and names the ones he lacks when he has some. While the holder
 * has turned marking off ({@link MarkToggle}), a 9 x 9 sign follows: the mark in the core's off look, hovered, what it
 * means and how to turn it back on. All of it only while the Stand is out ({@link SoulRowVisibility}). The hover and the
 * tooltip are on the row as drawn ({@link SoulRowPlace}).
 */
public final class SoulHud extends HudElement {
    public static final String NAME = "rotp_twoh_souls";
    public static final String LAYOUT_ID = "rotp_twoh:souls";
    private static final ResourceLocation SOUL = sprite("hud/soul");
    private static final ResourceLocation SOUL_GAIN = sprite("hud/soul_gain");
    private static final ResourceLocation MARKS_OFF = sprite("overwrite/hud/marks_off");
    // ChatFormatting's own colours: white, grey, yellow, red
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFAAAAAA;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int RED = 0xFFFF5555;
    private static final int HEIGHT = SoulRowMeasure.HEIGHT;
    private static final TagKey<Item> CORPSE_PARTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_parts"));
    private static final ResourceLocation COMPLETE_CORPSE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "complete_saint_corpse");
    /** The row as drawn last frame and where, for the tooltip; null when none was. */
    private SoulRowPlace drawn;
    /** What shouldRender decided this frame. */
    private SoulRowVisibility.Show show = SoulRowVisibility.Show.NONE;

    public SoulHud() {
        super(NAME, 81, 28, 80, HEIGHT);
    }

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, name);
    }

    /** The core makes its ability HUD when the GUI layers register; ours joins it once it exists. */
    public static void ensureAdded() {
        PowerHud.AbilityHud hud = PowerHud.abilityHUDInstance;
        if (hud != null && !hud.elements.containsKey(NAME)) {
            hud.addElement(new SoulHud());
        }
    }

    @Override
    protected void initText() {
        tooltipText = new MultiLineScreenTooltip(
                Component.translatable("hud.rotp_twoh.souls").withStyle(ChatFormatting.BLACK));
        tooltip.set(tooltipText);
    }

    /** The line under the tooltip's title, if there are words for it. */
    private void smallPrint(String key) {
        OptionalText.add(tooltipText.body,
                Component.translatable(key).withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean shouldRender() {
        Minecraft minecraft = Minecraft.getInstance();
        show = SoulRowVisibility.of(hud.forContainerMenu.isTrue(), TwohStands.isTwoh(minecraft.player),
                TwohClientState.soulsKnown(), standOut());
        return show != SoulRowVisibility.Show.NONE;
    }

    /** The core's own test for the Stand being out, as its Stand hotbar makes it (PowerHud's stand controls). */
    static boolean standOut() {
        StandPower stand = ClientPowerCache.getPower(PowerClass.STAND);
        return stand != null && stand.isSummoned() && !ClientGlobals.isPlayerStandFullBodyUnsummoning();
    }

    @Override
    public String layoutId() {
        return LAYOUT_ID;
    }

    @Override
    protected void layoutSpec(HudSpec.Builder spec) {
        spec.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.PERSISTENT).tags("stand:twoh")
                .relevant(() -> TwohStands.isTwoh(Minecraft.getInstance().player))
                .aliases("rotp_twoh:" + NAME);
    }

    /** The glyph and a count, for the HUD layout editor. */
    @Override
    public void renderPreview(GuiGraphics g, DeltaTracker deltaTracker) {
        Font font = Minecraft.getInstance().font;
        g.blitSprite(SOUL, getX(), getY(), 9, 9);
        g.drawString(font, OwText.souls(1234), getX() + SoulRowMeasure.COUNT_X, getY() + 1, WHITE, true);
    }

    @Override
    public void renderElement(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        boolean disabled = OwState.twohDisabled();
        String count = OwText.souls(TwohClientState.souls());
        List<Part> parts = disabled ? List.of() : parts();
        boolean pips = !disabled && CorpsePower.visible(CorpsePower.parts(), corpseOnServer());
        boolean marksOff = !disabled && MarkToggle.signShown();
        int partsWidth = 0;
        for (Part p : parts) {
            partsWidth += p.width(font);
        }
        SoulRowMeasure row = SoulRowMeasure.of(font.width(count), pips, marksOff, partsWidth);
        // the core offers the tooltip only inside the element's rectangle, and the row grows with the count (US-D26)
        setSize(row.width(), HEIGHT);
        SoulRowPlace place = new SoulRowPlace(getX(), getY(), row);
        int x = place.x();
        int y = place.y();
        g.blitSprite(TwohClientState.justGained() ? SOUL_GAIN : SOUL, x, y, 9, 9);
        g.drawString(font, count, x + SoulRowMeasure.COUNT_X, y + 1, disabled ? GREY : WHITE, true);
        if (pips) {
            drawPips(g, x + row.pipsX(), y);
        }
        if (marksOff) {
            g.blitSprite(MARKS_OFF, x + row.signX(), y, 9, 9);
        }
        int ax = x + row.partsX();
        for (Part p : parts) {
            ax = p.draw(g, font, ax, y);
        }
        drawn = place;
    }

    /** Ten squares in groups of four, three and three, each part's lit when he has it, each with vanilla's shadow under it. */
    private static void drawPips(GuiGraphics g, int x, int y) {
        int mask = CorpsePower.mask();
        boolean full = CorpsePower.fullPower();
        int top = y + 3;
        for (int i = 0; i < CorpsePower.PARTS; i++) {
            int px = x + CorpsePower.pipX(i);
            int colour = CorpsePower.colour(CorpsePart.SHOWN.get(i).in(mask), full);
            g.fill(px + 1, top + 1, px + 1 + CorpsePower.PIP, top + 1 + CorpsePower.PIP, CorpsePower.shadow(colour));
            g.fill(px, top, px + CorpsePower.PIP, top + CorpsePower.PIP, colour);
        }
    }

    /** Whether this server has a Saint's Corpse at all: some part item is registered. */
    public static boolean corpseOnServer() {
        return BuiltInRegistries.ITEM.getTag(CORPSE_PARTS).map(tag -> tag.size() > 0).orElse(false)
                || BuiltInRegistries.ITEM.containsKey(COMPLETE_CORPSE);
    }

    /** What follows the count, left to right. */
    private static List<Part> parts() {
        List<Part> parts = new ArrayList<>();
        WorldPick pick = OwState.worldPick();
        if (pick != null && pick.rule() != null && worldPick(parts, pick)) {
            return parts;
        }
        Armed armed = OwState.armed();
        if (armed == null) {
            return parts;
        }
        // the selected quick-write, which Overwrite Touch writes: its name, and its price when it is an area's
        OpDef op = OwState.defs().op(armed.opIndex()).orElse(null);
        if (op == null) {
            return parts;
        }
        parts.add(Part.icon(op.icon(), 9));
        parts.add(Part.text(Component.translatableWithFallback(op.key() + ".short", op.name().getString()), WHITE));
        if (pick != null) {
            price(parts, pick.cost());
        }
        return parts;
    }

    /** The world rule in the chosen quick-write slot, which a tap of X writes: its name and its price. */
    private static boolean worldPick(List<Part> parts, WorldPick pick) {
        WorldModel.RuleDef rule = WorldModel.def(pick.rule().ruleIndex());
        if (rule == null) {
            return false;
        }
        parts.add(Part.icon(rule.icon(), 9));
        parts.add(Part.text(rule.nameWith(pick.rule()), WHITE));
        price(parts, pick.cost());
        return true;
    }

    /** What the write takes, in red when he has not that many souls; nothing for a free write or an unknown price. */
    private static void price(List<Part> parts, long souls) {
        if (souls > 0) {
            parts.add(Part.text(Component.literal(OwText.souls(souls)), souls > TwohClientState.souls() ? RED : YELLOW));
        }
    }

    /** One piece of the row: a sprite, or a text with its colour. */
    private record Part(ResourceLocation sprite, int size, Component text, int colour) {
        static Part icon(ResourceLocation sprite, int size) {
            return new Part(sprite, size, null, 0);
        }

        static Part text(Component text, int colour) {
            return new Part(null, 0, text, colour);
        }

        int width(Font font) {
            return sprite != null ? size + 2 : font.width(text) + 4;
        }

        int draw(GuiGraphics g, Font font, int x, int y) {
            if (sprite != null) {
                g.blitSprite(sprite, x, y + (9 - size) / 2, size, size);
            }
            else {
                g.drawString(font, text, x, y + 1, colour, true);
            }
            return x + width(font);
        }
    }

    @Override
    protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
        if (show != SoulRowVisibility.Show.ROW) {
            return;
        }
        SoulRowMeasure.Hit hit = drawn == null ? SoulRowMeasure.Hit.NONE : drawn.hitAt(mouseX, mouseY);
        if (hit == SoulRowMeasure.Hit.SIGN) {
            tooltipText.setTitle(Component.translatable("hud.rotp_twoh.marks_off").withStyle(ChatFormatting.BLACK));
            tooltipText.body.clear();
            tooltipText.cachedTooltip = null;
            offerTooltip(mouseX, mouseY, deltaTracker);
            return;
        }
        if (hit == SoulRowMeasure.Hit.PIPS) {
            int count = CorpsePower.parts();
            int mask = CorpsePower.mask();
            tooltipText.setTitle(Component.translatable("hud.rotp_twoh.corpse", count, CorpsePower.PARTS)
                    .withStyle(ChatFormatting.BLACK));
            tooltipText.body.clear();
            List<CorpsePart> missing = CorpsePart.shown(~mask & CorpsePart.ALL);
            if (!missing.isEmpty() && !CorpsePart.shown(mask).isEmpty()) {
                OptionalText.add(tooltipText.body, Component.translatable("hud.rotp_twoh.corpse.missing",
                        CorpsePart.list(missing)).withStyle(ChatFormatting.DARK_GRAY));
            }
            tooltipText.cachedTooltip = null;
            offerTooltip(mouseX, mouseY, deltaTracker);
            return;
        }
        tooltipText.setTitle(Component.translatable("hud.rotp_twoh.souls").withStyle(ChatFormatting.BLACK));
        tooltipText.body.clear();
        if (OwState.twohDisabled()) {
            smallPrint("message.rotp_twoh.twoh_disabled");
        }
        tooltipText.cachedTooltip = null;
        offerTooltip(mouseX, mouseY, deltaTracker);
    }

    /**
     * The core's tooltip for the row as drawn this frame. The core tested the hover before the row was measured, on the
     * width the row had a frame earlier.
     */
    private void offerTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
        ScreenRectangle own = rectangle;
        isHovered = drawn != null && drawn.contains(mouseX, mouseY);
        if (drawn != null) {
            rectangle = new ScreenRectangle(new ScreenPosition(drawn.x(), drawn.y()), drawn.row().width(), HEIGHT);
        }
        try {
            super.checkTooltip(mouseX, mouseY, deltaTracker);
        } finally {
            rectangle = own;
        }
    }
}
