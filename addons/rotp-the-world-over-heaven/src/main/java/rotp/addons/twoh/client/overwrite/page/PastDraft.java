package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import javax.annotation.Nullable;

import rotp.addons.twoh.TwohPastMaterials;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LineControl.Picker;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.line.LineControl.Typed;
import rotp.addons.twoh.client.overwrite.line.LineControl.Window;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.client.overwrite.past.PastSentences;
import rotp.addons.twoh.client.overwrite.past.ToldPast;
import rotp.addons.twoh.overwrite.past.PastOption;
import rotp.addons.twoh.overwrite.past.PastOption.Asks;
import rotp.addons.twoh.overwrite.past.PastProvider;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Something that can be said to have happened instead of a line of a past, written by the past's own operations. Whoever or
 * whatever it names is picked, a name is typed. Client thread.
 */
final class PastDraft extends LineDraft {
    private static final LineIcon PLAYER = new LineIcon.Stack(new ItemStack(Items.PLAYER_HEAD));
    private static final LineIcon BLOCK = new LineIcon.Stack(new ItemStack(Items.GRASS_BLOCK));
    private static final LineIcon EFFECT = new LineIcon.Stack(new ItemStack(Items.POTION));

    /**
     * Whoever or whatever can be named.
     *
     * @param name in the list, alone
     * @param said inside a sentence
     * @param mod null for a being, which is found by its name alone
     */
    private record Named(String id, Component name, Component said, @Nullable String mod, LineIcon icon, WriteRequest.Input input) {}

    /** What the entries were listed for. */
    private record Asked(List<Named> among, String search, @Nullable Named picked) {}

    private final PageSession session;
    private final OpDef op;
    /** The target that it is told of, in a list of all its past or not, and the one that it is written on. */
    private final Target of;
    private final boolean whole;
    private final Target on;
    private final String line;
    private final RealmAnswer realm;
    /** The server has said that this lasts whatever he answers. */
    private boolean forGood;
    private ToldPast.Choice choice;
    @Nullable
    private ToldPast seen;
    @Nullable
    private Named picked;
    private String typed = "";
    private boolean together;
    /** Its sentence as it is set now; null when that has changed. */
    @Nullable
    private Component says;
    /** The things that can be named, which do not change while he is at it. */
    @Nullable
    private List<Named> things;
    @Nullable
    private Asked asked;
    private List<LineEntry> found = List.of();

    PastDraft(PageSession session, RealmAnswer realm, OpDef op, Target of, boolean whole, Target on, ToldPast.Line line,
            ToldPast.Choice choice) {
        this.session = session;
        this.realm = realm;
        this.op = op;
        this.of = of;
        this.whole = whole;
        this.on = on;
        this.line = line.id();
        this.choice = choice;
    }

    /** As the server tells it now, or as it told it last. */
    private ToldPast.Choice choice() {
        ToldPast now = session.past(of.kind(), of.row(), whole);
        if (now != null && now != seen) {
            seen = now;
            ToldPast.Line there = now.line(line);
            ToldPast.Choice next = there == null ? null : there.choice(choice.id());
            if (next != null) {
                choice = next;
                says = null;
            }
        }
        return choice;
    }

    // ---------------------------------------------------------------------------------------------- its words
    /** Whoever or whatever has to be named for it; null when nothing has. */
    @Nullable
    private LineControl word() {
        Asks asks = choice().asks();
        return switch (asks) {
            case NOTHING, YOU -> null;
            case WHO, PLAYER -> picker(PastOption.WHO, asks, PLAYER);
            case BLOCK -> picker(PastOption.BLOCK, asks, BLOCK);
            case EFFECT -> picker(PastOption.EFFECT, asks, EFFECT);
            case NAME -> new Typed(PastOption.NAME, typed, AnvilMenu.MAX_NAME_LENGTH, PastSentences.open(asks), null);
        };
    }

    private Picker picker(String id, Asks asks, LineIcon tab) {
        return new Picker(id, picked == null ? PastSentences.open(asks) : picked.name(), picked != null,
                picked == null ? LineIcon.NONE : picked.icon(), new Window(null, tab));
    }

    @Override
    Component says() {
        ToldPast.Choice now = choice();
        if (says == null) {
            LineControl word = word();
            says = word == null ? now.says() : now.says(word instanceof Picker && picked != null ? picked.said() : word.word());
        }
        return says;
    }

    @Override
    List<LineControl> controls() {
        List<LineControl> out = new ArrayList<>();
        LineControl word = word();
        if (word != null) {
            out.add(word);
        }
        if (choice().choice().together()) {
            out.add(new Switch(PastOption.TOGETHER, PastSentences.together(choice.choice().option()), together, null));
        }
        if (!forGood) {
            out.addAll(realm.switches(op, -1));
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------- its price
    /** Null while something still has to be named. */
    @Nullable
    private OwPricing.Query order() {
        LineControl word = word();
        if (word == null) {
            return order(Map.of());
        }
        WriteRequest.Input named = word instanceof Typed ? typed.isBlank() ? null : new WriteRequest.Text(typed)
                : picked == null ? null : picked.input();
        return named == null ? null : order(Map.of(word.id(), named));
    }

    /** {@code named}: whoever or whatever has to be named for it. Null for what this server does not know. */
    @Nullable
    private OwPricing.Query order(Map<String, WriteRequest.Input> named) {
        PastOption option = choice().choice().option();
        if (op.mode(option.id()) == null) {
            return null;
        }
        var inputs = new HashMap<>(named);
        inputs.put(PastOption.LINE, new WriteRequest.Text(choice.choice().subject().id()));
        if (together && choice.choice().together()) {
            inputs.put(PastOption.TOGETHER, new WriteRequest.Flag(true));
        }
        return OwPricing.Query.external(op, on.kind(), on.row(),
                new WriteRequest.Parameters(0, option.id(), "", realm.lasts(op, -1), inputs));
    }

    @Override
    LineOffer offer() {
        if (!PageOps.exists(session.page(), on.kind(), on.row())) {
            return LineOffer.refused(null);
        }
        OwPricing.Query order = order();
        if (order == null) {
            return UNCHOSEN;
        }
        OwQuotes.Answer answer = session.answer(OwQuotes.Key.of(order));
        forGood = answer != null && answer.priced() && answer.detail() != null && answer.detail().effective().permanent()
                && !realm.lasts(op, -1);
        return answer == null ? LineOffer.asking() : !answer.priced() ? LineOffer.refused(null)
                : LineOffer.at(answer.souls(), PagePrices.payable(answer.souls(), session.page().souls()));
    }

    /** The server names only what can be written, so there is nothing that would have to say why it cannot. */
    @Override
    @Nullable
    Component lock() {
        return null;
    }

    @Override
    @Nullable
    Component busy() {
        return on.kind() == TargetKind.SELF ? session.speaking() : null;
    }

    /** A line sends one press at a time by itself. */
    @Override
    boolean takes() {
        return true;
    }

    @Override
    boolean write() {
        OwPricing.Query order = order();
        return order != null && offer().ready() && OwRequests.inscribeExternal(session.page().nonce(), order);
    }

    @Override
    int op() {
        return op.index();
    }

    @Override
    Target on() {
        return on;
    }

    // ---------------------------------------------------------------------------------------------- what he sets
    /** Whoever is not there any more is not named any more; of the others the server is asked before he looks for one. */
    @Override
    void refresh() {
        Asks asks = choice().asks();
        if (asks != Asks.WHO && asks != Asks.PLAYER) {
            return;
        }
        List<Named> there = beings(asks);
        if (picked != null && !there.contains(picked)) {
            name(null);
        }
        there.forEach(this::canBe);
    }

    private void name(@Nullable Named next) {
        picked = next;
        says = null;
    }

    @Override
    Step change(String control, LineChange change) {
        if (control.equals(PastOption.TOGETHER)) {
            if (!choice().choice().together() || !(change instanceof LineChange.Pick pick) || !pick.id().equals(control)) {
                return Step.NONE;
            }
            together = !together;
            return Step.MOVED;
        }
        if (change instanceof LineChange.Pick && realm.turn(control, op, -1)) {
            return Step.MOVED;
        }
        LineControl word = word();
        if (word == null || !word.id().equals(control)) {
            return Step.NONE;
        }
        if (word instanceof Typed name) {
            if (!(change instanceof LineChange.Type type) || type.text().length() > name.maxLength()) {
                return Step.NONE;
            }
            if (type.text().equals(typed)) {
                return Step.SAME;
            }
            typed = type.text();
            says = null;
            return Step.MOVED;
        }
        Named next = change instanceof LineChange.Pick pick ? named().stream().filter(each -> each.id().equals(pick.id()))
                .findFirst().orElse(null) : null;
        if (next == null || next.equals(picked)) {
            return next == null ? Step.NONE : Step.SAME;
        }
        name(next);
        return Step.MOVED;
    }

    // ---------------------------------------------------------------------------------------------- whom, what
    @Override
    List<LineEntry> entries(String control, String search) {
        if (!(word() instanceof Picker picker) || !picker.id().equals(control)) {
            return List.of();
        }
        Asked now = new Asked(named(), search, picked);
        if (!now.equals(asked)) {
            asked = now;
            SearchQuery query = SearchQuery.parse(search);
            found = now.among().stream().filter(each -> query.matches(each.name().getString(), each.mod() == null ? "" : each.id(),
                    each.mod() == null ? "" : each.mod())).map(each -> new LineEntry(each.id(), each.name(), each.icon(), null,
                            each.equals(picked))).toList();
        }
        return found;
    }

    /** Of beings only those it can be said of: the server is asked for each. Things are too many for that. */
    private List<Named> named() {
        Asks asks = choice().asks();
        if (asks == Asks.WHO || asks == Asks.PLAYER) {
            return beings(asks).stream().filter(this::canBe).toList();
        }
        if (things == null) {
            things = (asks == Asks.BLOCK ? blocks() : asks == Asks.EFFECT ? effects() : Stream.<Named>empty()).toList();
        }
        return things;
    }

    private boolean canBe(Named being) {
        OwPricing.Query order = order(Map.of(PastOption.WHO, being.input()));
        OwQuotes.Answer answer = order == null ? null : session.answer(OwQuotes.Key.of(order));
        return answer != null && answer.priced();
    }

    /** He himself first, then his marks. */
    private List<Named> beings(Asks asks) {
        var level = session.level();
        Entity himself = session.body(TargetKind.SELF, -1);
        if (level == null || himself == null) {
            return List.of();
        }
        ResourceLocation dimension = level.dimension().location();
        List<Named> out = new ArrayList<>();
        if (choice.choice().option().canNameWriter()) {
            out.add(new Named(himself.getStringUUID(), PastSentences.pickYou(), PastSentences.you(), null, new LineIcon.Face(himself.getId()),
                    being(SubjectRef.Kind.SELF, dimension, himself)));
        }
        for (MarkRow mark : session.page().marks()) {
            Entity body = mark.isTrace() || mark.erased() || asks == Asks.PLAYER && !mark.player() ? null
                    : session.body(TargetKind.MARK, mark.row());
            if (body != null) {
                out.add(new Named(body.getStringUUID(), mark.name(), mark.name(), null,
                        mark.player() ? PLAYER : new LineIcon.Being(mark.type()),
                        being(mark.player() ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB, dimension, body)));
            }
        }
        return out;
    }

    private static WriteRequest.Input being(SubjectRef.Kind kind, ResourceLocation dimension, Entity body) {
        return new WriteRequest.Related(new SubjectRef.Entity(kind, dimension, body.getUUID()));
    }

    /** The blocks he could make as well. */
    private static Stream<Named> blocks() {
        return StreamSupport.stream(OwItems.creatableItems().spliterator(), false).map(BuiltInRegistries.ITEM::byId)
                .filter(BlockItem.class::isInstance).map(BlockItem.class::cast)
                .filter(item -> !TwohPastMaterials.isForbidden(item.getBlock().defaultBlockState()))
                .map(item -> thing(BuiltInRegistries.BLOCK.getKey(item.getBlock()), item.getDescription(),
                        new LineIcon.Stack(new ItemStack(item))));
    }

    private Stream<Named> effects() {
        return Stream.of(PastProvider.BENEFIT, PastProvider.HARM).flatMap(id -> session.operations().stream()
                .filter(each -> each.id().equals(id))).flatMap(each -> each.options().stream()).map(option -> {
                    ResourceLocation id = ResourceLocation.parse(option.id());
                    return thing(id, option.name(), new LineIcon.Effect(id));
                });
    }

    private static Named thing(ResourceLocation id, Component name, LineIcon icon) {
        return new Named(id.toString(), name, name, AttrText.mod(id.getNamespace()), icon, new WriteRequest.RegistryId(id));
    }
}
