package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.fx.preview.PreviewChoice;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.page.ExternalPageRules.Notice;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.area.AreaOverwrites;
import rotp.addons.twoh.overwrite.past.RelationProvider;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * The detail of an operation another mod provides (the R775 overwrite host): its mode, its amount and its fields as the
 * provider declares them, the server's quote for this exact selection (the price, how long, how many, what else it
 * takes, the provider's own words) or its refusal in words, and the Saint's Corpse's limit. Inscribe sends only the
 * selection the server quoted. One detail serves the operation column and the World tab.
 */
final class ExternalDetail {
    /** What the page gives the detail. */
    interface Host {
        SessionNonce nonce();

        long souls();

        List<Preset> presets();

        List<MarkRow> marks();

        @Nullable
        CrosshairRow crosshair();

        @Nullable
        Component targetName(TargetKind kind, int row);

        /** The server's answer to the last write of this operation on this target, while it is fresh. */
        @Nullable
        WriteReceipts.Line receipt(OpDef op, TargetKind kind, int row);

        /** Why a write on this target has to wait now; null when it need not. */
        @Nullable
        Component busy(TargetKind kind, int row);

        SlotPicker slots();

        /** Opens the list of the noted places in the place of the detail. */
        void openPlaces(List<AttributePicker.Place> places);

        /** Draws the list that is open in the place of the detail; false while there is none. */
        boolean list(GuiGraphics g);

        void closeLists();

        void sound();
    }

    private static final int TITLE_H = 13;
    private static final int ROW_H = 20;
    private static final int SLIDER_H = 22;
    private static final int CHIP_H = 16;
    private static final int LINE_H = 11;
    private static final int PRICE_H = 12;
    private static final int FACTS_H = 20;
    private static final int BAND_H = 26;
    private static final int BUTTON_H = 18;
    private static final ResourceLocation STAMINA = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_stamina");

    /** One entry of a field's cycler: what it is called on the page, and what it sends. */
    private record Pick(String key, Component label, WriteRequest.Input input) {}

    private final PageHover hover;
    private final Host host;
    private final WrittenChoice wrote = new WrittenChoice(OwState::receiptsAfter);
    /** The operation and target the choices below belong to; another one starts them again. */
    private String identity = "";
    private String option = "";
    private double magnitude;
    private boolean domain;
    private RealmAnswer realm = new RealmAnswer();
    private boolean pinning;
    private final Map<String, WriteRequest.Input> inputs = new LinkedHashMap<>();
    private final Map<String, String> picked = new HashMap<>();
    /** The server's choices per field for this operation, target and mode, kept while a new selection is quoted. */
    private final Map<String, List<OverwriteProvider.Choice>> served = new HashMap<>();
    /** For this operation, target and mode, as {@link #served}. */
    private KindLine kindLine = new KindLine();
    @Nullable
    private PageField textField;
    @Nullable
    private PageField numberField;
    private String textFor = "";
    private String numberFor = "";
    /** What the number box's field takes; null for any number. */
    @Nullable
    private OperationSchema.Magnitude numberRange;

    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    @Nullable
    private int[] slider;
    @Nullable
    private OwModel.Magnitude sliderRange;
    private boolean sliderDrag;
    private boolean drawn;
    private int mouseX;
    private int mouseY;

    ExternalDetail(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- the page's calls
    void initFields(Font font, Consumer<PageField> add) {
        textField = PageField.value(font, Component.translatable("gui.rotp_twoh.external.field"));
        textField.setMaxLength(64);
        textField.setResponder(this::typedText);
        textField.visible = false;
        numberField = PageField.value(font, Component.translatable("gui.rotp_twoh.external.field"));
        numberField.setMaxLength(16);
        numberField.setFilter(s -> s.matches("[-+]?[0-9]*(\\.[0-9]*)?|#[0-9a-fA-F]{0,6}"));
        numberField.setResponder(this::typedNumber);
        numberField.visible = false;
        textFor = "";
        numberFor = "";
        add.accept(textField);
        add.accept(numberField);
    }

    void beginFrame() {
        drawn = false;
        boxes.clear();
        clicks.clear();
        slider = null;
        for (PageField f : fields()) {
            f.visible = false;
        }
    }

    void endFrame() {
        for (PageField f : fields()) {
            if (!f.visible) {
                f.setFocused(false);
            }
        }
        if (!drawn) {
            sliderDrag = false;
        }
    }

    boolean typing() {
        return fields().stream().anyMatch(f -> f.visible && f.isFocused());
    }

    void stopTyping() {
        fields().forEach(f -> f.setFocused(false));
        settleNumber();
    }

    /** Once he has left the number box it holds the nearest number that its field takes. */
    private void settleNumber() {
        if (numberRange == null || numberField == null || numberField.isFocused()
                || !(inputs.get(numberFor) instanceof WriteRequest.Amount typed) || numberRange.accepts(typed.value())) {
            return;
        }
        double taken = SliderRange.nearest(numberRange, typed.value());
        numberField.setValue(amount(new OwModel.Magnitude(numberRange.min(), numberRange.max(), numberRange.step(),
                numberRange.min(), ""), taken));
        inputs.put(numberFor, new WriteRequest.Amount(taken));
    }

    private List<PageField> fields() {
        List<PageField> out = new ArrayList<>(2);
        if (textField != null) {
            out.add(textField);
        }
        if (numberField != null) {
            out.add(numberField);
        }
        return out;
    }

    /** A new choice of operation or target starts from the operation's first mode on it. */
    void select(OpDef op, TargetKind kind, int row) {
        select(op, kind, row, null);
    }

    /** As above, from the mode its row in the list shows. */
    void select(OpDef op, TargetKind kind, int row, @Nullable OwPricing.Query shown) {
        identity = "";
        sync(op, kind, row);
        String mode = shown == null || shown.option() < 0 ? "" : op.source().options().get(shown.option());
        if (shown != null && !mode.equals(option)) {
            setOption(op, mode);
        }
    }

    // ---------------------------------------------------------------------------------------------- the schema
    /** The modes usable on this subject, the operation's own default first. */
    static List<String> modes(OpDef op, @Nullable SubjectRef.Kind subject) {
        List<String> out = new ArrayList<>();
        if (subject == null || op.schema() == null || op.source() == null) {
            return out;
        }
        List<String> all = new ArrayList<>();
        all.add(op.source().defaultOption());
        all.addAll(op.source().options());
        if (op.source().options().isEmpty()) {
            all.add("");
        }
        for (String o : all) {
            OperationSchema.Mode mode = op.mode(o);
            if (mode != null && !out.contains(o) && mode.targets().contains(subject)) {
                out.add(o);
            }
        }
        return out;
    }

    /** The mode's amount, held to the catalogue's bounds and the Saint's Corpse's; null when the mode takes none. */
    @Nullable
    static OwModel.Magnitude range(OpDef op, @Nullable OperationSchema.Mode mode) {
        if (mode == null || mode.magnitude().isEmpty()) {
            return null;
        }
        OperationSchema.Magnitude m = mode.magnitude().get();
        double lo = m.min();
        double hi = m.max();
        if (op.magnitude() != null) {
            lo = Math.max(lo, op.magnitude().min());
            hi = Math.min(hi, op.magnitude().max());
        }
        double initial = op.magnitude() != null ? op.magnitude().initial() : m.accepts(0) ? 0 : m.min();
        OwModel.Magnitude own = new OwModel.Magnitude(lo, Math.max(lo, hi), m.step(), initial, shortUnit(m.unit()));
        return SliderRange.narrow(own, CorpseLimitText.values(op.id()), Double.NaN);
    }

    /** Each mode usable on the target, at its first amount; null for one with a required field, which is not filled in yet. */
    static List<OwPricing.Query> previews(OpDef op, TargetKind kind, int row) {
        List<OwPricing.Query> out = new ArrayList<>();
        for (String option : modes(op, OwRows.subject(kind, row))) {
            out.add(preview(op, kind, row, option));
        }
        return out;
    }

    @Nullable
    private static OwPricing.Query preview(OpDef op, TargetKind kind, int row, String option) {
        OperationSchema.Mode mode = op.mode(option);
        if (mode.inputs().values().stream().anyMatch(OperationSchema.Field::required)) {
            return null;
        }
        OwModel.Magnitude range = range(op, mode);
        var parameters = new WriteRequest.Parameters(range != null ? range.initial() : 0, option, "", false, Map.of());
        if (!mode.accepts(parameters)) {
            return null;
        }
        try {
            return OwPricing.Query.external(op, kind, row, parameters, false);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String shortUnit(String unit) {
        return unit.contains(".") ? "" : unit;
    }

    static Component unitLabel(String unit) {
        return unit.contains(".") ? Component.translatable(unit)
                : Component.translatableWithFallback("overwrite.rotp_twoh.unit." + unit, unit);
    }

    /** An amount as the slider and the ally's prompt show it: ticks in seconds, a fine step with its decimals. */
    static String amount(OwModel.Magnitude range, double v) {
        if ("ticks".equals(range.unit()) || range.step() >= 1 || range.step() <= 0) {
            return MagnitudeText.slider(range, v);
        }
        // every value is the low end plus whole steps: a 0.25 step needs two places, as does a 0.05 start
        int decimals = Mth.clamp(Math.max(places(range.step()), places(range.min())), 1, 6);
        String text = String.format(Locale.ROOT, "%." + decimals + "f", v);
        return text.contains(".") ? text.replaceAll("0+$", "").replaceAll("\\.$", "") : text;
    }

    private static int places(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().scale();
    }

    static Component modeName(OpDef op, String option) {
        if (option.isEmpty()) {
            return op.name();
        }
        for (OwModel.Option o : op.options()) {
            if (o.id().equals(option)) {
                return o.name();
            }
        }
        return Component.translatableWithFallback(op.key() + ".option." + option, option);
    }

    static Component inputLabel(OpDef op, String field) {
        return Component.translatableWithFallback(op.key() + ".input." + field,
                Component.translatableWithFallback("gui.rotp_twoh.external.input." + field, field).getString());
    }

    static Component choiceLabel(OpDef op, String field, String choice) {
        return Component.translatableWithFallback(op.key() + "." + field + "." + choice,
                Component.translatableWithFallback("gui.rotp_twoh.external.choice." + choice, choice).getString());
    }

    // ---------------------------------------------------------------------------------------------- the selection
    private void sync(OpDef op, TargetKind kind, int row) {
        String now = op.index() + "@" + kind + ":" + row;
        if (now.equals(identity)) {
            return;
        }
        identity = now;
        // another operation or target starts empty: an input of the same name may mean something else there
        inputs.clear();
        picked.clear();
        List<String> modes = modes(op, OwRows.subject(kind, row));
        domain = false;
        realm = new RealmAnswer();
        pinning = false;
        setOption(op, modes.isEmpty() ? "" : modes.get(0));
        host.closeLists();
    }

    private void setOption(OpDef op, String next) {
        option = next;
        OperationSchema.Mode mode = op.mode(next);
        inputs.keySet().removeIf(name -> mode == null || !mode.inputs().containsKey(name));
        picked.keySet().removeIf(name -> !inputs.containsKey(name));
        served.clear();
        kindLine = new KindLine();
        OwModel.Magnitude range = range(op, mode);
        magnitude = range != null ? range.initial() : 0;
        textFor = "";
        numberFor = "";
        pinning = false;
    }

    private WriteRequest.Parameters parameters(OpDef op) {
        OperationSchema.Mode mode = op.mode(option);
        Map<String, WriteRequest.Input> sent = new HashMap<>();
        inputs.forEach((name, input) -> {
            if (mode != null && mode.inputs().containsKey(name)) {
                sent.put(name, input);
            }
        });
        return new WriteRequest.Parameters(magnitude, option, "", realm.lasts(op, place(op)), sent);
    }

    /** The chosen mode's place in the operation's list; -1 for the only one. */
    private int place(OpDef op) {
        return op.source() == null ? -1 : op.source().options().indexOf(option);
    }

    @Nullable
    private OwPricing.Query query(OpDef op, TargetKind kind, int row) {
        try {
            return OwPricing.Query.external(op, kind, row, parameters(op), domain && kind == TargetKind.MARK);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The first required field with nothing in it, or a choice the server no longer offers; null when complete. */
    @Nullable
    private String missing(OperationSchema.Mode mode) {
        for (var e : mode.inputs().entrySet()) {
            WriteRequest.Input input = inputs.get(e.getKey());
            List<OverwriteProvider.Choice> offered = served.get(e.getKey());
            if (input == null) {
                if (e.getValue().required()) {
                    return e.getKey();
                }
                continue;
            }
            if (!e.getValue().accepts(input)) {
                return e.getKey();
            }
            String key = input instanceof WriteRequest.Selection s ? s.key()
                    : input instanceof WriteRequest.RegistryId id ? id.id().toString() : null;
            if (key != null && offered != null && offered.stream().noneMatch(c -> c.key().equals(key))) {
                return e.getKey();
            }
        }
        return null;
    }

    /** Fields in the order the page shows them: the required ones first, then by name. */
    private static List<String> fieldNames(@Nullable OperationSchema.Mode mode) {
        if (mode == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>(mode.inputs().keySet());
        out.sort((a, b) -> {
            boolean ra = mode.inputs().get(a).required();
            boolean rb = mode.inputs().get(b).required();
            return ra != rb ? (ra ? -1 : 1) : a.compareTo(b);
        });
        return out;
    }

    /** The marked creature's body is around it as well, when the Saint's Corpse reaches that far. */
    private static boolean domainOffered(OpDef op, TargetKind kind, @Nullable SubjectRef.Kind subject) {
        if (kind != TargetKind.MARK || subject != SubjectRef.Kind.MOB) {
            return false;
        }
        Map<String, Double> values = CorpseLimitText.values(op.id());
        return values.getOrDefault("radius", 0.0) > 0 && values.getOrDefault("max_targets", 1.0) > 1;
    }

    // ---------------------------------------------------------------------------------------------- frame
    int height(OpDef op, TargetKind kind, int row, int w) {
        sync(op, kind, row);
        SubjectRef.Kind subject = OwRows.subject(kind, row);
        OperationSchema.Mode mode = op.mode(option);
        int h = TITLE_H;
        if (modes(op, subject).size() > 1) {
            h += ROW_H;
        }
        if (range(op, mode) != null) {
            h += SLIDER_H;
        }
        h += fieldNames(mode).size() * ROW_H;
        if (domainOffered(op, kind, subject)) {
            h += CHIP_H + 2;
        }
        if (!realm.switches(op, place(op)).isEmpty()) {
            h += CHIP_H + 2;
        }
        if (PageOps.namesTarget(kind)) {
            h += LINE_H;
        }
        h += PRICE_H + FACTS_H + BAND_H + 4 + BUTTON_H;
        if (pinning) {
            h += SlotPicker.HEIGHT;
        }
        return h;
    }

    private boolean over(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        boxes.add(new int[] {x, y, w, h});
        clicks.add(action);
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0;
    }

    boolean showsKind(OpDef op) {
        return kindLine.shown(op.kind());
    }

    /** The operation's name in its room, and the kind line right behind it. */
    private static void head(GuiGraphics g, OpDef op, int x, int y, int room, boolean withKind) {
        FormattedCharSequence title = PageDraw.fit(op.name().copy().withStyle(ChatFormatting.BOLD), room);
        PageDraw.text(g, title, x, y, INK);
        if (withKind) {
            var heading = PageLayout.detailTitle(PageDraw.font().width(title));
            PageDraw.kind(g, op.kind(), x + heading.iconOffset(), y, null, heading.labelGap());
        }
    }

    /** Draws the detail from {@code top}, its buttons on {@code bottom}; its notes go to the page's hover window. */
    void render(GuiGraphics g, OpDef op, TargetKind kind, int row, int x, int top, int w,
            int bottom, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        drawn = true;
        sync(op, kind, row);
        if (host.list(g)) {
            // what is chosen stays chosen, and its preview in the world with it
            PreviewChoice.chosen(op.id(), inputs);
            return;
        }
        SubjectRef.Kind subject = OwRows.subject(kind, row);
        int y = top + TITLE_H;
        List<String> modes = modes(op, subject);
        WriteReceipts.Line told = host.receipt(op, kind, row);
        if (modes.isEmpty()) {
            head(g, op, x, top, KindLine.nameRoom(op.kind(), false, w), KindLine.shown(op.kind(), false));
            if ((told == null || PageDraw.receipt(g, told.result(), x, y, w) == 0) && !stands(query(op, kind, row))) {
                PageDraw.band(g, x, y, w, PageOps.gone(kind), PaperKit.Glyph.LOCK, INK_SOFT, null);
            }
            return;
        }
        if (!modes.contains(option)) {
            setOption(op, modes.get(0));
        }
        PreviewChoice.chosen(op.id(), inputs);
        CorpseCaps.Entry corpse = CorpseCaps.of(op.id());
        if (modes.size() > 1) {
            modeCycler(g, op, modes, corpse, x, y, w);
            y += ROW_H;
        }
        OperationSchema.Mode mode = op.mode(option);
        OwModel.Magnitude range = range(op, mode);
        if (range != null) {
            magnitude = range.clamp(magnitude);
            Component unit = unitLabel(mode.magnitude().get().unit());
            PageDraw.text(g, unit, x, y + 5, INK_SOFT);
            int sx = x + Math.max(28, Math.min(w / 3, PageDraw.width(unit) + 6));
            slider(g, range, sx, y, x + w - sx);
            y += SLIDER_H;
        }
        else {
            magnitude = 0;
        }
        boolean textBound = false;
        boolean numberBound = false;
        for (String name : fieldNames(mode)) {
            OperationSchema.Field field = mode.inputs().get(name);
            boolean text = field.kind() == OperationSchema.InputKind.TEXT && !textBound;
            boolean number = field.kind() == OperationSchema.InputKind.NUMBER && !numberBound;
            fieldRow(g, op, kind, row, field, name, x, y, w, text, number, partialTick);
            textBound |= text;
            numberBound |= number;
            y += ROW_H;
        }
        if (domainOffered(op, kind, subject)) {
            Component label = Component.translatable("gui.rotp_twoh.external.domain");
            int cw = Math.min(w, PageDraw.chipWidth(label, false));
            PageDraw.filter(g, label, x, y, cw, CHIP_H, domain, over(x, y, cw, CHIP_H));
            hover.named(g, x, y, cw, CHIP_H, label, PageDraw.chipWidth(label, false) > w);
            click(x, y, cw, CHIP_H, () -> {
                domain = !domain;
                host.sound();
            });
            y += CHIP_H + 2;
        }
        else {
            domain = false;
        }
        for (Switch each : realm.switches(op, place(op))) {
            int cw = PageDraw.chipWidth(each.name(), false);
            PageDraw.filter(g, each.name(), x, y, cw, CHIP_H, each.on(), over(x, y, cw, CHIP_H));
            click(x, y, cw, CHIP_H, () -> {
                realm.turn(each.id(), op, place(op));
                host.sound();
            });
            y += CHIP_H + 2;
        }
        if (PageOps.namesTarget(kind)) {
            Component targetName = host.targetName(kind, row);
            if (targetName != null) {
                PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.target_line", targetName), x, y, w, INK);
            }
            y += LINE_H;
        }

        OwPricing.Query q = query(op, kind, row);
        OwQuotes.Answer answer = q != null ? OwQuotes.answer(host.nonce(), OwQuotes.Key.of(q), now()) : null;
        OverwriteQuotes.Detail detail = answer != null ? answer.detail() : null;
        if (detail != null) {
            // each answer lists every field the server offers choices for; one it leaves out has none now
            served.clear();
            served.putAll(detail.choices());
        }
        String missing = missing(mode);
        boolean priced = answer != null && answer.priced();
        Notice notice = ExternalPageRules.notice(missing != null, answer != null, priced);
        CorpseCaps.Need lock = CorpseCaps.lock(corpse, CorpsePower.mask(),
                option.isEmpty() ? List.of() : List.of(option));
        kindLine.told(q != null && lock == null && OwQuotes.answers(host.nonce(), OwQuotes.Key.of(q)), answer, () -> stands(q));
        head(g, op, x, top, kindLine.nameRoom(op.kind(), w), kindLine.shown(op.kind()));

        long price = priced ? answer.souls() : -1;
        boolean short_ = priced && price > host.souls();
        if (priced) {
            Component line = short_ ? Component.translatable("gui.rotp_twoh.page.price_short", OwText.price(price),
                    OwText.souls(price - host.souls())) : Component.translatable("gui.rotp_twoh.page.price",
                            OwText.price(price), OwText.souls(host.souls()));
            PageDraw.fitText(g, line, x, y, w, short_ ? ERROR : INK);
        }
        else if (notice == Notice.PENDING && lock == null) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.external.pending"), x, y, w, INK_SOFT);
        }
        y += PRICE_H;
        if (priced && detail != null) {
            facts(g, detail, x, y, w);
        }
        y += FACTS_H;

        if (told != null && PageDraw.receipt(g, told.result(), x, y, w) > 0
                || host.slots().answer(g, x, y, w) > 0 || stands(q)) {
            // what came of his press stands before what the same press would meet now
        }
        else if (lock != null) {
            PageDraw.band(g, x, y, w, lock.needs(), PaperKit.Glyph.LOCK, INK_SOFT, null);
        }
        else if (notice == Notice.REFUSED) {
            refusal(g, op, kind, answer, x, y, w);
        }

        int by = bottom - BUTTON_H;
        if (pinning) {
            slotPicker(g, op, kind, row, x, by - SlotPicker.HEIGHT, w);
        }
        boolean complete = mode != null && missing == null && mode.accepts(parameters(op)) && lock == null;
        int bx = x;
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        Component busy = host.busy(kind, row);
        boolean can = lock == null && missing == null && q != null && busy == null && takes(q)
                && ExternalPageRules.canInscribe(priced, answer != null && answer.quoteId() != null, price, host.souls());
        int bw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        PageDraw.button(g, inscribe, bx, by, bw, BUTTON_H, can, can && over(bx, by, bw, BUTTON_H), null);
        if (can) {
            click(bx, by, bw, BUTTON_H, () -> inscribe(q));
        }
        hover.zone(g, bx, by, bw, BUTTON_H, busy);
        bx += bw + 3;
        Component pin = Component.translatable("gui.rotp_twoh.page.pin");
        boolean canPin = complete && !op.standOnly();
        int pw = Math.min(x + w - bx, PageDraw.buttonWidth(pin, true));
        PageDraw.button(g, pin, bx, by, pw, BUTTON_H, canPin, canPin && over(bx, by, pw, BUTTON_H), PageDraw.PIN);
        if (canPin) {
            click(bx, by, pw, BUTTON_H, () -> {
                pinning = !pinning;
                host.sound();
            });
        }
        else {
            pinning = false;
        }
    }

    /** Enter on the page: the same as pressing Inscribe, when it may be pressed. */
    void enter(OpDef op, TargetKind kind, int row) {
        sync(op, kind, row);
        OperationSchema.Mode mode = op.mode(option);
        OwPricing.Query q = query(op, kind, row);
        if (mode == null || q == null || missing(mode) != null || CorpseCaps.lock(CorpseCaps.of(op.id()),
                CorpsePower.mask(), option.isEmpty() ? List.of() : List.of(option)) != null || host.busy(kind, row) != null) {
            return;
        }
        OwQuotes.Answer answer = OwQuotes.answer(host.nonce(), OwQuotes.Key.of(q), now());
        boolean priced = answer != null && answer.priced();
        if (ExternalPageRules.canInscribe(priced, answer != null && answer.quoteId() != null,
                priced ? answer.souls() : -1, host.souls())) {
            inscribe(q);
        }
    }

    private void inscribe(OwPricing.Query q) {
        long last = OwState.lastReceipt();
        if (takes(q) && OwRequests.inscribeExternal(host.nonce(), q)) {
            wrote.pressed(q.target(), q.row(), q.op().index(), q, last, now());
            pinning = false;
            host.sound();
        }
    }

    private boolean takes(OwPricing.Query q) {
        return wrote.takes(q.target(), q.row(), q.op().index(), now());
    }

    /** He wrote exactly this and has changed nothing since. */
    private boolean stands(@Nullable OwPricing.Query q) {
        return q != null && wrote.stands(q);
    }

    /** Whether what is chosen here for this operation is what he wrote last ({@link WrittenChoice}). */
    boolean stands(OpDef op, TargetKind kind, int row) {
        return stands(query(op, kind, row));
    }

    /**
     * The quote's facts: how long and how many on one line, the provider's own words on the next. That a write lasts until
     * it is restored stands in the head ({@link KindLine}).
     */
    private void facts(GuiGraphics g, OverwriteQuotes.Detail detail, int x, int y, int w) {
        List<Component> parts = new ArrayList<>();
        if (detail.durationTicks() > 0) {
            parts.add(Component.translatable("gui.rotp_twoh.external.duration",
                    MagnitudeText.slider(new OwModel.Magnitude(0, 0, 0, 0, "ticks"), detail.durationTicks())));
        }
        if (detail.affectedCount() > 1) {
            parts.add(Component.translatable("gui.rotp_twoh.external.affected", detail.affectedCount()));
        }
        detail.resourceCosts().forEach((resource, cost) -> {
            if (cost == null || cost <= 0) {
                return;
            }
            String shown = MagnitudeText.format(new OwModel.Magnitude(0, 0, 0, 0, "count"), cost);
            parts.add(STAMINA.equals(resource) ? Component.translatable("gui.rotp_twoh.external.stamina", shown)
                    : Component.translatable("gui.rotp_twoh.external.resource", Component.translatableWithFallback(
                            "gui.rotp_twoh.external.resource." + resource.getNamespace() + "." + resource.getPath(),
                            OwText.words(resource.toString())), shown));
        });
        if (!parts.isEmpty()) {
            Component line = parts.get(0);
            for (int i = 1; i < parts.size(); i++) {
                line = Component.translatable("gui.rotp_twoh.external.facts", line, parts.get(i));
            }
            PageDraw.fitText(g, line, x, y, w, INK_SOFT);
            hover.named(g, x, y, w, 9, line, PageDraw.width(line) > w);
        }
        if (detail.label() != null) {
            Component said = detail.label().component();
            PageDraw.fitText(g, said, x, y + 10, w, INK_SOFT);
            hover.named(g, x, y + 10, w, 9, said, PageDraw.width(said) > w);
        }
    }

    /** A refusal with the lock: the providing mod's words when it gave some, else the reason's. */
    private void refusal(GuiGraphics g, OpDef op, TargetKind kind, @Nullable OwQuotes.Answer answer, int x, int y,
            int w) {
        if (answer == null) {
            return;
        }
        StateCode state = OwCodes.inContext(answer.state(), kind, op.id().getPath());
        Component words = answer.detail() != null && answer.detail().label() != null ? RelationDraft.why(answer) : null;
        PageDraw.band(g, x, y, w, ExternalPageRules.refusal(state.label(), words), PaperKit.Glyph.LOCK, INK_SOFT, null);
    }

    private void modeCycler(GuiGraphics g, OpDef op, List<String> modes, CorpseCaps.Entry corpse, int x, int y, int w) {
        int at = Math.max(0, modes.indexOf(option));
        button(g, "<", x, y, () -> setOption(op, modes.get(Math.floorMod(at - 1, modes.size()))));
        Component name = modeName(op, option);
        CorpseCaps.Need need = corpse.variants().get(option);
        boolean locked = need != null && !need.met(CorpsePower.mask());
        int room = w - 40 - (locked ? PageDraw.LOCK_ROOM : 0);
        PageDraw.fitText(g, name, x + 20, y + 4, room, INK);
        if (locked) {
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + 20 + Math.min(room, PageDraw.width(name)) + 2, y + 2, INK_SOFT);
        }
        hover.named(g, x + 18, y, w - 36, 16, name, PageDraw.width(name) > room, locked ? need.needs() : null);
        button(g, ">", x + w - 16, y, () -> setOption(op, modes.get((at + 1) % modes.size())));
    }

    private void button(GuiGraphics g, String arrow, int x, int y, Runnable action) {
        PageDraw.button(g, Component.literal(arrow), x, y, 16, 16, true, over(x, y, 16, 16), null);
        click(x, y, 16, 16, () -> {
            action.run();
            host.sound();
        });
    }

    private void fieldRow(GuiGraphics g, OpDef op, TargetKind kind, int row, OperationSchema.Field field, String name,
            int x, int y, int w, boolean text, boolean number, float partialTick) {
        Component label = inputLabel(op, name);
        int labelW = Math.min(w / 3, PageDraw.width(label) + 6);
        PageDraw.fitText(g, label, x, y + 4, labelW - 4, field.required() ? INK : INK_SOFT);
        hover.named(g, x, y, labelW, 16, label, PageDraw.width(label) > labelW - 4);
        int cx = x + labelW;
        int cw = w - labelW;
        switch (field.kind()) {
            case TEXT -> {
                if (text && textField != null) {
                    if (!name.equals(textFor)) {
                        textFor = name;
                        textField.setValue(inputs.get(name) instanceof WriteRequest.Text t ? t.value() : "");
                    }
                    textField.visible = true;
                    textField.place(cx, y, cw, 16);
                    textField.render(g, mouseX, mouseY, partialTick);
                }
            }
            case NUMBER -> {
                if (number && numberField != null) {
                    if (!name.equals(numberFor)) {
                        numberFor = name;
                        numberField.setValue(inputs.get(name) instanceof WriteRequest.Amount a
                                ? MagnitudeText.format(new OwModel.Magnitude(0, 0, 0, 0, "count"), a.value()) : "");
                    }
                    numberRange = field.range().orElse(null);
                    settleNumber();
                    numberField.visible = true;
                    numberField.place(cx, y, cw, 16);
                    numberField.render(g, mouseX, mouseY, partialTick);
                }
            }
            case FLAG -> {
                boolean on = inputs.get(name) instanceof WriteRequest.Flag f && f.value();
                Component word = Component.translatable(on ? "gui.rotp_twoh.external.flag.on"
                        : "gui.rotp_twoh.external.flag.off");
                int fw = Math.min(cw, PageDraw.chipWidth(word, false));
                PageDraw.filter(g, word, cx, y, fw, CHIP_H, on, over(cx, y, fw, CHIP_H));
                click(cx, y, fw, CHIP_H, () -> {
                    inputs.put(name, new WriteRequest.Flag(!on));
                    host.sound();
                });
            }
            default -> {
                List<Pick> picks = picks(op, kind, row, field, name);
                String chosen = picked.get(name);
                if (field.kind() == OperationSchema.InputKind.SUBJECT && chosen != null
                        && picks.stream().noneMatch(p -> p.key().equals(chosen))) {
                    // a mark this client no longer holds: the request must not keep what the page stopped showing
                    picked.remove(name);
                    inputs.remove(name);
                }
                if (op.id().equals(AreaOverwrites.RETURN) && name.equals(AreaOverwrites.PLACE_INPUT)) {
                    places(g, op, name, picks, cx, y - 1, cw);
                }
                else {
                    cycler(g, op, name, picks, cx, y, cw);
                }
            }
        }
    }

    /** What a choice, registry or subject field offers: the server's list when it sent one, else the schema's own. */
    private List<Pick> picks(OpDef op, TargetKind kind, int row, OperationSchema.Field field, String name) {
        List<Pick> out = new ArrayList<>();
        List<OverwriteProvider.Choice> offered = served.get(name);
        switch (field.kind()) {
            case CHOICE -> {
                if (offered != null) {
                    for (OverwriteProvider.Choice c : offered) {
                        out.add(new Pick(c.key(), c.label().component(), new WriteRequest.Selection(c.key())));
                    }
                }
                else {
                    List<String> keys = new ArrayList<>(field.choices());
                    keys.sort(null);
                    for (String c : keys) {
                        out.add(new Pick(c, choiceLabel(op, name, c), new WriteRequest.Selection(c)));
                    }
                }
            }
            case REGISTRY_ID -> {
                if (offered != null) {
                    for (OverwriteProvider.Choice c : offered) {
                        ResourceLocation id = ResourceLocation.tryParse(c.key());
                        if (id != null) {
                            out.add(new Pick(c.key(), c.label().component(), new WriteRequest.RegistryId(id)));
                        }
                    }
                }
            }
            case SUBJECT -> out.addAll(op.id().equals(RelationProvider.RELATION) ? somebody(kind, row) : subjects());
            default -> {}
        }
        return out;
    }

    /** Whom of his marks a being can belong to or hate: the same ones as beside the target. */
    private List<Pick> somebody(TargetKind kind, int row) {
        Minecraft mc = Minecraft.getInstance();
        RelationProvider.Choice choice = RelationProvider.Choice.of(option);
        if (mc.level == null || choice == null) {
            return List.of();
        }
        CrosshairRow cross = host.crosshair();
        Entity target = switch (kind) {
            case MARK -> host.marks().stream().filter(mark -> mark.row() == row).findFirst()
                    .map(mark -> mc.level.getEntity(mark.entityId())).orElse(null);
            case CROSSHAIR -> cross == null ? null : mc.level.getEntity(cross.entityId());
            default -> null;
        };
        return RelationDraft.marked(choice, host.marks(), mark -> mc.level.getEntity(mark.entityId()), target)
                .map(one -> new Pick("mark:" + one.mark().row(), one.mark().name(), one.input())).toList();
    }

    /** A related subject: where he stands, the block he looks at, or one of his living marks. */
    private List<Pick> subjects() {
        List<Pick> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return out;
        }
        ResourceLocation dimension = mc.level.dimension().location();
        out.add(new Pick("here", Component.translatable("gui.rotp_twoh.external.subject.here"),
                new WriteRequest.Related(new SubjectRef.Area(dimension, mc.player.blockPosition(), Optional.empty()))));
        CrosshairRow cross = host.crosshair();
        if (cross != null && cross.pos() != null && cross.kind() != OwCodes.CrosshairKind.ENTITY) {
            out.add(new Pick("crosshair", Component.translatable("gui.rotp_twoh.external.subject.crosshair", cross.name()),
                    new WriteRequest.Related(new SubjectRef.Area(dimension, cross.pos(), Optional.empty()))));
        }
        for (MarkRow m : host.marks()) {
            Entity body = m.isTrace() ? null : mc.level.getEntity(m.entityId());
            if (body != null) {
                out.add(new Pick("mark:" + m.row(), m.name(), new WriteRequest.Related(new SubjectRef.Entity(
                        m.player() ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB, dimension, body.getUUID()))));
            }
        }
        return out;
    }

    private void cycler(GuiGraphics g, OpDef op, String name, List<Pick> picks, int x, int y, int w) {
        String chosen = picked.get(name);
        int at = -1;
        for (int i = 0; i < picks.size(); i++) {
            if (picks.get(i).key().equals(chosen)) {
                at = i;
            }
        }
        boolean can = !picks.isEmpty();
        int index = at;
        PageDraw.button(g, Component.literal("<"), x, y, 16, 16, can, can && over(x, y, 16, 16), null);
        PageDraw.button(g, Component.literal(">"), x + w - 16, y, 16, 16, can, can && over(x + w - 16, y, 16, 16), null);
        if (can) {
            click(x, y, 16, 16, () -> choose(name, picks, index < 0 ? picks.size() - 1 : index - 1));
            click(x + w - 16, y, 16, 16, () -> choose(name, picks, index + 1));
        }
        // with nothing to choose the greyed arrows say it
        Component shown = at >= 0 ? picks.get(at).label() : can ? unset(op, name) : Component.empty();
        PageDraw.fitText(g, shown, x + 20, y + 4, w - 40, at >= 0 ? INK : INK_SOFT);
        hover.zone(g, x + 18, y, w - 36, 16, shown);
    }

    /** What a field says while nothing is chosen; an operation may name what it takes then. */
    private static Component unset(OpDef op, String name) {
        return Component.translatableWithFallback(op.key() + ".input." + name + ".unset",
                Component.translatable("gui.rotp_twoh.external.unset").getString());
    }

    /** The noted places, any number of them: a button that names the chosen one and opens the page's list. */
    private void places(GuiGraphics g, OpDef op, String name, List<Pick> picks, int x, int y, int w) {
        String key = picked.get(name);
        Pick chosen = picks.stream().filter(p -> p.key().equals(key)).findFirst().orElse(null);
        boolean can = !picks.isEmpty();
        Component whole = chosen != null ? chosen.label() : can ? unset(op, name) : Component.empty();
        int nameX = x + 5;
        int room = PageDraw.choiceRoom(nameX, x, w);
        Component line = PlaceRow.line(whole, room, PageDraw::width);
        PageDraw.choiceButton(g, line != null ? line : whole, nameX, x, y, w, can, can && over(x, y, w, 18));
        hover.named(g, x, y, w, 18, whole, PageDraw.width(whole) > room);
        if (can) {
            click(x, y, w, 18, () -> host.openPlaces(picks.stream().map(p -> new AttributePicker.Place(p.label(),
                    p == chosen, () -> take(name, p))).toList()));
        }
    }

    private void choose(String name, List<Pick> picks, int index) {
        take(name, picks.get(Math.floorMod(index, picks.size())));
        host.sound();
    }

    private void take(String name, Pick p) {
        picked.put(name, p.key());
        inputs.put(name, p.input());
    }

    private void typedText(String value) {
        if (textFor.isEmpty()) {
            return;
        }
        if (value.isEmpty()) {
            inputs.remove(textFor);
        }
        else {
            inputs.put(textFor, new WriteRequest.Text(value));
        }
    }

    private void typedNumber(String value) {
        if (numberFor.isEmpty()) {
            return;
        }
        Double parsed = null;
        try {
            if (value.startsWith("#") && value.length() > 1) {
                parsed = (double) Integer.parseInt(value.substring(1), 16);
            }
            else if (!value.isEmpty() && !value.equals("-") && !value.equals("+") && !value.equals(".")) {
                parsed = Double.parseDouble(value);
            }
        } catch (NumberFormatException e) {
            parsed = null;
        }
        if (parsed == null || !Double.isFinite(parsed)) {
            inputs.remove(numberFor);
        }
        else {
            inputs.put(numberFor, new WriteRequest.Amount(parsed));
        }
    }

    private void slider(GuiGraphics g, OwModel.Magnitude range, int x0, int y, int w0) {
        sliderRange = range;
        int x = x0;
        int w = w0;
        if (w0 >= 3 * 16 + 24) {
            PageDraw.button(g, Component.literal("<"), x0, y, 16, 16, true, over(x0, y, 16, 16), null);
            click(x0, y, 16, 16, () -> nudge(range, -1));
            int rx = x0 + w0 - 16;
            PageDraw.button(g, Component.literal(">"), rx, y, 16, 16, true, over(rx, y, 16, 16), null);
            click(rx, y, 16, 16, () -> nudge(range, 1));
            x = x0 + 18;
            w = w0 - 36;
        }
        double frac = range.max() > range.min() ? (magnitude - range.min()) / (range.max() - range.min()) : 1;
        PageDraw.slider(g, x, y, w, 16, frac, amount(range, magnitude), over(x, y, w, 16) || sliderDrag);
        int[] body = {x, y, w, 16};
        slider = body;
        click(x, y, w, 16, () -> {
            sliderDrag = true;
            slideTo(mouseX);
        });
    }

    private void nudge(OwModel.Magnitude range, int steps) {
        magnitude = SliderRange.nudge(range, magnitude, steps);
        host.sound();
    }

    private void slideTo(double mx) {
        if (slider == null || sliderRange == null) {
            return;
        }
        double frac = Mth.clamp((mx - slider[0] - 1) / Math.max(1, slider[2] - 4), 0, 1);
        magnitude = sliderRange.clamp(sliderRange.min() + frac * (sliderRange.max() - sliderRange.min()));
    }

    private void slotPicker(GuiGraphics g, OpDef op, TargetKind kind, int row, int x, int y, int w) {
        List<Preset> presets = host.presets();
        SlotPicker.draw(g, presets, x, y, w, mouseX, mouseY);
        for (int i = 0; i < SlotPicker.SLOTS; i++) {
            int[] at = SlotPicker.slot(i, x, y, w);
            int slot = i;
            click(at[0], at[1], at[2], at[3], () -> {
                OwPricing.Query q = query(op, kind, row);
                if (q != null && OwRequests.pinExternal(host.nonce(), q, slot)) {
                    host.slots().pinned(op.index());
                    pinning = false;
                    host.sound();
                }
            });
        }
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        if (!drawn) {
            return false;
        }
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3]) {
                if (!(textField != null && textField.visible && textField.isMouseOver(mx, my)
                        || numberField != null && numberField.visible && numberField.isMouseOver(mx, my))) {
                    stopTyping();
                }
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    boolean drag(double mx) {
        if (!sliderDrag) {
            return false;
        }
        slideTo(mx);
        return true;
    }

    boolean release() {
        if (!sliderDrag) {
            return false;
        }
        sliderDrag = false;
        host.sound();
        return true;
    }

    boolean scroll(double mx, double my, double delta, boolean fast) {
        if (!drawn || slider == null || sliderRange == null) {
            return false;
        }
        if (mx >= slider[0] - 18 && my >= slider[1] && mx < slider[0] + slider[2] + 18 && my < slider[1] + slider[3]) {
            magnitude = SliderRange.nudge(sliderRange, magnitude, (delta > 0 ? 1 : -1) * (fast ? 10 : 1));
            return true;
        }
        return false;
    }

    /** The detail was drawn this frame (its clicks, slider and keys count only then). */
    boolean drawn() {
        return drawn;
    }
}
