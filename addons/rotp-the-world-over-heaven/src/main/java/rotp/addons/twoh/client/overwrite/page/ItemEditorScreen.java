package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.OptionalText;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.ItemPricing;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwFeedback;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.edit.ItemEditModel;
import rotp.addons.twoh.client.overwrite.edit.ItemEditModel.Mode;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;

/**
 * The effect editor (canon brief 9): opened from the Truth Page on a stack in his hand or in a cell, in the page's Over
 * Heaven window.
 * Left: the mode (while held, when eaten), up to the server's cap of effects with a level stepper and each one's share,
 * one time for all of them or permanent. Right: the stack, its durability (extra durability, unbreakable), never
 * consumed, the total alone (P-12), and the buttons. Every control is reached with Tab and worked with Enter, Space and
 * the arrow keys. One press writes everything that is changed for the total on show, or nothing and says why; the editor
 * stays open and follows the stack.
 */
public final class ItemEditorScreen extends Screen {
    private static final int ROW_H = 21;
    private static final ResourceLocation ADD = PageDraw.sprite("overwrite/action/inscribe");

    /** A control: where it is, what Enter does, what the arrow keys do. */
    private record Control(int x, int y, int w, int h, @Nullable Runnable press, @Nullable IntConsumer adjust) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    private final Screen parent;
    private final Component head;
    private SessionNonce nonce;
    /** The hand or the cell that the stack is in. */
    private PageOps.Target target;
    private final ItemEditModel model;
    private final RealmAnswer realm = new RealmAnswer();
    /** The stack the model follows, as the server last sent it. */
    private OwItems.Held seen;

    /** The last press still waits for its answer; {@link #before} numbers the newest one there was when it went out. */
    private boolean waiting;
    private PageOps.Target pressedOn;
    private long pressedAt;
    private long before;
    private final OnePress enter = new OnePress();

    /** Why the last press wrote nothing; it goes when the player changes something. */
    private record Told(Component text, ItemEditModel.Request then) {}

    @Nullable
    private Told told;

    /**
     * One frame's view of a request: its price (negative: none, or not yet) and why the server refuses it. {@code lasts}: it
     * does not end with his Dark Dimension.
     */
    private record Offer(ItemEditModel.Request request, boolean lasts, long total, boolean quoted, @Nullable Component refusal) {}

    /** The changes as they stand, and taking the grant off; null when there is nothing of the kind. */
    @Nullable
    private Offer changes;
    @Nullable
    private Offer removal;
    /** The row the effect list is choosing for (rows().size() to add one), or -1 while it is shut. */
    private int picking = -1;
    private static final int PICK_ROW_H = 14;
    private final PaperScroll pickScroll = new PaperScroll();
    @Nullable
    private PageField pickSearch;
    private String pickQuery = "";
    private boolean draggingTime;
    private boolean draggingExtra;
    private int sliderX;
    private int sliderW;
    private PageLayout layout = PageLayout.of(420, 300);
    private int mouseX;
    private int mouseY;
    private final List<Control> controls = new ArrayList<>();
    private int focus = -1;
    private final PageHover hover = new PageHover();

    /**
     * {@code head}: the words on the frame, as on the page it came from. {@code target}: the hand or the cell that
     * {@code held} is in; its kind is one of {@link OwItems#followed}.
     */
    public ItemEditorScreen(Screen parent, Component head, SessionNonce nonce, PageOps.Target target, OwItems.Held held) {
        super(Component.translatable("gui.rotp_twoh.item_edit.title"));
        this.parent = parent;
        this.head = head;
        this.nonce = nonce;
        this.target = target;
        this.pressedOn = target;
        this.model = new ItemEditModel(held, OwItems.rules(), ItemPricing.get());
        this.seen = held;
        model.limit(limits());
    }

    /** What his parts allow him to write on an item now, as the page knows it. */
    private static ItemEditModel.Limits limits() {
        var grant = CorpseLimitText.values(TheWorldOverHeavenAddon.id("item_aura"));
        var durability = CorpseLimitText.values(TheWorldOverHeavenAddon.id("item_durability"));
        ItemEditModel.Limits none = ItemEditModel.Limits.NONE;
        return new ItemEditModel.Limits(grant.getOrDefault("max_effects", (double) none.effects()).intValue(),
                grant.getOrDefault("max_level", (double) none.level()).intValue(),
                durability.getOrDefault("max_bonus_percent", none.bonusPercent()));
    }

    private long gameTime() {
        return minecraft != null && minecraft.level != null ? minecraft.level.getGameTime()
                : net.minecraft.client.Minecraft.getInstance().level != null
                        ? net.minecraft.client.Minecraft.getInstance().level.getGameTime() : 0;
    }

    @Override
    protected void init() {
        hover.reset();
        enter.shown();
        layout = PageLayout.of(width, height);
        pickSearch = PageField.search(font, Component.translatable("gui.rotp_twoh.item_edit.picker.search"));
        pickSearch.setMaxLength(60);
        pickSearch.setHint(Component.translatable("gui.rotp_twoh.item_edit.picker.search"));
        pickSearch.setValue(pickQuery);
        pickSearch.setResponder(value -> {
            pickQuery = value;
            pickScroll.home();
        });
        addWidget(pickSearch);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Back to the page the editor came from. */
    private void back() {
        minecraft.setScreen(parent);
    }

    @Override
    public void onClose() {
        if (picking >= 0) {
            picking = -1;
            return;
        }
        back();
    }

    /** The page's own rules close the editor too: the session ends, TWOH goes, the host switches it off. */
    @Override
    public void tick() {
        Page page = OwState.page();
        long now = gameTime();
        if (page != null && OwState.renewalOf(page.nonce(), nonce)) {
            // H5-D2 part 2: the page's session was renewed under the editor
            nonce = page.nonce();
        }
        if (page == null || !OwModel.sameSession(page.nonce(), nonce) || now > page.expiresAt()
                || minecraft.player == null || !TwohStands.isTwoh(minecraft.player) || OwState.twohDisabled()) {
            OwRequests.pageClose(nonce);
            minecraft.setScreen(null);
            return;
        }
        PageKeepAlive.tick(nonce, now);
        PageRenewal.tick(nonce, now);
        listen(now);
        target = PageOps.now(target);
        OwItems.Held held = PageOps.stack(page, target.kind(), target.row());
        if (held == null) {
            back();
            return;
        }
        if (held != seen) {
            follow(held);
        }
        model.limit(limits());
    }

    /** The answer to the last press: the server's receipt, or its refusal to take the press at all. */
    private void listen(long now) {
        if (!waiting) {
            return;
        }
        WriteReceipts.Line line = WriteReceipts.answer(OwState.receiptsAfter(before), pressedOn.kind(), pressedOn.row());
        OwItems.Refusal skipped = line == null && now - pressedAt > 5
                ? OwItems.refusal(pressedOn.kind(), pressedOn.row(), pressedAt) : null;
        if (line == null && skipped == null) {
            return;
        }
        waiting = false;
        OwQuotes.invalidate(pressedOn.kind(), pressedOn.row());
        if (line != null && line.result().succeeded()) {
            model.written();
            told = null;
            return;
        }
        told = new Told(line != null ? answer(line.result()) : refused(-1, skipped.reason()), model.request());
    }

    /** The stack as the server shows it now; a change of the stack is no change of the player's. */
    private void follow(OwItems.Held held) {
        if (!held.item().equals(seen.item()) || held.count() != seen.count()) {
            OwQuotes.invalidate(target.kind(), target.row());
        }
        boolean untouched = told != null && told.then().equals(model.request());
        seen = held;
        model.rebase(held);
        told = untouched ? new Told(told.text(), model.request()) : null;
    }

    /** Why the server wrote nothing, with the one change it is about when there is one. */
    private static Component answer(OwModel.Result result) {
        if (result.code() == ResultCode.REFUSED && result.reason() != StateCode.PRICE_CHANGED) {
            return refused(result.opIndex(), why(result.reason(), result.need(), result.opIndex()));
        }
        Component line = OwFeedback.line(List.of(result));
        return line != null ? line : Component.translatable("overwrite.rotp_twoh.result.not_applied");
    }

    private static Component refused(int opIndex, Component why) {
        return OwState.defs().op(opIndex)
                .map(op -> Component.translatable("gui.rotp_twoh.item_edit.refused.part", op.name(), why))
                .orElseGet(() -> Component.translatable("gui.rotp_twoh.item_edit.refused", why));
    }

    private static Component why(@Nullable StateCode code, @Nullable CorpseCaps.Need need, int opIndex) {
        if (need == null && (code == StateCode.CORPSE_THRESHOLD || code == StateCode.CORPSE_LIMIT)) {
            need = OwState.defs().op(opIndex).map(op -> missing(op.id())).orElse(null);
        }
        return CorpseCaps.reason(code, need);
    }

    /** The part of the Saint's Corpse that an operation needs next; null when nothing is missing. */
    @Nullable
    private static CorpseCaps.Need missing(ResourceLocation op) {
        CorpseCaps.Entry entry = CorpseCaps.of(op);
        CorpseCaps.Need lock = CorpseCaps.lock(entry, CorpsePower.mask(), List.of());
        return lock != null ? lock : CorpseCaps.raise(entry, CorpsePower.mask());
    }

    /** A choice his parts hold back names the part that opens it. */
    private void heldBack(GuiGraphics g, int x, int y, int w, int h, String op) {
        CorpseCaps.Need need = missing(TheWorldOverHeavenAddon.id(op));
        if (need != null) {
            hover.zone(g, x, y, w, h, need.needs());
        }
    }

    /** The server's price for all of a request at once; the shared formula's where it quotes nothing. */
    private Offer offer(ItemEditModel.Request request, java.util.function.LongSupplier local) {
        OpDef chief = chief(request);
        boolean lasts = chief != null && realm.lasts(chief, -1);
        OwQuotes.Key key = OwQuotes.Key.itemEdit(target.kind(), target.row(), chief != null ? chief.index() : -1,
                edit(request), lasts);
        boolean quoted = OwQuotes.answers(nonce, key);
        OwQuotes.Answer answer = OwQuotes.answer(nonce, key, gameTime());
        Component refusal = answer == null || answer.state() == StateCode.OK ? null
                : refused(answer.refusedOp(), why(answer.state(), null, answer.refusedOp()));
        return new Offer(request, lasts, PagePrices.shown(answer, quoted, () -> part(local.getAsLong())), quoted, refusal);
    }

    /**
     * The changes as they stand. What is to last is written whole: it may be on the stack only for as long as his Dark
     * Dimension is there, which is for the server to say.
     */
    @Nullable
    private Offer changes() {
        OpDef chief = chief(model.request());
        if (chief == null || !realm.lasts(chief, -1)) {
            return model.changed() ? offer(model.request(), model::total) : null;
        }
        Offer whole = offer(model.whole(), model::total);
        return model.changed() || whole.refusal() == null ? whole : null;
    }

    /** What is paid of the price of one of the changes. */
    private long part(long souls) {
        OpDef chief = chief(model.request());
        return chief == null ? souls : realm.price(souls, chief, -1);
    }

    @Nullable
    private static OpDef op(String path) {
        for (OpDef op : OwState.defs().ops()) {
            if (path.equals(op.id().getPath())) {
                return op;
            }
        }
        return null;
    }

    private void sound() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1F, 0.35F));
    }

    // ---------------------------------------------------------------------------------------------- render
    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    private Control control(int x, int y, int w, int h, @Nullable Runnable press, @Nullable IntConsumer adjust) {
        Control c = new Control(x, y, w, h, press, adjust);
        controls.add(c);
        return c;
    }

    private boolean focused(Control c) {
        return focus >= 0 && focus < controls.size() && controls.get(focus) == c;
    }

    private void ring(GuiGraphics g, Control c) {
        if (focused(c)) {
            PageDraw.notch(g, c.x() - 1, c.y() - 1, c.w() + 2, c.h() + 2, INK);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        layout = PageLayout.of(width, height);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        int keep = focus;
        controls.clear();
        hover.begin(mouseX, mouseY);
        PageDraw.window(g, layout);
        changes = changes();
        removal = model.hasGrant() ? offer(model.removal(), () -> 1) : null;
        PageDraw.divider(g, layout);
        left(g);
        if (picking >= 0) {
            picker(g, partialTick);
        }
        else {
            right(g);
        }
        if (pickSearch != null) {
            pickSearch.visible = picking >= 0;
        }
        PageDraw.frame(g, layout, head);
        focus = keep < controls.size() ? keep : -1;
        hover.end(g, width, height);
    }

    private Component price(long value) {
        return Component.literal(value < 0 ? "—" : OwText.souls(value));
    }

    private static Component roman(int level) {
        return Component.translatableWithFallback("enchantment.level." + level, Integer.toString(level));
    }

    @Nullable
    private static Holder<MobEffect> effect(ResourceLocation id) {
        return BuiltInRegistries.MOB_EFFECT.getHolder(ResourceKey.create(Registries.MOB_EFFECT, id)).orElse(null);
    }

    private static Component effectName(ResourceLocation id) {
        Holder<MobEffect> h = effect(id);
        return h != null ? h.value().getDisplayName() : Component.literal(OwText.words(id.toString()));
    }

    private void effectIcon(GuiGraphics g, ResourceLocation id, int x, int y, int size) {
        Holder<MobEffect> h = effect(id);
        if (h != null) {
            TextureAtlasSprite sprite = minecraft.getMobEffectTextures().get(h);
            g.blit(x, y, 0, size, size, sprite);
        }
    }

    // ---------------------------------------------------------------------------------------------- left column
    private void left(GuiGraphics g) {
        int lx = layout.leftX();
        int lw = layout.leftW();
        int y = layout.top() + 1;
        int x = lx;
        for (Mode m : Mode.values()) {
            Component label = Component.translatable("gui.rotp_twoh.item_edit.mode." + (m == Mode.HELD ? "held" : "eaten"));
            int bw = PageDraw.width(label) + 14;
            boolean allowed = m != Mode.HELD || model.heldAllowed();
            Control c = control(x, y, bw, 16, allowed ? () -> {
                model.setMode(m);
                sound();
            } : null, null);
            if (allowed) {
                PageDraw.filter(g, label, x, y, bw, 16, model.mode() == m, hover(x, y, bw, 16));
            }
            else {
                PageDraw.button(g, label, x, y, bw, 16, false, false, null);
                // the stack-of-one rule waits in the greyed choice's hover hint (P-12)
                hover.zone(g, x, y, bw, 16, Component.translatable("gui.rotp_twoh.item_edit.mode.held.single",
                        model.held().count()));
            }
            ring(g, c);
            x += bw + 2;
        }
        y += 23;
        PageDraw.fold(g, lx, y, lw, Component.translatable("gui.rotp_twoh.item_edit.effects"), -1, true);
        y += 14;
        int r = lx + lw;
        for (int i = 0; i < model.rows().size(); i++) {
            ItemEditModel.Row row = model.rows().get(i);
            final int at = i;
            PageDraw.rowBack(g, lx - 2, y, lw + 2, ROW_H - 1, picking == i, hover(lx, y, lw - 98, ROW_H - 1));
            effectIcon(g, row.effect(), lx, y + 1, 18);
            Control name = control(lx, y, r - 98 - lx, ROW_H - 1, () -> openPicker(at), null);
            PageDraw.name(g, effectName(row.effect()), lx + 21, y + 5, r - 98 - (lx + 21), picking == i, INK);
            ring(g, name);
            int cap = model.cap(row.effect());
            int sx = r - 94;
            Control down = control(sx, y + 4, 12, 12, row.level() > 1 ? () -> {
                model.step(at, -1);
                sound();
            } : null, by -> model.step(at, by));
            PageDraw.button(g, Component.literal("-"), sx, y + 4, 12, 12, row.level() > 1, hover(sx, y + 4, 12, 12), null);
            ring(g, down);
            Component lv = roman(row.level());
            PageDraw.text(g, lv, sx + 12 + (22 - PageDraw.width(lv)) / 2, y + 6, INK);
            Control up = control(sx + 34, y + 4, 12, 12, row.level() < cap ? () -> {
                model.step(at, 1);
                sound();
            } : null, by -> model.step(at, by));
            PageDraw.button(g, Component.literal("+"), sx + 34, y + 4, 12, 12, row.level() < cap,
                    hover(sx + 34, y + 4, 12, 12), null);
            if (row.level() >= cap && model.levelHeldBack(row.effect())) {
                heldBack(g, sx + 34, y + 4, 12, 12, "item_aura");
            }
            ring(g, up);
            PageDraw.textRight(g, price(part(model.share(i))), r - 13, y + 5, INK);
            Control cross = control(r - 10, y + 5, 10, 10, () -> {
                model.remove(at);
                sound();
            }, null);
            PageDraw.cross(g, r - 9, y + 6, hover(r - 10, y + 5, 10, 10));
            ring(g, cross);
            y += ROW_H;
        }
        boolean canAdd = model.canAdd();
        if (canAdd || model.effectsHeldBack()) {
            Component add = Component.literal("+ ").append(Component.translatable("gui.rotp_twoh.item_edit.add"));
            int bw = PageDraw.buttonWidth(add, false);
            Control c = control(lx, y + 1, bw, 16, canAdd ? () -> openPicker(model.rows().size()) : null, null);
            PageDraw.button(g, add, lx, y + 1, bw, 16, canAdd, canAdd && hover(lx, y + 1, bw, 16), null);
            if (!canAdd) {
                heldBack(g, lx, y + 1, bw, 16, "item_aura");
            }
            ring(g, c);
            y += 20;
        }
        y += 3;
        PageDraw.text(g, Component.translatable(model.mode() == Mode.HELD ? "gui.rotp_twoh.item_edit.time.held"
                : "gui.rotp_twoh.item_edit.time.eaten"), lx, y, INK_SOFT);
        y += 11;
        if (model.permanent()) {
            PageDraw.button(g, Component.translatable("gui.rotp_twoh.item_edit.permanent"), lx, y, lw, 16, false, false,
                    null);
        }
        else {
            int steps = model.steps().length;
            double frac = steps > 1 ? model.stepIndex() / (double) (steps - 1) : 1;
            Control c = control(lx, y, lw, 16, null, by -> model.setStep(model.stepIndex() + by));
            boolean hot = hover(lx, y, lw, 16) || draggingTime;
            PageDraw.slider(g, lx, y, lw, 16, frac, clock(model.seconds()), hot);
            ring(g, c);
            if (draggingTime) {
                slideTime(mouseX);
            }
        }
        int timeY = y;
        y += 20;
        Control perm = control(lx, y, lw, 12, () -> {
            model.setPermanent(!model.permanent());
            sound();
        }, null);
        PageDraw.tickBox(g, lx, y, model.permanent(), hover(lx, y, lw, 12));
        long surcharge = part(model.permanentSurcharge());
        Component label = !model.rows().isEmpty() && surcharge > 0
                ? Component.translatable("gui.rotp_twoh.item_edit.permanent.surcharge", price(surcharge))
                : Component.translatable("gui.rotp_twoh.item_edit.permanent");
        PageDraw.fitText(g, label, lx + 15, y + 2, lw - 15, INK);
        ring(g, perm);
        sliderTimeY = timeY;
        foot(g, lx, lw);
    }

    /** The left column's foot: why the last press wrote nothing, else why the changes cannot go, else the stack's own grant. */
    private void foot(GuiGraphics g, int x, int w) {
        Component refusal = told != null && told.then().equals(model.request()) ? told.text()
                : changes != null ? changes.refusal() : null;
        Component text = refusal != null ? refusal : model.hasGrant()
                ? Component.translatable("gui.rotp_twoh.item_edit.grant", grantLine()) : null;
        if (text != null) {
            PageDraw.band(g, x, layout.bottom() - PageDraw.bandHeight(text, w), w, text, refusal != null
                    ? PaperKit.Glyph.WARNING : PaperKit.Glyph.CHECK, refusal != null ? ERROR : INK, null);
        }
    }

    private int sliderTimeY;

    private Component grantLine() {
        OwItems.Props p = model.held().props();
        OwItems.Grant grant = model.mode() == Mode.HELD ? p.aura() : p.meal();
        if (grant == null) {
            return Component.empty();
        }
        Component effects = Component.empty();
        for (int i = 0; i < grant.effects().size(); i++) {
            OwItems.Effect e = grant.effects().get(i);
            if (i > 0) {
                effects = effects.copy().append(", ");
            }
            effects = effects.copy().append(effectName(e.effect())).append(" ").append(roman(e.level()));
        }
        Component when = model.mode() == Mode.HELD
                ? grant.permanent() ? Component.translatable("gui.rotp_twoh.item_edit.grant.held_permanent")
                        : Component.translatable("gui.rotp_twoh.item_edit.grant.held", clock(grant.remainingTicks() / 20))
                : grant.permanent() ? Component.translatable("gui.rotp_twoh.item_edit.grant.eaten_permanent")
                        : Component.translatable("gui.rotp_twoh.item_edit.grant.eaten", clock(grant.ticks() / 20));
        return effects.copy().append(" · ").append(when);
    }

    static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    private void slideTime(double mx) {
        int steps = model.steps().length;
        double frac = Mth.clamp((mx - layout.leftX() - 1) / Math.max(1, layout.leftW() - 4), 0, 1);
        model.setStep((int) Math.round(frac * (steps - 1)));
    }

    private void slideExtra(double mx) {
        double frac = Mth.clamp((mx - sliderX - 1) / Math.max(1, sliderW - 4), 0, 1);
        int step = model.extraStep();
        model.setExtra((int) Math.round(frac * model.maxExtra() / step) * step);
    }

    private void openPicker(int row) {
        picking = row;
        pickScroll.home();
        if (pickSearch != null) {
            pickSearch.setValue("");
            setFocused(pickSearch);
            pickSearch.setFocused(true);
        }
        sound();
    }

    // ---------------------------------------------------------------------------------------------- right column
    private void right(GuiGraphics g) {
        int rx = layout.rightX();
        int rw = layout.rightW();
        int y = layout.top() + 1;
        OwItems.Held held = model.held();
        g.pose().pushPose();
        g.pose().translate(rx, y, 0);
        g.pose().scale(2F, 2F, 1F);
        g.renderItem(held.picture(), 0, 0);
        g.pose().popPose();
        OpDef chief = chief(model.request());
        List<Switch> switches = chief == null ? List.of() : realm.switches(chief, -1);
        // with a third line beside the picture the two above it move up
        PageDraw.bold(g, held.name(), rx + 38, y + (switches.isEmpty() ? 6 : 1), rw - 40, INK);
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.form.count").append(" " + held.count()), rx + 38,
                y + (switches.isEmpty() ? 18 : 11), INK_SOFT);
        for (Switch each : switches) {
            int cw = Math.min(rw - 38, PageDraw.chipWidth(each.name(), false));
            Control c = control(rx + 38, y + 21, cw, 14, () -> {
                realm.turn(each.id(), chief, -1);
                told = null;
                sound();
            }, null);
            PageDraw.filter(g, each.name(), rx + 38, y + 21, cw, 14, each.on(), hover(rx + 38, y + 21, cw, 14));
            ring(g, c);
        }
        y += 38;
        OwItems.Props p = held.props();
        if (model.damageable()) {
            PageDraw.fold(g, rx, y, rw, Component.translatable("gui.rotp_twoh.item_edit.durability"), -1, true);
            y += 14;
            int now = held.maxDamage() - held.damage();
            y += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.item_edit.durability.now", OwText.souls(now),
                    OwText.souls(held.maxDamage()), OwText.souls(p.originalMax())), rx, y, rw, INK_SOFT, y + 20) + 1;
            boolean off = model.unbreakable();
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.item_edit.durability.extra"), rx, y, off ? INK_SOFT : INK);
            long dp = part(model.durabilityPrice());
            if (dp != 0) {
                PageDraw.textRight(g, price(dp), rx + rw, y, off ? INK_SOFT : INK);
            }
            y += 11;
            double frac = model.maxExtra() > 0 ? model.extra() / (double) model.maxExtra() : 0;
            if (off) {
                PageDraw.button(g, Component.literal("+" + OwText.souls(model.extra())), rx, y, rw, 16, false, false, null);
            }
            else {
                Control c = control(rx, y, rw, 16, null, by -> model.setExtra(model.extra() + by * model.extraStep()));
                PageDraw.slider(g, rx, y, rw, 16, frac, "+" + OwText.souls(model.extra()),
                        hover(rx, y, rw, 16) || draggingExtra);
                if (model.extra() >= model.maxExtra() && model.extraHeldBack()) {
                    heldBack(g, rx, y, rw, 16, "item_durability");
                }
                ring(g, c);
                sliderX = rx;
                sliderW = rw;
                if (draggingExtra) {
                    slideExtra(mouseX);
                }
            }
            extraY = y;
            y += 20;
            Control unb = control(rx, y, rw, 12, () -> {
                model.setUnbreakable(!model.unbreakable());
                sound();
            }, null);
            PageDraw.tickBox(g, rx, y, model.unbreakable(), hover(rx, y, rw, 12));
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.item_edit.durability.unbreakable"), rx + 15, y + 2,
                    INK);
            PageDraw.textRight(g, price(part(p.unbreakablePrice())), rx + rw, y + 2, model.unbreakable() ? INK : INK_SOFT);
            ring(g, unb);
            y += 18;
        }
        if (model.neverOffered()) {
            Control nev = control(rx, y, rw, 12, () -> {
                model.setNever(!model.never());
                sound();
            }, null);
            PageDraw.tickBox(g, rx, y, model.never(), hover(rx, y, rw, 12));
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.item_edit.never"), rx + 15, y + 2, INK);
            PageDraw.textRight(g, price(part(p.neverConsumedBase())), rx + rw, y + 2, model.never() ? INK : INK_SOFT);
            ring(g, nev);
            y += 15;
            Component uses = Component.empty();
            for (int i = 0; i < p.neverUses().size(); i++) {
                if (i > 0) {
                    uses = uses.copy().append(", ");
                }
                uses = uses.copy().append(Component.translatable("gui.rotp_twoh.item_edit.never.use."
                        + p.neverUses().get(i).toLowerCase(java.util.Locale.ROOT)));
            }
            Component usesLine = Component.translatable("gui.rotp_twoh.item_edit.never.uses", uses);
            if (OptionalText.says(usesLine)) {
                PageDraw.fitText(g, usesLine, rx, y, rw, INK_SOFT);
                y += 10;
            }
        }
        footer(g, rx, rw);
    }

    private int extraY;

    private void footer(GuiGraphics g, int rx, int rw) {
        int fy = layout.bottom() - 18;
        long souls = OwState.page() != null ? OwState.page().souls() : 0;
        long total = changes != null ? changes.total() : 0;
        boolean short_ = total > souls;
        Component line = total == PagePrices.PENDING ? Component.translatable("gui.rotp_twoh.external.pending")
                : short_ ? Component.translatable("gui.rotp_twoh.item_edit.total_short", OwText.souls(total),
                        OwText.souls(total - souls))
                : Component.translatable("gui.rotp_twoh.item_edit.total", price(total), OwText.souls(souls));
        // the total only (P-12): no breakdown of how the price is made, and nothing charges
        PageDraw.fitText(g, line, rx, fy - 13, rw, short_ ? ERROR : INK);
        boolean can = canPress(changes, souls);
        Component confirm = Component.translatable(model.hasGrant() && changes != null
                && !changes.request().effects().isEmpty() ? "gui.rotp_twoh.item_edit.replace"
                        : "gui.rotp_twoh.item_edit.confirm");
        int bx = rx;
        int bw = Math.max(44, PageDraw.buttonWidth(confirm, false));
        Control c = control(bx, fy, bw, 18, can ? () -> send(changes) : null, null);
        PageDraw.button(g, confirm, bx, fy, bw, 18, can, can && hover(bx, fy, bw, 18), null);
        ring(g, c);
        bx += bw + 3;
        if (removal != null) {
            Component remove = removal.total() > 0
                    ? Component.translatable("gui.rotp_twoh.item_edit.remove.price", price(removal.total()))
                    : Component.translatable("gui.rotp_twoh.item_edit.remove");
            boolean canRemove = canPress(removal, souls);
            int rw2 = PageDraw.buttonWidth(remove, false);
            Control rc = control(bx, fy, rw2, 18, canRemove ? () -> send(removal) : null, null);
            PageDraw.button(g, remove, bx, fy, rw2, 18, canRemove, canRemove && hover(bx, fy, rw2, 18), null);
            if (removal.refusal() != null) {
                hover.zone(g, bx, fy, rw2, 18, removal.refusal());
            }
            ring(g, rc);
            bx += rw2 + 3;
        }
        Component back = Component.translatable("gui.rotp_twoh.item_edit.back");
        int kw = Math.max(44, PageDraw.buttonWidth(back, false));
        Control k = control(bx, fy, kw, 18, this::back, null);
        PageDraw.button(g, back, bx, fy, kw, 18, true, hover(bx, fy, kw, 18), null);
        ring(g, k);
    }

    /** A price is known and in his purse, and the last press has its answer: it would only be refused for its total. */
    private boolean canPress(@Nullable Offer offer, long souls) {
        return offer != null && PagePrices.payable(offer.total(), souls)
                && !(waiting && gameTime() - pressedAt < OwRequests.ANSWER_TICKS);
    }

    /** The operation a request chiefly writes; the whole edit goes with it. */
    @Nullable
    private OpDef chief(ItemEditModel.Request r) {
        OwItems.Props p = model.held().props();
        return op(r.removeGrant() || !r.effects().isEmpty() ? r.mode() == Mode.HELD ? "item_aura" : "item_meal"
                : r.unbreakable() != p.unbreakable() ? "item_unbreakable"
                : r.extraDurability() != p.extraDurability() ? "item_durability" : "item_never_consumed");
    }

    private static OwRequests.ItemEdit edit(ItemEditModel.Request r) {
        return new OwRequests.ItemEdit(r.mode().name(), r.effects(), r.ticks(), r.permanent(), r.removeGrant(),
                r.extraDurability(), r.unbreakable(), r.neverConsumed());
    }

    private void send(Offer offer) {
        OpDef op = chief(offer.request());
        if (op == null) {
            return;
        }
        before = OwState.lastReceipt();
        waiting = true;
        pressedOn = target;
        pressedAt = gameTime();
        told = null;
        model.press(offer.request());
        // an estimate of this client is no price the server gave: it writes at its own
        OwRequests.inscribeItemEdit(nonce, target.kind(), target.row(), op.index(), edit(offer.request()), offer.lasts(),
                offer.quoted() ? offer.total() : -1);
        sound();
    }

    // ---------------------------------------------------------------------------------------------- the effect list
    private void picker(GuiGraphics g, float partialTick) {
        int rx = layout.rightX();
        int rw = layout.rightW();
        int y = layout.top() + 1;
        Component back = Component.translatable("gui.rotp_twoh.item_edit.back");
        int bw = PageDraw.buttonWidth(back, false);
        Control c = control(rx + rw - bw, y, bw, 16, () -> picking = -1, null);
        PageDraw.button(g, back, rx + rw - bw, y, bw, 16, true, hover(rx + rw - bw, y, bw, 16), null);
        ring(g, c);
        if (pickSearch != null) {
            pickSearch.place(rx, y + (16 - PaperKit.CONTROL_HEIGHT) / 2, rw - bw - 4, PaperKit.CONTROL_HEIGHT);
            pickSearch.render(g, mouseX, mouseY, partialTick);
        }
        y += 21;
        SearchQuery query = SearchQuery.parse(pickQuery);
        List<OwItems.Rule> shown = new ArrayList<>();
        for (OwItems.Rule rule : model.allowed()) {
            Component name = effectName(rule.effect());
            if (query.isEmpty() || query.matches(name.getString(), rule.effect().toString(),
                    rule.effect().getNamespace())) {
                shown.add(rule);
            }
        }
        int top = y;
        int bottom = layout.bottom();
        int rowW = rw - PaperScroll.BAR_W - 3;
        g.enableScissor(rx - 2, top, rx + rw, bottom);
        pickScroll.drag(mouseY);
        int at = top - pickScroll.offset();
        ResourceLocation current = picking < model.rows().size() ? model.rows().get(picking).effect() : null;
        for (OwItems.Rule rule : shown) {
            if (at + PICK_ROW_H > top && at < bottom) {
                boolean chosen = rule.effect().equals(current);
                boolean taken = model.has(rule.effect()) && !chosen;
                PageDraw.rowBack(g, rx - 2, at, rowW + 2, PICK_ROW_H, chosen, !taken && hover(rx, at, rowW, PICK_ROW_H));
                effectIcon(g, rule.effect(), rx, at + 1, 12);
                PageDraw.name(g, effectName(rule.effect()), rx + 16, at + 3, rowW - 16 - 50, chosen,
                        taken ? INK_FAINT : INK);
                if (taken) {
                    PageDraw.textRight(g, Component.translatable("gui.rotp_twoh.item_edit.picker.taken"), rx + rowW, at + 3,
                            INK_FAINT);
                }
                else if (at >= top && at + PICK_ROW_H <= bottom) {
                    control(rx, at, rowW, PICK_ROW_H, () -> {
                        model.choose(picking, rule.effect());
                        picking = -1;
                        sound();
                    }, null);
                }
            }
            at += PICK_ROW_H;
        }
        g.disableScissor();
        pickScroll.layout(top, bottom - top, Math.max(1, shown.size()) * PICK_ROW_H);
        PageDraw.shadows(g, pickScroll, rx - 2, rowW + 2, top, bottom);
        PageDraw.scrollbar(g, pickScroll, rx + rw - PaperScroll.BAR_W, top, bottom, false);
    }

    // ---------------------------------------------------------------------------------------------- input
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        hover.cancel();
        if (button == 0) {
            if (picking >= 0 && pickSearch != null && pickSearch.isMouseOver(mx, my)) {
                return super.mouseClicked(mx, my, button);
            }
            if (picking >= 0 && pickScroll.pressBar(mx, my, layout.rightX() + layout.rightW() - PaperScroll.BAR_W, PICK_ROW_H)) {
                return true;
            }
            if (!model.permanent() && mx >= layout.leftX() && mx < layout.leftX() + layout.leftW()
                    && my >= sliderTimeY && my < sliderTimeY + 16) {
                draggingTime = true;
                slideTime(mx);
                return true;
            }
            if (picking < 0 && model.damageable() && !model.unbreakable() && mx >= sliderX && mx < sliderX + sliderW
                    && my >= extraY && my < extraY + 16) {
                draggingExtra = true;
                slideExtra(mx);
                return true;
            }
            for (int i = controls.size() - 1; i >= 0; i--) {
                Control c = controls.get(i);
                if (c.contains(mx, my) && c.press() != null) {
                    focus = -1;
                    c.press().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (pickScroll.dragging()) {
            pickScroll.release();
            return true;
        }
        if (draggingTime || draggingExtra) {
            draggingTime = false;
            draggingExtra = false;
            sound();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        hover.cancel();
        if (picking >= 0 && sy != 0) {
            pickScroll.wheel(sy, PICK_ROW_H);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    private static boolean presses(int key) {
        return OnePress.enter(key) || key == GLFW.GLFW_KEY_SPACE;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (presses(key)) {
            enter.released();
        }
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (presses(key) && !enter.begins()) {
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (pickSearch != null && pickSearch.isFocused() && key != GLFW.GLFW_KEY_TAB) {
            if (OnePress.enter(key)) {
                pickSearch.setFocused(false);
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (key == GLFW.GLFW_KEY_TAB && !controls.isEmpty()) {
            if (pickSearch != null) {
                pickSearch.setFocused(false);
                setFocused(null);
            }
            focus = (focus + 1) % controls.size();
            return true;
        }
        Control c = focus >= 0 && focus < controls.size() ? controls.get(focus) : null;
        if (c != null) {
            if (presses(key) && c.press() != null) {
                c.press().run();
                return true;
            }
            if ((key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) && c.adjust() != null) {
                c.adjust().accept(key == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
                return true;
            }
        }
        if (picking >= 0) {
            switch (key) {
                case GLFW.GLFW_KEY_PAGE_UP -> pickScroll.page(-1, PICK_ROW_H);
                case GLFW.GLFW_KEY_PAGE_DOWN -> pickScroll.page(1, PICK_ROW_H);
                case GLFW.GLFW_KEY_HOME -> pickScroll.home();
                case GLFW.GLFW_KEY_END -> pickScroll.end();
                default -> {
                    return super.keyPressed(key, scan, modifiers);
                }
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
