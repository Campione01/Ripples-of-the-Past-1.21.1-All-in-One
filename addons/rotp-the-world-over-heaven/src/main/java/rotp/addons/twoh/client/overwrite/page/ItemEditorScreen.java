package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.PENDING;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.ItemPricing;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.edit.ItemEditModel;
import rotp.addons.twoh.client.overwrite.edit.ItemEditModel.Mode;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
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
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;

/**
 * The effect editor (canon brief 9): opened from the Truth Page on a held stack, in the core's paper style. Left: the
 * mode (while held, when eaten), up to the server's cap of effects with a level stepper and each one's share, one time
 * for all of them or permanent. Right: the stack, its durability (extra durability, unbreakable), never consumed, the
 * total with its breakdown on hover, and the buttons. Every control is reached with Tab and worked with Enter, Space and
 * the arrow keys. Confirm arms the entry and goes back to the page; nothing is priced here but by the shared code.
 */
public final class ItemEditorScreen extends Screen {
    private static final int ROW_H = 21;
    static final int TIP_WIDTH = 270;
    private static final ResourceLocation ADD = PageDraw.sprite("overwrite/action/inscribe");

    /** A control: where it is, what Enter does, what the arrow keys do. */
    private record Control(int x, int y, int w, int h, @Nullable Runnable press, @Nullable IntConsumer adjust) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    private final Screen parent;
    private SessionNonce nonce;
    private final boolean offHand;
    private final ItemEditModel model;
    private final long openedAt;
    private long confirmedAt = Long.MIN_VALUE;
    @Nullable
    private Component refusal;
    /** The row the effect list is choosing for (rows().size() to add one), or -1 while it is shut. */
    private int picking = -1;
    private final PaperScroll pickScroll = new PaperScroll();
    @Nullable
    private PaperKit.Field pickSearch;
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
    @Nullable
    private List<FormattedCharSequence> tooltip;
    private final PageHover hover = new PageHover();

    public ItemEditorScreen(Screen parent, SessionNonce nonce, boolean offHand, OwItems.Held held) {
        super(Component.translatable("gui.rotp_twoh.item_edit.title"));
        this.parent = parent;
        this.nonce = nonce;
        this.offHand = offHand;
        this.model = new ItemEditModel(held, OwItems.rules(), ItemPricing.get());
        this.openedAt = gameTime();
    }

    private long gameTime() {
        return minecraft != null && minecraft.level != null ? minecraft.level.getGameTime()
                : net.minecraft.client.Minecraft.getInstance().level != null
                        ? net.minecraft.client.Minecraft.getInstance().level.getGameTime() : 0;
    }

    @Override
    protected void init() {
        hover.reset();
        layout = PageLayout.of(width, height);
        pickSearch = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.item_edit.picker.search"));
        pickSearch.setMaxLength(60);
        pickSearch.setHint(Component.translatable("gui.rotp_twoh.item_edit.picker.search").withColor(INK_FAINT & 0xFFFFFF));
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
        long since = Math.max(openedAt, confirmedAt);
        OwItems.Refusal armed = OwItems.refusal(TargetKind.HELD, offHand ? 1 : 0, since);
        if (armed != null) {
            refusal = armed.reason();
        }
        for (OwState.ResultFlash flash : OwState.results()) {
            if (flash.at() > since && isItemOp(flash.result().opIndex()) && !flash.result().succeeded()) {
                refusal = flash.result().reason() != null || flash.result().need() != null
                        ? CorpseCaps.reason(flash.result().reason(), flash.result().need())
                        : Component.translatable(flash.result().code().key(), "", "", "");
            }
        }
    }

    private static boolean isItemOp(int opIndex) {
        return OwState.defs().op(opIndex).map(op -> op.id().getPath().startsWith("item_")).orElse(false);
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

    /** A paper tooltip 270 wide, so each line of the price's breakdown stays one line in all three languages. */
    private void tip(List<Component> lines) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            out.addAll(font.split(lines.get(i).copy().withStyle(i == 0 ? ChatFormatting.BLACK : ChatFormatting.DARK_GRAY),
                    TIP_WIDTH));
        }
        tooltip = out;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        layout = PageLayout.of(width, height);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        int keep = focus;
        controls.clear();
        tooltip = null;
        hover.begin(mouseX, mouseY);
        PageDraw.window(g, layout);
        OwItems.Held held = model.held();
        PageDraw.header(g, layout, title);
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
        focus = keep < controls.size() ? keep : -1;
        if (tooltip != null) {
            // the core's paper tooltip, fully opaque: the price's breakdown is dense, nothing may show through it
            TooltipParams.set(TooltipParams.paperStyle(1F));
            g.renderTooltip(font, tooltip, mouseX, mouseY);
        }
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
        return h != null ? h.value().getDisplayName() : Component.literal(id.toString());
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
            }
            ring(g, c);
            x += bw + 2;
        }
        y += 19;
        if (!model.heldAllowed()) {
            y += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.item_edit.mode.held.single",
                    model.held().count()), lx, y, lw, ERROR, y + 20);
        }
        y += 4;
        Component header = Component.translatable("gui.rotp_twoh.item_edit.effects").append(Component.literal(
                " " + model.rows().size() + " / " + OwItems.rules().maxPerItem()).withColor(INK_SOFT & 0xFFFFFF));
        PageDraw.fold(g, lx, y, lw, header, -1, true);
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
            ring(g, up);
            PageDraw.textRight(g, price(model.share(i)), r - 13, y + 5, INK);
            Control cross = control(r - 10, y + 5, 10, 10, () -> {
                model.remove(at);
                sound();
            }, null);
            PageDraw.cross(g, r - 9, y + 6, hover(r - 10, y + 5, 10, 10));
            ring(g, cross);
            y += ROW_H;
        }
        if (model.canAdd()) {
            Component add = Component.literal("+ ").append(Component.translatable("gui.rotp_twoh.item_edit.add"));
            int bw = PageDraw.buttonWidth(add, false);
            Control c = control(lx, y + 1, bw, 16, () -> openPicker(model.rows().size()), null);
            PageDraw.button(g, add, lx, y + 1, bw, 16, true, hover(lx, y + 1, bw, 16), null);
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
        long surcharge = model.permanentSurcharge();
        Component label = !model.rows().isEmpty() && surcharge > 0
                ? Component.translatable("gui.rotp_twoh.item_edit.permanent.surcharge", price(surcharge))
                : Component.translatable("gui.rotp_twoh.item_edit.permanent");
        PageDraw.fitText(g, label, lx + 15, y + 2, lw - 15, INK);
        ring(g, perm);
        sliderTimeY = timeY;
        // the left column's foot: the server's refusal, else the stack's own grant
        if (refusal != null) {
            Component text = Component.translatable("gui.rotp_twoh.item_edit.refused", refusal);
            int h = PageDraw.bandHeight(text, lw);
            PageDraw.band(g, lx, layout.bottom() - h, lw, text, PaperKit.Glyph.WARNING, ERROR, null);
        }
        else if (model.hasGrant()) {
            Component text = Component.translatable("gui.rotp_twoh.item_edit.grant", grantLine());
            int h = PageDraw.bandHeight(text, lw);
            PageDraw.band(g, lx, layout.bottom() - h, lw, text, PaperKit.Glyph.CHECK, INK, null);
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
        ItemStack stack = BuiltInRegistries.ITEM.getOptional(held.item()).map(ItemStack::new).orElse(ItemStack.EMPTY);
        g.pose().pushPose();
        g.pose().translate(rx, y, 0);
        g.pose().scale(2F, 2F, 1F);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
        PageDraw.bold(g, held.name(), rx + 38, y + 6, rw - 40, INK);
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.form.count").append(" " + held.count()), rx + 38, y + 18,
                INK_SOFT);
        OwItems.Held live = OwItems.held(offHand);
        OwModel.Pending waiting = live != null ? live.pending() : null;
        if (waiting != null) {
            int wy = y + 28;
            OwState.defs().op(waiting.opIndex()).ifPresent(op -> PageDraw.fitText(g, Component.translatable(
                    "gui.rotp_twoh.page.pending", op.name(), OwText.price(waiting.cost())), rx + 38, wy, rw - 40,
                    PENDING));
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
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.item_edit.durability.extra",
                    OwText.souls(model.extra())), rx, y, off ? INK_SOFT : INK);
            long dp = model.durabilityPrice();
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
            PageDraw.textRight(g, price(p.unbreakablePrice()), rx + rw, y + 2, model.unbreakable() ? INK : INK_SOFT);
            ring(g, unb);
            y += 18;
        }
        if (model.neverOffered()) {
            PageDraw.fold(g, rx, y, rw, Component.translatable("gui.rotp_twoh.item_edit.never"), -1, true);
            y += 14;
            Control nev = control(rx, y, rw, 12, () -> {
                model.setNever(!model.never());
                sound();
            }, null);
            PageDraw.tickBox(g, rx, y, model.never(), hover(rx, y, rw, 12));
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.item_edit.never"), rx + 15, y + 2, INK);
            PageDraw.textRight(g, price(p.neverConsumedBase()), rx + rw, y + 2, model.never() ? INK : INK_SOFT);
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
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.item_edit.never.uses", uses), rx, y, rw, INK_SOFT);
            hover.zone(g, rx, y - 15, rw, 25, Component.translatable("gui.rotp_twoh.item_edit.never.cooldown",
                    p.neverCooldownSeconds()));
            y += 10;
            if (model.mode() == Mode.EATEN && (p.meal() != null || !model.rows().isEmpty()) && model.never()) {
                PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.item_edit.never.meal_permanent"), rx, y, rw,
                        PENDING, y + 20);
            }
        }
        if (!model.damageable() && !model.neverOffered() && model.allowed().isEmpty()) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.item_edit.none"), rx, y, rw, INK_SOFT,
                    layout.bottom() - 44);
        }
        footer(g, rx, rw);
    }

    private int extraY;

    private void footer(GuiGraphics g, int rx, int rw) {
        int fy = layout.bottom() - 18;
        long souls = OwState.page() != null ? OwState.page().souls() : 0;
        boolean known = ItemPricing.known();
        long total = model.total();
        boolean short_ = known && total > souls;
        Component line = !known ? Component.translatable("gui.rotp_twoh.item_edit.total", "—", OwText.souls(souls))
                : short_ ? Component.translatable("gui.rotp_twoh.item_edit.total_short", OwText.souls(total),
                        OwText.souls(total - souls))
                : Component.translatable("gui.rotp_twoh.item_edit.total", OwText.souls(total), OwText.souls(souls));
        PageDraw.fitText(g, line, rx, fy - 24, rw, short_ ? ERROR : INK);
        if (hover(rx, fy - 25, rw, 11)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.rotp_twoh.item_edit.breakdown"));
            for (ItemEditModel.Line l : model.breakdown()) {
                Object[] args = l.args().clone();
                if (args.length > 1 && args[0] instanceof ResourceLocation id) {
                    args[0] = effectName(id);
                    args[1] = roman((Integer) args[1]);
                }
                lines.add(Component.translatable(l.key(), args));
            }
            tip(lines);
        }
        int ticks = known ? rotp.addons.twoh.client.overwrite.OwPricing.chargeTicks(total) : 0;
        if (ticks > 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.charge", OwText.oneDecimal(ticks / 20.0)), rx,
                    fy - 13, INK_SOFT);
        }
        boolean can = model.changed() && (!known || total <= souls);
        Component confirm = Component.translatable(model.hasGrant() ? "gui.rotp_twoh.item_edit.replace"
                : "gui.rotp_twoh.item_edit.confirm");
        int bx = rx;
        int bw = Math.max(44, PageDraw.buttonWidth(confirm, false));
        Control c = control(bx, fy, bw, 18, can ? this::confirm : null, null);
        PageDraw.button(g, confirm, bx, fy, bw, 18, can, can && hover(bx, fy, bw, 18), null);
        ring(g, c);
        bx += bw + 3;
        if (model.hasGrant()) {
            Component remove = Component.translatable("gui.rotp_twoh.item_edit.remove");
            int rw2 = PageDraw.buttonWidth(remove, false);
            Control rc = control(bx, fy, rw2, 18, () -> send(model.removal()), null);
            PageDraw.button(g, remove, bx, fy, rw2, 18, true, hover(bx, fy, rw2, 18), null);
            ring(g, rc);
            bx += rw2 + 3;
        }
        Component back = Component.translatable("gui.rotp_twoh.item_edit.back");
        int kw = Math.max(44, PageDraw.buttonWidth(back, false));
        Control k = control(bx, fy, kw, 18, this::back, null);
        PageDraw.button(g, back, bx, fy, kw, 18, true, hover(bx, fy, kw, 18), null);
        ring(g, k);
    }

    private void confirm() {
        send(model.request());
    }

    /** The entry goes like every other: the operation it chiefly writes, and the whole edit with it. */
    private void send(ItemEditModel.Request r) {
        OwItems.Props p = model.held().props();
        String path = r.removeGrant() || !r.effects().isEmpty() ? r.mode() == Mode.HELD ? "item_aura" : "item_meal"
                : r.unbreakable() != p.unbreakable() ? "item_unbreakable"
                : r.extraDurability() != p.extraDurability() ? "item_durability" : "item_never_consumed";
        OpDef op = op(path);
        OwRequests.inscribeItemEdit(nonce, TargetKind.HELD, offHand ? 1 : 0, op != null ? op.index() : -1,
                new OwRequests.ItemEdit(r.mode().name(), r.effects(), r.ticks(), r.permanent(), r.removeGrant(),
                        r.extraDurability(), r.unbreakable(), r.neverConsumed()));
        confirmedAt = gameTime();
        refusal = null;
        sound();
    }

    // ---------------------------------------------------------------------------------------------- the effect list
    private void picker(GuiGraphics g, float partialTick) {
        int rx = layout.rightX();
        int rw = layout.rightW();
        int y = layout.top() + 1;
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.item_edit.picker"), rx, y + 4, rw - 50, INK);
        Component back = Component.translatable("gui.rotp_twoh.item_edit.back");
        int bw = PageDraw.buttonWidth(back, false);
        Control c = control(rx + rw - bw, y, bw, 16, () -> picking = -1, null);
        PageDraw.button(g, back, rx + rw - bw, y, bw, 16, true, hover(rx + rw - bw, y, bw, 16), null);
        ring(g, c);
        y += 20;
        if (pickSearch != null) {
            pickSearch.place(rx, y, rw, PaperKit.CONTROL_HEIGHT);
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
        int at = top - pickScroll.offset();
        if (shown.isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.search.no_match"), rx, at + 2, INK_SOFT);
        }
        ResourceLocation current = picking < model.rows().size() ? model.rows().get(picking).effect() : null;
        for (OwItems.Rule rule : shown) {
            if (at + 14 > top && at < bottom) {
                boolean chosen = rule.effect().equals(current);
                boolean taken = model.has(rule.effect()) && !chosen;
                PageDraw.rowBack(g, rx - 2, at, rowW + 2, 14, chosen, !taken && hover(rx, at, rowW, 14));
                effectIcon(g, rule.effect(), rx, at + 1, 12);
                PageDraw.name(g, effectName(rule.effect()), rx + 16, at + 3, rowW - 16 - 50, chosen,
                        taken ? INK_FAINT : INK);
                Component right = taken ? Component.translatable("gui.rotp_twoh.item_edit.picker.taken")
                        : Component.translatable("gui.rotp_twoh.item_edit.picker.max", roman(Math.max(1, rule.maxLevel())));
                PageDraw.textRight(g, right, rx + rowW, at + 3, taken ? INK_FAINT : INK_SOFT);
                if (!taken && at >= top && at + 14 <= bottom) {
                    control(rx, at, rowW, 14, () -> {
                        model.choose(picking, rule.effect());
                        picking = -1;
                        sound();
                    }, null);
                }
            }
            at += 14;
        }
        g.disableScissor();
        pickScroll.layout(top, bottom - top, Math.max(1, shown.size()) * 14);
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
            pickScroll.wheel(sy, 14);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (pickSearch != null && pickSearch.isFocused() && key != GLFW.GLFW_KEY_TAB) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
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
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE)
                    && c.press() != null) {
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
                case GLFW.GLFW_KEY_PAGE_UP -> pickScroll.page(-1, 14);
                case GLFW.GLFW_KEY_PAGE_DOWN -> pickScroll.page(1, 14);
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
