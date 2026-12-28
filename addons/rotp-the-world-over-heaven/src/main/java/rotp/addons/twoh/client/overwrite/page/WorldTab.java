package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.OptionalText;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.CorpseOps;
import rotp.addons.twoh.client.overwrite.HoldTime;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwFeedback;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.RealmSize;
import rotp.addons.twoh.client.overwrite.WorldChoices;
import rotp.addons.twoh.client.overwrite.WorldChoices.ScopeChoice;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.WorldModel.Effect;
import rotp.addons.twoh.client.overwrite.WorldModel.Form;
import rotp.addons.twoh.client.overwrite.WorldModel.Group;
import rotp.addons.twoh.client.overwrite.WorldModel.Order;
import rotp.addons.twoh.client.overwrite.WorldModel.RuleDef;
import rotp.addons.twoh.client.overwrite.WorldModel.Scope;
import rotp.addons.twoh.client.overwrite.WorldModel.View;
import rotp.addons.twoh.client.overwrite.WorldModel.Zone;
import rotp.addons.twoh.client.overwrite.WorldPricing;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.api.world.DimensionNames;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The Truth Page's World tab (frontend brief 5.5 and 16.3; ADDENDUM-52), as the coordinator passed its picture on
 * 2026-11-27, in the rough look of the owner's same-day call. The left page is "here": the world rules in force in this
 * dimension (the user's held ones end, an inscribed one restores for its price when the page's crosshair block
 * qualifies), other users' effects on this dimension, the user's count of rules. The right page writes: a rule picked by
 * its group (its name alone; a locked one says what lifts it), its option, scope and form as rows of choices, the limit
 * of the Saint's Corpse, the price, a warning when it is for good, inscribe and pin. With an effect picked on the left,
 * the right page cancels or alters it instead. A view of the server's data: controls stay local until inscribe, end,
 * restore or pin. Above the count at the foot of the left page, once the server has sent it, the size of his Heaven
 * (ADDENDUM-60): a slider from the server's minimum to his limit, then "max", and the limit with the parts behind it.
 */
final class WorldTab {
    /** What the page gives the tab: its session, the user, his souls, his presets, a sound, a tooltip. */
    interface Host {
        SessionNonce nonce();

        long souls();

        boolean insideOwnRealm();

        @Nullable
        String playerName();

        List<Preset> presets();

        SlotPicker slots();

        /** The detail of an operation another mod provides; the page's own, shared with its operation column. */
        ExternalDetail external();

        /** A mod's shown name, by its namespace. */
        String modName(String namespace);

        void sound();
    }

    private static final int ROW_H = 22;
    private static final int FOLD_H = 13;
    /** The header over one mod's own area overwrites. */
    private static final int OWNER_H = 14;
    private static final int CHIP_H = 16;
    /** A group's button, the gap after it, and the line its name takes when it does not fit beside the buttons. */
    private static final int GROUP_BUTTON = 18;
    private static final int GROUP_STEP = GROUP_BUTTON + 2;
    private static final int GROUP_NAME_H = 14;
    private static final int SLIDER_W_MIN = 60;
    private static final double[] MULTIPLIER_STEPS = {0.05, 0.25, 0.5};
    private static final int MULTIPLIER_STOPS = 40;
    /** The Heaven size block: from its slider's top (16 high) to the count line under the foot's rule. */
    static final int REALM_H = 22;

    private final Host host;
    /** The chosen group's server key; empty until the first frame picks the first group. */
    private String groupKey = "";
    private int selRule = -1;
    @Nullable
    private Order order;
    /** For the chosen rule. */
    private RealmAnswer realm = new RealmAnswer();
    /** The last rule he asked for, and when: an answer that refuses it is told while it is still the one on the page. */
    @Nullable
    private Order asked;
    private long askedAt;
    private int selEffect = -1;
    /** The area overwrite of another mod chosen on the left page, by its catalogue index; -1 for none. */
    private int selArea = -1;
    /** Which effect the chosen row named; the row naming another one means the list moved (reopen the page). */
    private String selIdentity = "";
    private boolean effectsMoved;
    private int effectOp = -1;
    private double effectMagnitude;
    /** His last write on another's effect: a refusal is told where that effect stood, also once it is off the list. */
    @Nullable
    private EffectWrite effectWrite;
    private final WrittenChoice effectWrote = new WrittenChoice(OwState::receiptsAfter);

    private record EffectWrite(int row, int op, ResourceLocation glyph, Component heading, long asked) {
        @Nullable
        WriteReceipts.Line answer() {
            return WriteReceipts.lineFor(OwState.receiptsSince(asked), TargetKind.WORLD, row, op);
        }

        boolean waits() {
            return OwState.now() - asked < OwRequests.ANSWER_TICKS && answer() == null;
        }
    }

    /** The buttons on the rules' own rows, and the last rule he asked to be restored: why it was not stands on its row. */
    private final RowGuard zoneGuard = new RowGuard();
    @Nullable
    private ZoneWrite zoneWrite;

    private record ZoneWrite(long zone, int op, long asked) {
        @Nullable
        Component refusal() {
            WriteReceipts.Line line = WriteReceipts.lineFor(OwState.receiptsSince(asked), TargetKind.WORLD, -1, op);
            return line == null || line.result().succeeded() ? null : OwFeedback.line(List.of(line.result()));
        }
    }

    /** The detail left no room for the group's list: the group's button closes it again. */
    private boolean rulesHidden;

    private boolean pinning;
    private final PaperScroll leftScroll = new PaperScroll();
    private final PaperScroll rulesScroll = new PaperScroll();
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<Object[]> bars = new ArrayList<>();
    @Nullable
    private PaperScroll dragging;
    private int sliderX;
    private int sliderW;
    private double sliderMin;
    private double sliderMax;
    private double sliderStep;
    private boolean sliderDrag;
    /** The Heaven size slider this frame [x, y, w, h], or null when the block is not drawn. */
    @Nullable
    private int[] realmSlider;
    private boolean realmDrag;
    private int mouseX;
    private int mouseY;
    private float partialTick;
    @Nullable
    private List<FormattedCharSequence> tip;
    /** The box a typed rule's number goes in; it lives on the screen and shows only in the detail that needs it. */
    @Nullable
    private PageField numberField;
    private boolean shown;
    /** The rule the box's text belongs to, so that choosing another rule starts the box from that rule's own number. */
    private int numberRule = -1;
    /** A held rule's time before it stops by itself (GO P4). */
    private final HoldField hold = new HoldField();

    private final PageHover hover;

    WorldTab(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- the page's calls
    /** The number box joins the screen's widgets, hidden until a typed rule is shown. */
    void initFields(Font font, Consumer<PageField> add) {
        numberField = PageField.value(font, Component.translatable("gui.rotp_twoh.world.option"));
        numberField.setMaxLength(11);
        numberField.setFilter(WorldChoices::integerText);
        numberField.setResponder(this::typed);
        numberField.visible = false;
        numberRule = -1;
        add.accept(numberField);
        hold.initFields(font, add);
    }

    /** The page shows or leaves the tab. */
    void shown(boolean on) {
        shown = on;
        if (!on) {
            stopTyping();
            if (numberField != null) {
                numberField.visible = false;
            }
            hold.beginFrame();
        }
    }

    /** The number box or the time box has the keyboard. */
    boolean typing() {
        return shown && (numberField != null && numberField.visible && numberField.isFocused() || hold.typing());
    }

    void stopTyping() {
        if (numberField != null && numberField.isFocused()) {
            numberField.setFocused(false);
            normalise();
        }
        hold.stopTyping();
    }

    private static HoldKey holdKey(RuleDef def) {
        return new HoldKey(HoldDomain.RULE, def.id());
    }

    /** A held order carries his setting for the rule, as confirmed on this page or as the server's table says. */
    private Order held(RuleDef def, Order o) {
        return o.form() == Form.HELD ? o.withHoldSeconds(hold.seconds(holdKey(def))) : o;
    }

    /** The text typed so far is the order's number, held within the rule's bounds; no number, no order to write. */
    private void typed(String value) {
        RuleDef def = WorldModel.def(selRule);
        Order o = order;
        if (def != null && o != null && def.integer()) {
            Integer number = WorldChoices.integer(value);
            order = o.withInteger(number == null ? null : def.clampInteger(number));
        }
    }

    /** The box shows what will be written: the number held within the bounds, or the rule's own when none was typed. */
    private void normalise() {
        RuleDef def = WorldModel.def(selRule);
        Order o = order;
        if (numberField == null || def == null || o == null || !def.integer()) {
            return;
        }
        int value = o.integerValue() != null ? o.integerValue()
                : def.initialInteger(WorldModel.view().currentValue(def.index()));
        String text = Integer.toString(value);
        if (!text.equals(numberField.getValue())) {
            numberField.setValue(text);
        }
    }

    private void update(UnaryOperator<Order> change) {
        if (order != null) {
            order = change.apply(order);
        }
    }

    // ---------------------------------------------------------------------------------------------- frame
    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        boxes.add(new int[] {x, y, w, h, Integer.MIN_VALUE, Integer.MAX_VALUE});
        clicks.add(action);
    }

    private void click(int x, int y, int w, int h, int top, int bottom, Runnable action) {
        if (y + h > top && y < bottom) {
            boxes.add(new int[] {x, y, w, h, top, bottom});
            clicks.add(action);
        }
    }

    private void tip(Component... lines) {
        tip = PageText.tip(lines);
    }

    private void list(GuiGraphics g, PaperScroll scroll, int x0, int top, int barX, int bottom, int content, int rowH) {
        scroll.layout(top, bottom - top, content);
        PageDraw.shadows(g, scroll, x0, barX - x0 - 1, top, bottom);
        boolean onBar = scroll.scrolls() && mouseX >= barX - 1 && mouseX < barX + PaperScroll.BAR_W + 1
                && mouseY >= top && mouseY < bottom;
        PageDraw.scrollbar(g, scroll, barX, top, bottom, onBar);
        bars.add(new Object[] {scroll, new int[] {x0, top, barX, bottom, rowH}});
    }

    @Nullable
    private static Limits corpse() {
        return CorpseLimitText.limits(ResourceLocation.fromNamespaceAndPath("rotp_twoh", WorldChoices.LIMITS));
    }

    /** Draws both pages; returns the tooltip, if any. */
    @Nullable
    List<FormattedCharSequence> render(GuiGraphics g, PageLayout l, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partialTick = partialTick;
        boxes.clear();
        clicks.clear();
        bars.clear();
        tip = null;
        realmSlider = null;
        if (numberField != null) {
            numberField.visible = false;
        }
        hold.beginFrame();
        View view = WorldModel.view();
        // the page's row, which stays with its effect while the list around it changes
        Effect effect = selEffect < 0 ? null
                : view.effects().stream().filter(e -> e.index() == selEffect).findFirst().orElse(null);
        if (effect != null && !effect.identity().equals(selIdentity)) {
            // main's R8: a request names the row, and this row now holds another effect (TARGET_LOST on the server)
            effect = null;
            effectsMoved = true;
        }
        if (effect == null) {
            selEffect = -1;
        }
        List<OpDef> areas = areaOps();
        OpDef area = effect == null ? areas.stream().filter(op -> op.index() == selArea).findFirst().orElse(null) : null;
        if (area == null) {
            selArea = -1;
        }
        WriteReceipts.Line ended = effect != null || area != null || effectWrite == null ? null : effectWrite.answer();
        if (ended != null && ended.result().succeeded()) {
            // it is off the list, and that says it
            effectWrite = null;
            ended = null;
        }
        here(g, l, view, areas);
        if (effect != null) {
            effectColumn(g, l, effect);
        }
        else if (ended != null) {
            endedEffect(g, l, effectWrite, ended);
        }
        else if (area != null) {
            host.external().render(g, area, TargetKind.WORLD, -1, l.rightX(), l.top(), l.rightW(), l.bottom(), mouseX,
                    mouseY, partialTick);
        }
        else {
            ruleColumn(g, l, view);
        }
        hold.endFrame();
        return tip;
    }

    // ---------------------------------------------------------------------------------------------- left: here
    private void here(GuiGraphics g, PageLayout l, View view, List<OpDef> areas) {
        int x = l.leftX();
        int w = l.leftW();
        int footTop = l.bottom() - 9;
        int listTop = l.top();
        RealmSize.Synced realm = RealmSize.synced();
        if (realm == null) {
            realmDrag = false;
        }
        int listBottom = listBottom(footTop, realm != null);
        int rowW = w - PaperScroll.BAR_W - 3;
        zoneGuard.show(TargetKind.WORLD, view.zones().stream().map(Zone::id).toList(), gameTime());
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int start = listTop - leftScroll.offset();
        int at = start;
        for (boolean acting : new boolean[] {true, false}) {
            List<Zone> zones = view.zones(acting);
            if (!acting && zones.isEmpty()) {
                continue;
            }
            // an empty fold of the rules here says nothing: its count says it
            PageDraw.fold(g, x, at + 2, rowW, Component.translatable(acting ? "gui.rotp_twoh.world.in_force"
                    : "gui.rotp_twoh.world.own_others", zones.size()), -1, true);
            at += FOLD_H;
            for (Zone zone : zones) {
                if (at + ROW_H > listTop && at < listBottom) {
                    zoneRow(g, view, zone, x, at, rowW, listTop, listBottom);
                }
                at += ROW_H;
            }
            at += 6;
        }
        List<Effect> effects = view.effects();
        PageDraw.fold(g, x, at + 2, rowW, Component.translatable("gui.rotp_twoh.world.others", effects.size()), -1,
                true);
        at += FOLD_H;
        if (effectsMoved) {
            at += PageDraw.wrap(g, Component.translatableWithFallback("gui.rotp_twoh.world.others.moved",
                    "The effects here have changed; the chosen one is gone."), x + 11, at + 2, rowW - 11, ERROR,
                    Integer.MAX_VALUE) + 4;
        }
        for (Effect e : effects) {
            if (at + ROW_H > listTop && at < listBottom) {
                effectRow(g, e, x, at, rowW, listTop, listBottom);
            }
            at += ROW_H;
        }
        if (!areas.isEmpty()) {
            // R775: what is written on the place around him, ours first, then each other mod's under its name
            at += 6;
            PageDraw.fold(g, x, at + 2, rowW, Component.translatable("gui.rotp_twoh.external.world"), areas.size(),
                    true);
            at += FOLD_H;
            for (ExternalPageRules.Entry<OpDef> entry : ExternalPageRules.byOwner(areas, op ->
                    "rotp_twoh".equals(op.id().getNamespace()) ? null : op.id().getNamespace(), host::modName)) {
                int h = entry.header() ? OWNER_H : ROW_H;
                if (at + h > listTop && at < listBottom) {
                    if (entry.header()) {
                        ownerRow(g, entry.owner(), x, at, rowW);
                    }
                    else {
                        areaRow(g, entry.op(), x, at, rowW, listTop, listBottom);
                    }
                }
                at += h;
            }
        }
        g.disableScissor();
        list(g, leftScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, at - start, ROW_H);
        if (realm != null) {
            int sy = realmSliderY(footTop);
            g.fill(x, sy - 3, x + w, sy - 2, LINE_SOFT);
            realmBlock(g, realm, x, sy, w);
        }
        g.fill(x, footTop - 3, x + w, footTop - 2, LINE_SOFT);
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.world.count.open", view.ownRules()), x, footTop, w, INK_SOFT);
    }

    /** The Heaven size slider's top: its block sits on the foot's rule (3 above the count line). */
    static int realmSliderY(int footTop) {
        return footTop - REALM_H;
    }

    /** The left list's bottom: one above the foot's rule, or above the Heaven size block's own rule when it is drawn. */
    static int listBottom(int footTop, boolean realm) {
        return (realm ? realmSliderY(footTop) : footTop) - 4;
    }

    /** His Heaven size: its name and the slider (the minimum up to his limit, then max). */
    private void realmBlock(GuiGraphics g, RealmSize.Synced realm, int x, int y, int w) {
        Component head = Component.translatable("gui.rotp_twoh.world.realm_size");
        int sx = x + PageDraw.width(head) + 6;
        int sw = Math.max(SLIDER_W_MIN, x + w - sx);
        PageDraw.text(g, head, x, y + 4, INK_SOFT);
        int setting = RealmSize.shown();
        boolean over = hover(sx, y, sw, 16);
        PageDraw.slider(g, sx, y, sw, 16, RealmSize.frac(setting, realm.cap(), realm.min()), RealmSize.label(setting).getString(),
                over || realmDrag);
        realmSlider = new int[] {sx, y, sw, 16};
        click(sx, y, sw, 16, () -> {
            realmDrag = true;
            realmTo(mouseX);
        });
    }

    private void realmTo(double mx) {
        RealmSize.Synced realm = RealmSize.synced();
        int[] s = realmSlider;
        if (realm == null || s == null) {
            return;
        }
        double frac = (mx - s[0] - 1) / Math.max(1, s[2] - 4);
        RealmSize.choose(RealmSize.atFrac(frac, realm.cap(), realm.min()), System.currentTimeMillis());
    }

    private void zoneRow(GuiGraphics g, View view, Zone zone, int x, int y, int w, int top, int bottom) {
        RuleDef def = WorldModel.def(zone.ruleIndex());
        boolean own = WorldModel.own(zone, host.playerName());
        PageDraw.rowBack(g, x - 2, y, w + 2, ROW_H - 1, false, hover(x, y, w, ROW_H - 1));
        if (def != null) {
            g.blitSprite(def.icon(), x, y + 2, 16, 16);
        }
        Component action = null;
        boolean active = false;
        Runnable run = null;
        List<Component> why = new ArrayList<>();
        Component refused = zoneWrite != null && zoneWrite.zone() == zone.id() ? zoneWrite.refusal() : null;
        if (refused != null) {
            zoneGuard.refused(zone.id());
        }
        long now = gameTime();
        boolean takes = zoneGuard.takes(zone.id(), now);
        WorldModel.Restore restore = zone.form() == Form.INSCRIBED ? view.restore(zone.id()) : null;
        if (own && zone.form() == Form.HELD) {
            action = Component.translatable("gui.rotp_twoh.world.end");
            active = takes;
            run = () -> {
                zoneGuard.press(zone.id(), now);
                OwRequests.endZone(host.nonce(), zone.id());
                host.sound();
            };
        }
        else if (zone.form() == Form.INSCRIBED) {
            action = Component.translatable("gui.rotp_twoh.world.restore", OwText.price(restore != null
                    ? restore.price() : -1));
            OpDef op = restoreOp();
            if (restore != null && restore.status() != StateCode.OK) {
                why.add(restore.status().label());
            }
            else if (restore != null && op != null) {
                active = takes;
                run = () -> {
                    zoneGuard.press(zone.id(), now);
                    zoneWrite = new ZoneWrite(zone.id(), op.index(), OwState.now());
                    OwRequests.inscribe(host.nonce(), TargetKind.WORLD, -1, op.index(), 0, zone.index(), restore.price());
                    host.sound();
                };
            }
        }
        int aw = 0;
        if (action != null) {
            aw = PageDraw.buttonWidth(action, false);
            int bx = x + w - aw;
            boolean over = hover(bx, y + 3, aw, 16);
            PageDraw.button(g, action, bx, y + 3, aw, 16, active, active && over, null);
            if (y + ROW_H > top && y < bottom) {
                hover.zone(g, bx, y + 3, aw, 16, why);
            }
            if (active) {
                click(bx, y + 3, aw, 16, top, bottom, run);
            }
            aw += 3;
        }
        Component name = def != null ? def.nameWith(zone.optionIndex(), zone.integerValue()) : Component.literal("?");
        PageDraw.fitText(g, name, x + 20, y + 1, w - 20 - aw, INK);
        // under his own rules elsewhere the place says more than his name
        Component owner = restore != null && !restore.active() && restore.dimension() != null
                ? DimensionNames.of(restore.dimension())
                : own ? Component.translatable("gui.rotp_twoh.world.owner.you") : Component.literal(zone.owner());
        Component line = Component.translatable("gui.rotp_twoh.world.zone_line", owner, WorldModel.scopeLabel(
                zone.scope(), zone.radius(), zone.owner(), own), zone.form().state());
        // the time he set on his held rule, counting down at the line's end; at 0 the server ends it
        long left = own && zone.form() == Form.HELD ? HoldTime.secondsLeft(zone.ticksLeft(gameTime())) : -1;
        Component leftLine = left >= 0 ? Component.translatable("gui.rotp_twoh.hold.left", left) : null;
        int lw = leftLine != null ? PageDraw.width(leftLine) + 4 : 0;
        PageDraw.fitText(g, refused != null ? refused : line, x + 20, y + 11, w - 20 - aw - lw,
                refused != null ? ERROR : INK_SOFT);
        if (refused != null && y + ROW_H > top && y < bottom) {
            hover.zone(g, x + 20, y, w - 20 - aw, ROW_H - 1, name, refused, line);
        }
        if (leftLine != null) {
            PageDraw.text(g, leftLine, x + w - aw - lw, y + 11, INK);
        }
    }

    private static long gameTime() {
        var level = Minecraft.getInstance().level;
        return level != null ? level.getGameTime() : 0;
    }

    @Nullable
    private static OpDef restoreOp() {
        return op("restore_truth");
    }

    @Nullable
    private static OpDef op(String path) {
        for (OpDef op : OwState.defs().ops()) {
            if ("rotp_twoh".equals(op.id().getNamespace()) && path.equals(op.id().getPath())) {
                return op;
            }
        }
        return null;
    }

    /** The writes on the place around him that the server offers him now, ours and other mods'. */
    private static List<OpDef> areaOps() {
        List<OpDef> out = new ArrayList<>();
        for (OpDef op : OwState.defs().ops()) {
            if (op.external() && CorpseOps.listed(op, OwPricing.switchedOff(op.index()), OwModel.T_AREA,
                    TargetKind.WORLD, -1)) {
                out.add(op);
            }
        }
        return out;
    }

    /** One mod's header over its area overwrites: its first Stand's head and its name. */
    private void ownerRow(GuiGraphics g, @Nullable String owner, int x, int y, int w) {
        if (owner == null) {
            return;
        }
        int tx = x;
        if (StandIcons.draw(g, StandIcons.firstOf(owner), x, y + 2, 10)) {
            tx += 13;
        }
        PageDraw.fitText(g, Component.literal(host.modName(owner)), tx, y + 3, x + w - tx, INK_SOFT);
    }

    private void areaRow(GuiGraphics g, OpDef op, int x, int y, int w, int top, int bottom) {
        boolean chosen = op.index() == selArea;
        Component desc = op.desc();
        boolean second = OptionalText.says(desc);
        PageDraw.rowBack(g, x - 2, y, w + 2, ROW_H - 1, chosen, hover(x, y, w, ROW_H - 1));
        g.blitSprite(op.icon(), x, y + 2, 16, 16);
        PageDraw.name(g, op.name(), x + 20, second ? y + 1 : y + 6, w - 20, chosen, INK);
        if (second) {
            PageDraw.fitText(g, desc, x + 20, y + 11, w - 20, INK_SOFT);
        }
        if (y + ROW_H > top && y < bottom) {
            hover.named(g, x, y, w, ROW_H - 1, op.name(), PageDraw.width(op.name()) > w - 20);
        }
        click(x, y, w, ROW_H - 1, top, bottom, () -> {
            selArea = chosen ? -1 : op.index();
            if (!chosen) {
                selEffect = -1;
                host.external().select(op, TargetKind.WORLD, -1);
            }
            pinning = false;
            host.sound();
        });
    }

    private void effectRow(GuiGraphics g, Effect e, int x, int y, int w, int top, int bottom) {
        boolean chosen = e.index() == selEffect;
        PageDraw.rowBack(g, x - 2, y, w + 2, ROW_H - 1, chosen, hover(x, y, w, ROW_H - 1));
        g.blitSprite(e.glyph(), x + 3, y + 2, 9, 9);
        Component mag = magnitude(e.unit(), e.magnitude());
        Component name = mag != null ? Component.translatable("gui.rotp_twoh.world.effect.line", e.label(), mag)
                : e.label();
        PageDraw.name(g, name, x + 16, y + 1, w - 16, chosen, INK);
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.world.others.owner", e.owner()), x + 16, y + 11,
                w - 16, INK_SOFT);
        click(x, y, w, ROW_H - 1, top, bottom, () -> {
            selEffect = chosen ? -1 : e.index();
            selArea = -1;
            selIdentity = e.identity();
            effectsMoved = false;
            effectOp = -1;
            effectMagnitude = e.magnitude();
            pinning = false;
            host.sound();
        });
    }

    /** An effect's amount by its unit: "×3", "4 s left", or the number; null when it has none. */
    @Nullable
    static Component magnitude(String unit, double value) {
        if (Double.isNaN(value)) {
            return null;
        }
        return switch (unit) {
            case "factor", "multiplier" -> Component.literal("×" + trim(value));
            case "seconds" -> Component.translatable("gui.rotp_twoh.world.effect.left", trim(value));
            case "ticks" -> Component.translatable("gui.rotp_twoh.world.effect.left", trim(value / 20.0));
            default -> Component.literal(trim(value));
        };
    }

    static String trim(double v) {
        if (v == Math.rint(v)) {
            return Long.toString((long) v);
        }
        String s = String.format(Locale.ROOT, "%.2f", v);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    // ---------------------------------------------------------------------------------------------- right: write
    /** How many group buttons fit on a line of the page. */
    static int groupsPerLine(int w) {
        return Math.max(1, (w + GROUP_STEP - GROUP_BUTTON) / GROUP_STEP);
    }

    /**
     * The group row: a button for each group, on as many lines as the page's width needs, and the chosen group's name
     * after them (on a line of its own when the buttons leave it no room). Returns the height it took.
     */
    private int groupRow(GuiGraphics g, List<Group> groups, Group chosen, int x, int top, int w) {
        int perLine = groupsPerLine(w);
        int gx = x;
        int y = top;
        for (int i = 0; i < groups.size(); i++) {
            if (i > 0 && i % perLine == 0) {
                gx = x;
                y += GROUP_STEP;
            }
            Group each = groups.get(i);
            boolean over = hover(gx, y, GROUP_BUTTON, GROUP_BUTTON);
            PageDraw.iconFilter(g, each.sprite(), 9, gx, y, GROUP_BUTTON, each.equals(chosen), over);
            if (over) {
                tip(each.label());
            }
            click(gx, y, GROUP_BUTTON, GROUP_BUTTON, () -> {
                if (!each.key().equals(groupKey) || rulesHidden) {
                    groupKey = each.key();
                    selRule = -1;
                    order = null;
                    pinning = false;
                    rulesScroll.home();
                    host.sound();
                }
            });
            gx += GROUP_STEP;
        }
        Component name = chosen.label();
        int room = x + w - gx - 4;
        if (groups.size() > perLine && PageDraw.width(name) > room) {
            PageDraw.fitText(g, name, x, y + GROUP_STEP + 1, w, INK);
            return y + GROUP_STEP + GROUP_NAME_H - top;
        }
        PageDraw.fitText(g, name, gx + 4, y + 5, room, INK);
        return y + 22 - top;
    }

    private void ruleColumn(GuiGraphics g, PageLayout l, View view) {
        int x = l.rightX();
        int w = l.rightW();
        List<Group> groups = WorldModel.groups(WorldModel.defs());
        if (groups.isEmpty()) {
            return;
        }
        Group chosen = groups.stream().filter(each -> each.key().equals(groupKey)).findFirst().orElse(groups.get(0));
        groupKey = chosen.key();
        int y = l.top() + groupRow(g, groups, chosen, x, l.top(), w);
        Limits corpse = corpse();
        List<RuleDef> rules = new ArrayList<>();
        for (RuleDef def : WorldModel.defs()) {
            if (def.groupKey().equals(groupKey)) {
                rules.add(def);
            }
        }
        RuleDef selected = WorldModel.def(selRule);
        if (selected != null && (!rules.contains(selected) || order == null)) {
            selected = null;
            selRule = -1;
        }
        if (selected != null) {
            order = answered(selected, order);
        }
        int listTop = y;
        int detailTop = selected == null ? l.bottom() + PageLayout.DETAIL_GAP
                : PageLayout.detailTop(listTop, l.bottom(), detailHeight(selected, view, corpse, w), ROW_H);
        rulesHidden = detailTop == listTop;
        if (!rulesHidden) {
            ruleList(g, rules, selected, corpse, x, listTop, w, detailTop - PageLayout.DETAIL_GAP);
        }
        if (selected != null) {
            g.fill(x, detailTop - 2, x + w, detailTop - 1, LINE_SOFT);
            detail(g, l, selected, view, corpse, x, detailTop + 2, w);
        }
    }

    private void ruleList(GuiGraphics g, List<RuleDef> rules, @Nullable RuleDef selected, @Nullable Limits corpse, int x,
            int listTop, int w, int listBottom) {
        int rowW = w - PaperScroll.BAR_W - 3;
        // the chosen rule whole in view, also when its detail grows and the list's room shrinks under it
        rulesScroll.layout(listTop, listBottom - listTop, rules.size() * ROW_H);
        rulesScroll.keepInView(selected != null ? selected.index() : null,
                selected != null ? rules.indexOf(selected) * ROW_H : -1, ROW_H);
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - rulesScroll.offset();
        for (RuleDef def : rules) {
            if (at + ROW_H > listTop && at < listBottom) {
                ruleRow(g, def, corpse, x, at, rowW, def == selected, listTop, listBottom);
            }
            at += ROW_H;
        }
        g.disableScissor();
        list(g, rulesScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, rules.size() * ROW_H, ROW_H);
    }

    private void ruleRow(GuiGraphics g, RuleDef def, @Nullable Limits corpse, int x, int y, int w, boolean chosen,
            int top, int bottom) {
        Component locked = WorldChoices.ruleReason(def, corpse);
        PageDraw.rowBack(g, x - 2, y, w + 2, ROW_H - 1, chosen, hover(x, y, w, ROW_H - 1));
        g.blitSprite(def.icon(), x, y + 2, 16, 16);
        // the rule's name, and under it what it does; a locked one says there what lifts the lock
        Component desc = def.desc();
        boolean second = locked != null || !desc.getString().isBlank();
        PageDraw.name(g, def.name(), x + 20, second ? y + 1 : y + 6, w - 20, chosen && locked == null,
                locked != null ? INK_FAINT : INK);
        if (locked != null) {
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + 20, y + 11, INK_SOFT);
            PageDraw.fitText(g, locked, x + 31, y + 11, w - 31, INK_SOFT);
        }
        else if (second) {
            PageDraw.fitText(g, desc, x + 20, y + 11, w - 20, INK_SOFT);
        }
        if (y + ROW_H > top && y < bottom) {
            hover.named(g, x, y, w, ROW_H - 1, def.name(), PageDraw.width(def.name()) > w - 20,
                    locked != null && PageDraw.width(locked) > w - 31 ? locked : null);
        }
        click(x, y, w, ROW_H - 1, top, bottom, () -> {
            rulesScroll.showChosenAgain();
            if (selRule != def.index()) {
                selRule = def.index();
                Order first = WorldChoices.first(def, host.insideOwnRealm());
                order = first != null ? held(def, first) : null;
                realm = new RealmAnswer();
                // the box still holds what he typed for the same rule before
                numberRule = -1;
                pinning = false;
                host.sound();
            }
        });
    }

    // ---------------------------------------------------------------------------------------------- choices
    /**
     * One choice on a row: its words, chosen, locked with a reason, and what choosing it does. One that {@code turns} stands for
     * itself, and is chosen again to turn it off.
     */
    private record Chip(Component label, boolean on, @Nullable Component reason, Runnable pick, boolean turns) {
        Chip(Component label, boolean on, @Nullable Component reason, Runnable pick) {
            this(label, on, reason, pick, false);
        }
    }

    /** The chips' places on rows after a heading of {@code headW}, wrapping; [x, y, w] each, and the rows' height. */
    static int[][] place(List<Component> labels, List<Boolean> locked, int x, int w, int headW) {
        int[] widths = new int[labels.size()];
        for (int i = 0; i < widths.length; i++) {
            widths[i] = PageDraw.chipWidth(labels.get(i), locked.get(i));
        }
        return ChipRows.place(widths, x, w, headW, CHIP_H);
    }

    private int chipsHeight(List<Chip> chips, int x, int w, int headW) {
        return place(labelsOf(chips), lockedOf(chips), x, w, headW)[chips.size()][1];
    }

    private static List<Component> labelsOf(List<Chip> chips) {
        List<Component> out = new ArrayList<>();
        for (Chip c : chips) {
            out.add(c.label());
        }
        return out;
    }

    private static List<Boolean> lockedOf(List<Chip> chips) {
        List<Boolean> out = new ArrayList<>();
        for (Chip c : chips) {
            out.add(!c.on() && c.reason() != null);
        }
        return out;
    }

    private int chips(GuiGraphics g, Component heading, List<Chip> chips, int x, int y, int w, int headW) {
        PageDraw.text(g, heading, x, y + 4, INK_SOFT);
        int[][] at = place(labelsOf(chips), lockedOf(chips), x, w, headW);
        for (int i = 0; i < chips.size(); i++) {
            Chip c = chips.get(i);
            int cx = at[i][0];
            int cy = y + at[i][1];
            int cw = at[i][2];
            boolean over = hover(cx, cy, cw, CHIP_H);
            boolean locked = !c.on() && c.reason() != null;
            if (locked) {
                hover.zone(g, cx, cy, cw, CHIP_H, c.reason());
                PageDraw.notch(g, cx, cy, cw, CHIP_H, LINE_SOFT);
                PaperKit.glyph(g, PaperKit.Glyph.LOCK, cx + 2, cy + 3, INK_FAINT);
                PageDraw.text(g, c.label(), cx + 12, cy + 4, INK_FAINT);
            }
            else {
                PageDraw.filter(g, c.label(), cx, cy, cw, CHIP_H, c.on(), over);
                if (!c.on() || c.turns()) {
                    click(cx, cy, cw, CHIP_H, () -> {
                        c.pick().run();
                        host.sound();
                    });
                }
            }
        }
        return at[chips.size()][1];
    }

    private List<Chip> optionChips(RuleDef def, Order o, @Nullable Limits corpse) {
        List<Chip> out = new ArrayList<>();
        for (int i = 0; i < def.options().size(); i++) {
            int option = i;
            out.add(new Chip(def.option(i), o.optionIndex() == i, WorldChoices.optionReason(def, i, corpse),
                    () -> update(current -> current.withOption(option))));
        }
        return out;
    }

    private List<Chip> scopeChips(RuleDef def, Order o, View view, @Nullable Limits corpse) {
        List<Chip> out = new ArrayList<>();
        for (ScopeChoice s : WorldChoices.scopes(def, host.insideOwnRealm())) {
            out.add(new Chip(s.label(view.dimensionCount()), s.is(o), WorldChoices.scopeReason(def, s, o.form(), view, corpse),
                    () -> update(current -> current.withScope(s.scope(), s.radius()))));
        }
        return out;
    }

    /** The forms, and beside them whether it is written for his own Dark Dimension only. */
    private List<Chip> formChips(RuleDef def, Order o, View view, @Nullable Limits corpse) {
        List<Chip> out = new ArrayList<>();
        for (Form f : def.forms()) {
            out.add(new Chip(f.label(), o.form() == f, WorldChoices.formReason(def, f, o.scope(), view, corpse),
                    () -> update(current -> held(def, current.withForm(f)))));
        }
        for (Switch each : switches(def, o)) {
            out.add(new Chip(each.name(), each.on(), null, realm::turn, true));
        }
        return out;
    }

    private List<Switch> switches(RuleDef def, Order o) {
        return def.hasRealmSwitch(o.scope(), o.form()) ? realm.switches() : List.of();
    }

    /** What he writes, with his answer where he has one to give. */
    private Order answered(RuleDef def, Order o) {
        return o.withPermanent(!switches(def, o).isEmpty() && realm.lasts());
    }

    private static int headWidth() {
        int w = 0;
        for (String k : new String[] {"option", "scope", "form"}) {
            w = Math.max(w, PageDraw.width(Component.translatable("gui.rotp_twoh.world." + k)));
        }
        w = Math.max(w, PageDraw.width(Component.translatable(HoldField.LABEL)));
        return w + 4;
    }

    private static int numberHeight(RuleDef def) {
        return PaperKit.CONTROL_HEIGHT + 2 + (def.defaultValue() == null ? 0 : 12);
    }

    /** A typed rule's number: the box, and under it vanilla's default where the server told it. Returns the height it took. */
    private int numberRow(GuiGraphics g, RuleDef def, int x, int y, int w, int headW) {
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.world.option"), x, y + 5, INK_SOFT);
        if (numberRule != def.index() && numberField != null) {
            numberRule = def.index();
            Integer start = order != null ? order.integerValue() : null;
            numberField.setValue(start != null ? Integer.toString(start) : "");
        }
        int fx = x + headW;
        int fw = Math.min(w - headW, 80);
        if (numberField != null) {
            if (!numberField.isFocused()) {
                normalise();
            }
            numberField.visible = true;
            numberField.place(fx, y, fw, PaperKit.CONTROL_HEIGHT);
            numberField.render(g, mouseX, mouseY, partialTick);
        }
        if (def.defaultValue() != null) {
            PageDraw.fitText(g, Component.translatable("editGamerule.default", def.defaultValue()), fx,
                    y + PaperKit.CONTROL_HEIGHT + 2, w - headW, INK_SOFT);
        }
        return numberHeight(def);
    }

    /** The detail's height: the chip rows, the price line (11), the band, the buttons (4 + 18), the slot picker while
     * pinning. */
    private int detailHeight(RuleDef def, View view, @Nullable Limits corpse, int w) {
        Order o = order;
        int x = 0;
        int headW = headWidth();
        int h = 0;
        if (def.integer()) {
            h += numberHeight(def);
        }
        else if (!def.options().isEmpty()) {
            h += chipsHeight(optionChips(def, o, corpse), x, w, headW) + 2;
        }
        h += chipsHeight(scopeChips(def, o, view, corpse), x, w, headW) + 2;
        h += chipsHeight(formChips(def, o, view, corpse), x, w, headW) + 3;
        if (o.form() == Form.HELD) {
            h += HoldField.HEIGHT;
        }
        h += 11;
        int pinned = host.slots().answerHeight(w);
        h += pinned > 0 ? pinned + 2 : 0;
        Component why = WorldChoices.reason(def, o, view, corpse);
        if (why == null) {
            why = refused(o);
        }
        if (why != null) {
            h += PageDraw.bandHeight(why, w) + 2;
        }
        h += 4 + 18;
        if (pinning) {
            h += SlotPicker.HEIGHT;
        }
        return h;
    }

    private void detail(GuiGraphics g, PageLayout l, RuleDef def, View view, @Nullable Limits corpse, int x, int top,
            int w) {
        Order o = order;
        int headW = headWidth();
        int y = top;
        if (def.integer()) {
            y += numberRow(g, def, x, y, w, headW);
        }
        else if (!def.options().isEmpty()) {
            y += chips(g, Component.translatable("gui.rotp_twoh.world.option"), optionChips(def, o, corpse), x, y, w,
                    headW) + 2;
        }
        y += chips(g, Component.translatable("gui.rotp_twoh.world.scope"), scopeChips(def, o, view, corpse), x, y, w,
                headW) + 2;
        y += chips(g, Component.translatable("gui.rotp_twoh.world.form"), formChips(def, o, view, corpse), x, y, w,
                headW) + 3;
        if (o.form() == Form.HELD) {
            HoldKey key = holdKey(def);
            y += hold.draw(g, key, false, -1, o.holdSeconds(), seconds -> {
                update(current -> current.withHoldSeconds(seconds));
                hold.send(host.nonce(), key, seconds);
            }, x, x + headW, y, w, mouseX, mouseY, partialTick);
        }
        WorldPricing.Quote q = WorldPricing.quote(o, view.dimensionCount());
        long souls = host.souls();
        long missing = q.missing(souls);
        Component price = price(o, q);
        Component have = missing > 0 ? Component.translatable("gui.rotp_twoh.page.short", OwText.souls(missing))
                : Component.translatable("gui.rotp_twoh.world.price.have", OwText.souls(souls));
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.world.price.line", price, have), x, y, w,
                missing > 0 ? ERROR : INK);
        y += 11;
        int pinned = host.slots().answer(g, x, y, w);
        y += pinned > 0 ? pinned + 2 : 0;
        Component why = WorldChoices.reason(def, o, view, corpse);
        Component refused = refused(o);
        if (why != null) {
            y += PageDraw.band(g, x, y, w, why, PaperKit.Glyph.LOCK, INK_SOFT, null) + 2;
        }
        else if (refused != null) {
            y += PageDraw.band(g, x, y, w, refused, PaperKit.Glyph.WARNING, ERROR, null) + 2;
        }
        int by = l.bottom() - 18;
        if (pinning) {
            slotPicker(g, o, x, by - SlotPicker.HEIGHT, w);
        }
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        int bw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        boolean can = canWrite(def, o, view, corpse);
        PageDraw.button(g, inscribe, x, by, bw, 18, can, can && hover(x, by, bw, 18), null);
        if (can) {
            click(x, by, bw, 18, () -> {
                stopTyping();
                write(order != null ? order : o);
            });
        }
        hover.zone(g, x, by, bw, 18, OwState.busy());
        int px = x + bw + 3;
        Component pin = Component.translatable("gui.rotp_twoh.page.pin");
        int pw = Math.min(x + w - px, PageDraw.buttonWidth(pin, true));
        boolean whole = WorldChoices.complete(def, o);
        PageDraw.button(g, pin, px, by, pw, 18, whole, whole && hover(px, by, pw, 18), PageDraw.PIN);
        if (whole) {
            click(px, by, pw, 18, () -> {
                pinning = !pinning;
                host.sound();
            });
        }
    }

    /** Whether he can write the rule now: nothing locks it, his souls cover it, and he is not charging already. */
    private boolean canWrite(RuleDef def, Order o, View view, @Nullable Limits corpse) {
        return WorldChoices.complete(def, o) && WorldChoices.reason(def, o, view, corpse) == null
                && WorldPricing.quote(o, view.dimensionCount()).missing(host.souls()) == 0 && OwState.busy() == null;
    }

    /** The page closes as he begins to speak; on a refusal it stays and says why. */
    private void write(Order o) {
        asked = o;
        askedAt = OwState.now();
        OwRequests.inscribeWorld(host.nonce(), o,
                WorldPricing.quote(o, WorldModel.view().dimensionCount()).opening());
        host.sound();
    }

    /** Why the server did not write this very rule; null once anything about it is changed. */
    @Nullable
    private Component refused(Order o) {
        WriteReceipts.Line told = !o.equals(asked) ? null
                : WriteReceipts.lineFor(OwState.receiptsSince(askedAt), TargetKind.WORLD, -1, -1);
        return told == null || told.result().succeeded() ? null : OwFeedback.line(List.of(told.result()));
    }

    /** A price per second: two decimals at most, none when whole. */
    static String rate(double perSecond) {
        return perSecond >= 100 ? OwText.souls(Math.round(perSecond)) : trim(perSecond);
    }

    /** Below this a rate per second reads as one soul every so many seconds (two decimals would round it away). */
    static final double SLOW_RATE = 0.1;

    /** The seconds one soul of upkeep lasts: whole from 100 up, else one decimal at most. */
    static String secondsPerSoul(double perSecond) {
        double seconds = 1.0 / perSecond;
        return seconds >= 100 ? OwText.souls(Math.round(seconds)) : trim(Math.round(seconds * 10) / 10.0);
    }

    /**
     * The price line's first half: held (opening and upkeep) or inscribed. The quote already holds the realm factor and
     * the server's multiplier.
     */
    static Component price(Order o, WorldPricing.Quote q) {
        boolean upkeep = o.form() == Form.HELD && q.perSecond() > 0;
        boolean slow = upkeep && q.perSecond() < SLOW_RATE;
        String perSecond = upkeep ? (slow ? secondsPerSoul(q.perSecond()) : rate(q.perSecond())) : "";
        if (upkeep) {
            return Component.translatable(slow ? "gui.rotp_twoh.world.price.held_slow" : "gui.rotp_twoh.world.price.held",
                    OwText.price(q.opening()), perSecond);
        }
        return Component.translatable("gui.rotp_twoh.world.price.inscribed", OwText.price(q.opening()));
    }

    private void slotPicker(GuiGraphics g, Order o, int x, int y, int w) {
        List<Preset> presets = host.presets();
        SlotPicker.draw(g, presets, x, y, w, mouseX, mouseY);
        for (int i = 0; i < SlotPicker.SLOTS; i++) {
            int[] at = SlotPicker.slot(i, x, y, w);
            int slot = i;
            click(at[0], at[1], at[2], at[3], () -> {
                // an earlier refusal of this rule would stand beside a refusal of the pin
                asked = null;
                OwRequests.pinWorld(host.nonce(), o, slot);
                host.slots().pinned(-1);
                pinning = false;
                host.sound();
            });
        }
    }

    // ---------------------------------------------------------------------------------------------- right: an effect
    /** Cancel or, when the effect allows it, alter another user's effect (brief 16.3): a flat price, written at once. */
    private void effectColumn(GuiGraphics g, PageLayout l, Effect e) {
        int x = l.rightX();
        int w = l.rightW();
        int y = l.top();
        Component heading = Component.translatable("gui.rotp_twoh.world.effect.line", e.label(),
                Component.translatable("gui.rotp_twoh.world.others.owner", e.owner()));
        g.blitSprite(e.glyph(), x, y + 3, 9, 9);
        PageDraw.bold(g, heading, x + 12, y + 3, w - 12, INK);
        y += 16;
        Component mag = magnitude(e.unit(), e.magnitude());
        if (mag != null) {
            PageDraw.fitText(g, mag, x, y, w, INK_SOFT);
            y += 12;
        }
        List<OpDef> ops = new ArrayList<>();
        OpDef cancel = op("world_effect_cancel");
        OpDef alter = op("world_effect_alter");
        if (cancel != null) {
            ops.add(cancel);
        }
        if (alter != null && e.alterable()) {
            ops.add(alter);
        }
        if (ops.isEmpty()) {
            return;
        }
        OpDef chosen = OwState.defs().op(effectOp).filter(ops::contains).orElse(ops.get(0));
        effectOp = chosen.index();
        int bx = x;
        for (OpDef op : ops) {
            Component label = Component.translatableWithFallback(op.key() + ".short", OwText.words(op.id().toString()));
            int bw = PageDraw.width(label) + 22;
            boolean on = op == chosen;
            boolean over = hover(bx, y, bw, 18);
            PageDraw.filter(g, Component.empty(), bx, y, bw, 18, on, over);
            g.blitSprite(op.icon(), bx + 2, y + 1, 16, 16);
            PageDraw.text(g, label, bx + 19, y + 5, on ? INK : INK_SOFT);
            click(bx, y, bw, 18, () -> {
                if (effectOp != op.index()) {
                    effectOp = op.index();
                    effectMagnitude = e.magnitude();
                    host.sound();
                }
            });
            bx += bw + 2;
        }
        y += 22;
        double magnitude = 0;
        if (chosen == alter && e.max() > e.min()) {
            Component unit = Component.translatable("overwrite.rotp_twoh.unit." + e.unit());
            PageDraw.text(g, unit, x, y + 5, INK_SOFT);
            int sx = x + Math.max(28, PageDraw.width(unit) + 6);
            int sw = Math.max(SLIDER_W_MIN, x + w - sx);
            effectMagnitude = Mth.clamp(Double.isNaN(effectMagnitude) ? e.min() : effectMagnitude, e.min(), e.max());
            double frac = (effectMagnitude - e.min()) / (e.max() - e.min());
            boolean hot = hover(sx, y, sw, 16) || sliderDrag;
            Component shown = magnitude(e.unit(), effectMagnitude);
            PageDraw.slider(g, sx, y, sw, 16, frac, shown != null ? shown.getString() : trim(effectMagnitude), hot);
            double min = e.min();
            double max = e.max();
            double step = effectStep(e.unit(), min, max);
            click(sx, y, sw, 16, () -> {
                sliderX = sx;
                sliderW = sw;
                sliderMin = min;
                sliderMax = max;
                sliderStep = step;
                sliderDrag = true;
                slideTo(mouseX);
            });
            magnitude = effectMagnitude;
            y += 22;
        }
        // main's R8: no option, no shape, no record for a world effect; the row is its index
        OwPricing.Query q = new OwPricing.Query(chosen, TargetKind.WORLD, e.index(), magnitude, -1, false, -1);
        long price = OwPricing.price(q);
        long souls = host.souls();
        boolean short_ = price > souls;
        Component line = short_ ? Component.translatable("gui.rotp_twoh.page.price_short", OwText.price(price),
                OwText.souls(price - souls)) : Component.translatable("gui.rotp_twoh.page.price", OwText.price(price),
                        OwText.souls(souls));
        PageDraw.fitText(g, line, x, y, w, short_ ? ERROR : INK);
        y += 14;
        CorpseCaps.Need lock = CorpseCaps.lock(CorpseCaps.of(chosen.id()), CorpsePower.mask(), List.of());
        StateCode state = OwPricing.availability(q);
        Component why = lock != null ? lock.needs() : state != StateCode.OK ? state.label() : null;
        EffectWrite mine = effectWrite != null && effectWrite.row() == e.index() ? effectWrite : null;
        WriteReceipts.Line told = mine != null && mine.op() == chosen.index() ? mine.answer() : null;
        if ((told == null || PageDraw.receipt(g, told.result(), x, y, w) == 0) && why != null && !effectWrote.stands(q)) {
            PageDraw.band(g, x, y, w, why, PaperKit.Glyph.LOCK, INK_SOFT, null);
        }
        int by = l.bottom() - 18;
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        int iw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        boolean can = why == null && PagePrices.payable(price, souls)
                && effectWrote.takes(q.target(), q.row(), chosen.index(), OwState.now());
        PageDraw.button(g, inscribe, x, by, iw, 18, can, can && hover(x, by, iw, 18), null);
        if (can) {
            click(x, by, iw, 18, () -> {
                long now = OwState.now();
                if (!effectWrote.takes(q.target(), q.row(), chosen.index(), now)) {
                    return;
                }
                effectWrite = new EffectWrite(e.index(), chosen.index(), e.glyph(), heading, now);
                effectWrote.pressed(q.target(), q.row(), chosen.index(), q, OwState.lastReceipt(), now);
                OwRequests.inscribe(host.nonce(), q.target(), q.row(), chosen.index(), q.magnitude(), -1, price);
                host.sound();
            });
        }
        back(g, x + iw + 3, by);
    }

    /** Where the effect he wrote on stood, once it is off the list: why it was not his write that took it off. */
    private void endedEffect(GuiGraphics g, PageLayout l, EffectWrite write, WriteReceipts.Line told) {
        int x = l.rightX();
        int w = l.rightW();
        g.blitSprite(write.glyph(), x, l.top() + 3, 9, 9);
        PageDraw.bold(g, write.heading(), x + 12, l.top() + 3, w - 12, INK);
        PageDraw.receipt(g, told.result(), x, l.top() + 18, w);
        back(g, x, l.bottom() - 18);
    }

    private void back(GuiGraphics g, int x, int y) {
        Component back = Component.translatable("gui.rotp_twoh.form.back");
        int w = Math.max(44, PageDraw.buttonWidth(back, false));
        PageDraw.button(g, back, x, y, w, 18, true, hover(x, y, w, 18), null);
        click(x, y, w, 18, () -> {
            selEffect = -1;
            host.sound();
        });
    }

    private void slideTo(double mx) {
        double frac = Mth.clamp((mx - sliderX - 1) / Math.max(1, sliderW - 4), 0, 1);
        effectMagnitude = effectValue(frac, sliderMin, sliderMax, sliderStep);
    }

    /**
     * The alter slider's step. A provider's "multiplier" (Neo's bullet time at 0.25, a gravity shift between 0 and 1)
     * moves by a fraction fine enough to reach a quarter and a half; an amount in ticks by whole seconds; other units
     * move by whole steps.
     */
    static double effectStep(String unit, double min, double max) {
        if ("ticks".equals(unit)) {
            return 20;
        }
        if (!"factor".equals(unit) && !"multiplier".equals(unit)) {
            return 1;
        }
        double span = max - min;
        for (double step : MULTIPLIER_STEPS) {
            if (span <= step * MULTIPLIER_STOPS) {
                return step;
            }
        }
        return Math.max(1, Math.ceil(span / MULTIPLIER_STOPS));
    }

    /** The value at a fraction of the track, on a whole multiple of the step and inside the effect's bounds. */
    static double effectValue(double frac, double min, double max, double step) {
        double v = min + frac * (max - min);
        if (step > 0) {
            // A multiple of the step, not of min plus steps: a lower bound such as Float.MIN_VALUE stays reachable.
            v = Math.round(Math.round(v / step) * step * 1e6) / 1e6;
        }
        return Mth.clamp(v, min, max);
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        if (numberField != null && numberField.visible && numberField.isMouseOver(mx, my) || hold.over(mx, my)) {
            return false;
        }
        stopTyping();
        for (Object[] bar : bars) {
            PaperScroll scroll = (PaperScroll) bar[0];
            int[] r = (int[]) bar[1];
            if (scroll.scrolls() && mx >= r[2] - 1 && mx < r[2] + PaperScroll.BAR_W + 1 && my >= r[1] && my < r[3]) {
                scroll.press(my, r[4]);
                dragging = scroll.dragging() ? scroll : null;
                return true;
            }
        }
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3] && my >= b[4] && my < b[5]) {
                if (effectWrite != null && !effectWrite.waits()) {
                    effectWrite = null;
                }
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    boolean drag(double mx, double my) {
        if (dragging != null) {
            dragging.drag(my);
            return true;
        }
        if (realmDrag) {
            realmTo(mx);
            return true;
        }
        if (sliderDrag) {
            slideTo(mx);
            return true;
        }
        return false;
    }

    boolean release() {
        if (dragging != null) {
            dragging.release();
            dragging = null;
            return true;
        }
        if (realmDrag) {
            realmDrag = false;
            RealmSize.release(System.currentTimeMillis());
            host.sound();
            return true;
        }
        if (sliderDrag) {
            sliderDrag = false;
            host.sound();
            return true;
        }
        return false;
    }

    boolean scroll(double mx, double my, double amount) {
        int[] s = realmSlider;
        RealmSize.Synced realm = RealmSize.synced();
        if (s != null && realm != null && amount != 0 && mx >= s[0] && my >= s[1] && mx < s[0] + s[2]
                && my < s[1] + s[3]) {
            // one position a notch, sent once the wheel rests
            RealmSize.choose(RealmSize.step(RealmSize.shown(), realm.cap(), realm.min(), amount > 0 ? 1 : -1),
                    System.currentTimeMillis());
            return true;
        }
        for (Object[] bar : bars) {
            PaperScroll scroll = (PaperScroll) bar[0];
            int[] r = (int[]) bar[1];
            if (mx >= r[0] && mx < r[2] + 2 && my >= r[1] && my < r[3]) {
                scroll.wheel(amount, r[4]);
                return true;
            }
        }
        return false;
    }

    /** The paging keys move the list under the pointer, else the rules. */
    boolean key(int key) {
        PaperScroll target = rulesScroll;
        for (Object[] bar : bars) {
            int[] r = (int[]) bar[1];
            if (mouseX >= r[0] && mouseX < r[2] + 2 && mouseY >= r[1] && mouseY < r[3]) {
                target = (PaperScroll) bar[0];
            }
        }
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> target.page(-1, ROW_H);
            case GLFW.GLFW_KEY_PAGE_DOWN -> target.page(1, ROW_H);
            case GLFW.GLFW_KEY_HOME -> target.home();
            case GLFW.GLFW_KEY_END -> target.end();
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Enter writes the chosen rule when nothing stops it. */
    boolean enter() {
        if (selArea >= 0 && selEffect < 0) {
            OwState.defs().op(selArea).ifPresent(op -> host.external().enter(op, TargetKind.WORLD, -1));
            return true;
        }
        RuleDef def = WorldModel.def(selRule);
        Order o = def == null || order == null ? null : answered(def, order);
        if (selEffect >= 0 || o == null || !canWrite(def, o, WorldModel.view(), corpse())) {
            return false;
        }
        write(o);
        return true;
    }

    /** A new page session forgets the picked effect; the rule and its choices stay, but not that he wants to pay it in full. */
    void newSession() {
        realm = new RealmAnswer();
        selEffect = -1;
        selArea = -1;
        selIdentity = "";
        effectsMoved = false;
        effectWrite = null;
        zoneWrite = null;
        pinning = false;
        leftScroll.home();
    }

    @Nullable
    Order order() {
        return order;
    }
}
