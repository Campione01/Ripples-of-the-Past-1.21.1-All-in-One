package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwBossBars;
import rotp.addons.twoh.client.overwrite.MarkToggle;
import rotp.addons.twoh.client.overwrite.OwModel.Armed;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.WorldPick;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.ui.hud_power.HudElement;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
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
 * with the rest), on the row where the core draws a power's energy; when such a bar is shown it moves below it
 * ({@link SoulRowLayout}). In the vanilla way (owner, 2026-11-26): the glyph, the count in the game's font with its own
 * shadow, a gain rising in gold or a spend in red, then the selected quick-write and its price as plain text. No box,
 * no chip, no gradient. The overtime readouts are boss bars now ({@link OwBossBars}); while one drains, the count
 * pulses red. With the host's switch off only the count shows, in grey. After the count, the Saint's Corpse as ten
 * pips, one per part, grouped as a body is ({@link CorpsePower}); hovering them (with the chat open) names the parts he
 * has and the ones he lacks, and what the parts do. While the holder
 * has turned marking off ({@link MarkToggle}), a 9 x 9 sign follows: the mark in the core's off look, hovered, what it
 * means and how to turn it back on. All of it only while the Stand is out ({@link SoulRowVisibility}); unsummoned, the
 * readout of the time powers he is immune to stands alone in the row's place. The hover and the tooltip are on the row
 * where it is drawn ({@link SoulRowPlace}).
 */
public final class SoulHud extends HudElement {
    public static final String NAME = "rotp_twoh_souls";
    private static final ResourceLocation SOUL = sprite("hud/soul");
    private static final ResourceLocation SOUL_GAIN = sprite("hud/soul_gain");
    private static final ResourceLocation SOUL_SHORT = sprite("hud/soul_short");
    private static final ResourceLocation REACH_OUT = sprite("overwrite/hud/reach_out");
    private static final ResourceLocation MARKS_OFF = sprite("overwrite/hud/marks_off");
    // ChatFormatting's own colours: white, grey, gold, yellow, red
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFAAAAAA;
    private static final int GOLD = 0xFFFFAA00;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int RED = 0xFFFF5555;
    private static final int HEIGHT = SoulRowMeasure.HEIGHT;
    /** Spin's label reads "current / max" (SpinClient.EnergyHud); this is as wide as it gets in practice. */
    private static final String SPIN_LABEL_SAMPLE = "9999 / 9999";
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
                Component.translatable("hud.rotp_twoh.souls", 0).withStyle(ChatFormatting.BLACK),
                Component.translatable("hud.rotp_twoh.souls.desc").withStyle(ChatFormatting.ITALIC,
                        ChatFormatting.DARK_GRAY));
        tooltip.set(tooltipText);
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
    public void renderElement(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        long ticks = minecraft.level != null ? minecraft.level.getGameTime() : 0;
        boolean disabled = OwState.twohDisabled();
        boolean draining = !disabled && !OwBossBars.lines(ticks).isEmpty();
        long gainAge = TwohClientState.gainAge();
        String count = OwText.souls(TwohClientState.souls());
        List<Part> parts = disabled ? List.of() : parts(font, gainAge);
        boolean pips = !disabled && CorpsePower.visible(CorpsePower.parts(), corpseOnServer());
        boolean marksOff = !disabled && MarkToggle.signShown();
        int partsWidth = 0;
        for (Part p : parts) {
            partsWidth += p.width(font);
        }
        SoulRowMeasure row = SoulRowMeasure.of(font.width(count), pips, marksOff, partsWidth);
        // the core offers the tooltip only inside the element's rectangle, and the row grows with the count (US-D26)
        setSize(row.width(), HEIGHT);
        SoulRowPlace place = SoulRowPlace.of(getX(), getY(), row, coreElements());
        int x = place.x();
        int y = place.y();
        ResourceLocation icon = draining ? SOUL_SHORT : gainAge >= 0 && gainAge < 10 ? SOUL_GAIN : SOUL;
        g.blitSprite(icon, x, y, 9, 9);
        // a drain pulses the count every half second, in two hard steps
        int countColour = disabled ? GREY : draining && ticks / 10 % 2 == 0 ? RED : WHITE;
        g.drawString(font, count, x + SoulRowMeasure.COUNT_X, y + 1, countColour, true);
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

    /** The core's other elements as drawn this frame. */
    private List<SoulRowLayout.Element> coreElements() {
        List<SoulRowLayout.Element> core = new ArrayList<>();
        for (HudElement e : hud.elements.values()) {
            if (e == this || e.rectangle == null) {
                continue;
            }
            if (e instanceof PowerHudControlsElement controls) {
                // the skill bar's own rectangle is never sized by the core, so what it drew stands for it
                List<SoulRowLayout.Box> rows = new ArrayList<>();
                for (ScreenRectangle r : controls.barBounds(Minecraft.getInstance().font.lineHeight)) {
                    rows.add(new SoulRowLayout.Box(r.left(), r.top(), r.width(), r.height()));
                }
                core.addAll(SoulRowLayout.skillBar(controls.shouldRender(), rows));
                continue;
            }
            SoulRowLayout.Box box = new SoulRowLayout.Box(e.getX(), e.getY(), e.getWidth(), e.getHeight());
            if (SoulRowLayout.isSpinEnergy(e.name)) {
                // the label's text is Spin's own; its widest likely form stands for it
                box = SoulRowLayout.spinExtent(box, Minecraft.getInstance().font.width(SPIN_LABEL_SAMPLE));
            }
            core.add(new SoulRowLayout.Element(e.name, box, e.shouldRender()));
        }
        return core;
    }

    /** What follows the count, left to right. */
    private static List<Part> parts(Font font, long gainAge) {
        List<Part> parts = new ArrayList<>();
        if (gainAge >= 0) {
            parts.add(Part.change("hud.rotp_twoh.souls.gain", TwohClientState.gain(), gainAge, GOLD));
        }
        long spendAge = TwohClientState.spendAge();
        if (spendAge >= 0) {
            parts.add(Part.change("hud.rotp_twoh.souls.spend", TwohClientState.spend(), spendAge, RED));
        }
        WorldPick pick = OwState.worldPick();
        if (pick != null && worldPick(parts, pick)) {
            return parts;
        }
        Armed armed = OwState.armed();
        if (armed == null) {
            return parts;
        }
        // the selected quick-write, which Overwrite Touch's strike writes: its name and its price on the crosshair
        OpDef op = OwState.defs().op(armed.opIndex()).orElse(null);
        if (op == null) {
            return parts;
        }
        parts.add(Part.icon(op.icon(), 9));
        parts.add(Part.text(Component.translatableWithFallback(op.key() + ".short", op.name().getString()), WHITE));
        if (armed.priceForCrosshair() >= 0) {
            parts.add(Part.text(Component.literal(OwText.souls(armed.priceForCrosshair())),
                    armed.priceForCrosshair() > TwohClientState.souls() ? RED : YELLOW));
        }
        if (armed.crosshairOutOfReach()) {
            parts.add(Part.icon(REACH_OUT, 9));
        }
        return parts;
    }

    /** The chosen world rule or time flow (owner decision 10): its name, its price, and that a hold casts it. */
    private static boolean worldPick(List<Part> parts, WorldPick pick) {
        WorldModel.RuleDef rule = pick.rule() != null ? WorldModel.def(pick.rule().ruleIndex()) : null;
        OpDef op = rule == null ? OwState.defs().op(pick.opIndex()).orElse(null) : null;
        if (rule == null && op == null) {
            return false;
        }
        parts.add(Part.icon(rule != null ? rule.icon() : op.icon(), 9));
        parts.add(Part.text(rule != null ? rule.nameWith(pick.rule())
                : Component.translatableWithFallback(op.key() + ".short", op.name().getString()), WHITE));
        if (pick.cost() > 0) {
            parts.add(Part.text(Component.literal(OwText.souls(pick.cost())),
                    pick.cost() > TwohClientState.souls() ? RED : YELLOW));
        }
        parts.add(Part.text(Component.translatable("hud.rotp_twoh.world_pick.hold"), GREY));
        return true;
    }

    /** One piece of the row: a sprite, or a text with its colour (and, for a change, its rise and fade). */
    private record Part(ResourceLocation sprite, int size, Component text, int colour, int rise) {
        static Part icon(ResourceLocation sprite, int size) {
            return new Part(sprite, size, null, 0, 0);
        }

        static Part text(Component text, int colour) {
            return new Part(null, 0, text, colour, 0);
        }

        /** A change beside the count: rises two pixels, then steps out over its last ten ticks. */
        static Part change(String key, long amount, long age, int colour) {
            int rise = age < 4 ? 2 - (int) (age / 2) : 0;
            int alpha = age < TwohClientState.CHANGE_SHOW_TICKS - 10 ? 0xFF
                    : age < TwohClientState.CHANGE_SHOW_TICKS - 5 ? 0xAA : 0x55;
            return new Part(null, 0, Component.translatable(key, OwText.souls(amount)),
                    (alpha << 24) | (colour & 0xFFFFFF), rise);
        }

        int width(Font font) {
            return sprite != null ? size + 2 : font.width(text) + 4;
        }

        int draw(GuiGraphics g, Font font, int x, int y) {
            if (sprite != null) {
                g.blitSprite(sprite, x, y + (9 - size) / 2, size, size);
            }
            else {
                g.drawString(font, text, x, y + 1 - rise, colour, true);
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
            tooltipText.body.add(Component.translatable("hud.rotp_twoh.marks_off.desc")
                    .withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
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
            List<CorpsePart> held = CorpsePart.shown(mask);
            List<CorpsePart> missing = CorpsePart.shown(~mask & CorpsePart.ALL);
            if (!held.isEmpty()) {
                tooltipText.body.add(Component.translatable("hud.rotp_twoh.corpse.held", CorpsePart.list(held))
                        .withStyle(ChatFormatting.BLACK));
            }
            if (!missing.isEmpty() && !held.isEmpty()) {
                tooltipText.body.add(Component.translatable("hud.rotp_twoh.corpse.missing", CorpsePart.list(missing))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            tooltipText.body.add(Component.translatable(CorpsePower.fullPower() ? "hud.rotp_twoh.corpse.full"
                    : count > 0 ? "hud.rotp_twoh.corpse.desc" : "hud.rotp_twoh.corpse.none")
                    .withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
            tooltipText.cachedTooltip = null;
            offerTooltip(mouseX, mouseY, deltaTracker);
            return;
        }
        tooltipText.setTitle(Component.translatable("hud.rotp_twoh.souls", OwText.souls(TwohClientState.souls()))
                .withStyle(ChatFormatting.BLACK));
        long drain = TwohClientState.drainPerSecond();
        tooltipText.body.clear();
        tooltipText.body.add((OwState.twohDisabled() ? Component.translatable("message.rotp_twoh.twoh_disabled")
                : drain > 0 ? Component.translatable("hud.rotp_twoh.souls.drain_desc", OwText.souls(drain))
                : Component.translatable("hud.rotp_twoh.souls.desc")).withStyle(ChatFormatting.ITALIC,
                        ChatFormatting.DARK_GRAY));
        tooltipText.cachedTooltip = null;
        offerTooltip(mouseX, mouseY, deltaTracker);
    }

    /**
     * The core's tooltip for the row where it was drawn. The core made its hover from the element's own place before
     * the row was placed, and hangs the tooltip on that place, which an energy bar of the core's may hold instead.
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
