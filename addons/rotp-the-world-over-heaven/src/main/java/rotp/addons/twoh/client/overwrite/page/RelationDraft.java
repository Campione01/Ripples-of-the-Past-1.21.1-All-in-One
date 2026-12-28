package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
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
import rotp.addons.twoh.client.overwrite.line.LineControl.Window;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LineWords;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.client.overwrite.past.PastSentences;
import rotp.addons.twoh.net.OverwriteWire.Somebody;
import rotp.addons.twoh.overwrite.past.PastOption.Asks;
import rotp.addons.twoh.overwrite.past.PastWords;
import rotp.addons.twoh.overwrite.past.RelationProvider;
import rotp.addons.twoh.overwrite.past.RelationProvider.Choice;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Input;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Whose a being is or whom it hates from now on. Somebody is picked among his marks and the players around, or named: a
 * player's name is enough. Client thread.
 */
final class RelationDraft extends LineDraft {
    /** The word for whoever is picked. */
    private static final String WHO = "who";
    /** The switch for those of its kind around it. */
    private static final String TOGETHER = RelationProvider.TOGETHER;
    private static final String NAME = "name:";
    private static final String PLAYER_NAME = "[A-Za-z0-9_]{1,16}";
    private static final LineIcon PLAYER = new LineIcon.Stack(new ItemStack(Items.PLAYER_HEAD));

    /** @param id of its entry in the window */
    private record One(String id, Component name, Choice choice, Map<String, Input> inputs, LineIcon icon) {}

    /** How one of the ways begins. */
    interface Setup {
        RelationDraft on(PageSession session, OpDef op, Target target, RealmAnswer realm);
    }

    private final PageSession session;
    private final OpDef op;
    private final Target target;
    private final RealmAnswer realm;
    private final boolean asks;
    private final boolean hates;
    @Nullable
    private One one;
    private boolean together;
    private List<LineEntry> found = List.of();

    private RelationDraft(PageSession session, OpDef op, Target target, RealmAnswer realm, boolean hates, @Nullable Choice fixed) {
        this.session = session;
        this.op = op;
        this.target = target;
        this.realm = realm;
        this.hates = hates;
        asks = fixed == null;
        one = asks ? null : new One("", PageFacts.text("nobody"), fixed, Map.of(), LineIcon.NONE);
    }

    static RelationDraft yours(PageSession session, OpDef op, Target target, RealmAnswer realm) {
        return new RelationDraft(session, op, target, realm, false, Choice.YOURS);
    }

    static RelationDraft belongsTo(PageSession session, OpDef op, Target target, RealmAnswer realm) {
        return new RelationDraft(session, op, target, realm, false, null);
    }

    static RelationDraft belongsToNobody(PageSession session, OpDef op, Target target, RealmAnswer realm) {
        return new RelationDraft(session, op, target, realm, false, Choice.NOBODYS);
    }

    static RelationDraft turnsOn(PageSession session, OpDef op, Target target, RealmAnswer realm) {
        return new RelationDraft(session, op, target, realm, true, null);
    }

    static RelationDraft forgets(PageSession session, OpDef op, Target target, RealmAnswer realm) {
        return new RelationDraft(session, op, target, realm, true, Choice.HATES_NOBODY);
    }

    /** What a view calls whom the server names. */
    static Component called(PageSession session, Somebody somebody) {
        return isHim(session, somebody) ? PastSentences.you()
                : somebody.name().getString().isEmpty() ? Component.translatable("past.rotp_twoh.somebody") : somebody.name();
    }

    static boolean isHim(PageSession session, @Nullable Somebody somebody) {
        Entity himself = session.body(TargetKind.SELF, -1);
        return somebody != null && himself != null && himself.getUUID().equals(somebody.id());
    }

    @Override
    Component says() {
        return one != null && one.choice() == Choice.YOURS ? PageFacts.text("yours")
                : PageFacts.text(hates ? "hostile" : "owner", LineWords.word(name()));
    }

    /** Whoever is picked, or anybody else. */
    private Component name() {
        return one == null ? PastSentences.open(Asks.WHO) : one.name();
    }

    private Picker picker() {
        return new Picker(WHO, name(), one != null, one == null ? LineIcon.NONE : one.icon(), new Window(null, PLAYER));
    }

    @Override
    List<LineControl> controls() {
        List<LineControl> controls = new ArrayList<>();
        if (asks) {
            controls.add(picker());
        }
        if (hates) {
            Component lock = CorpseLimitText.unlock(TheWorldOverHeavenAddon.id("will_enrage"),
                    limits -> limits.getOrDefault("radius", 1.0) != 0).reason();
            controls.add(new Switch(TOGETHER, PageFacts.text("nearby"), together && lock == null, lock));
        }
        controls.addAll(realm.switches(op, -1));
        return controls;
    }

    @Nullable
    private OwPricing.Query query(@Nullable One whom) {
        if (whom == null || op.mode(whom.choice().id()) == null) {
            return null;
        }
        var inputs = new HashMap<>(whom.inputs());
        if (hates && together) {
            inputs.put(TOGETHER, new WriteRequest.Flag(true));
        }
        return OwPricing.Query.external(op, target.kind(), target.row(),
                new WriteRequest.Parameters(0, whom.choice().id(), "", realm.lasts(op, -1), inputs));
    }

    @Nullable
    private OwQuotes.Answer answer(@Nullable One whom) {
        OwPricing.Query order = query(whom);
        return order == null ? null : session.answer(OwQuotes.Key.of(order));
    }

    /** What keeps it from belonging to him keeps it from belonging to anybody. */
    @Override
    @Nullable
    Component lock() {
        OwQuotes.Answer answer = asks && !hates ? answer(new One("", Component.empty(), Choice.YOURS, Map.of(), PLAYER)) : null;
        return answer != null && PageOps.locked(answer.state()) ? why(answer) : null;
    }

    /** What the server says against an order, in its own words where it has some. */
    static Component why(OwQuotes.Answer refused) {
        var words = refused.detail() == null ? null : refused.detail().label();
        return words == null ? refused.state().label() : PastWords.needed(words).map(part -> CorpseLimitText.need(part).needs())
                .orElseGet(words::component);
    }

    @Override
    LineOffer offer() {
        if (!PageOps.exists(session.page(), target.kind(), target.row())) {
            return LineOffer.refused(PageOps.gone(target.kind()));
        }
        Component lock = lock();
        if (lock != null) {
            return LineOffer.locked(lock);
        }
        if (one == null) {
            return UNCHOSEN;
        }
        OwQuotes.Answer answer = answer(one);
        if (answer == null) {
            return LineOffer.asking();
        }
        if (!answer.priced()) {
            return PageOps.locked(answer.state()) ? LineOffer.locked(why(answer)) : LineOffer.refused(why(answer));
        }
        return LineOffer.at(answer.souls(), PagePrices.payable(answer.souls(), session.page().souls()));
    }

    /** A line sends one press at a time by itself. */
    @Override
    boolean takes() {
        return true;
    }

    @Override
    boolean write() {
        OwPricing.Query order = query(one);
        return order != null && offer().ready() && OwRequests.inscribeExternal(session.page().nonce(), order);
    }

    @Override
    int op() {
        return op.index();
    }

    /** Whoever is not there any more is not picked any more. One who was named only by name may come yet. */
    @Override
    void refresh() {
        if (asks && one != null && !one.id().startsWith(NAME) && listed().noneMatch(there -> there.id().equals(one.id()))) {
            one = null;
        }
    }

    @Override
    Step change(String control, LineChange change) {
        if (!(change instanceof LineChange.Pick pick)) {
            return Step.NONE;
        }
        if (control.equals(TOGETHER) && hates && pick.id().equals(TOGETHER)) {
            together = !together;
            return Step.MOVED;
        }
        if (realm.turn(control, op, -1)) {
            return Step.MOVED;
        }
        One next = !control.equals(WHO) || !asks ? null : listed().filter(there -> there.id().equals(pick.id())).findFirst()
                .orElseGet(() -> pick.id().startsWith(NAME) ? named(pick.id().substring(NAME.length())) : null);
        if (next == null) {
            return Step.NONE;
        }
        if (one != null && one.id().equals(next.id())) {
            return Step.SAME;
        }
        one = next;
        return Step.MOVED;
    }

    /** Null for what is no player's name. */
    @Nullable
    private One named(String name) {
        return !name.matches(PLAYER_NAME) ? null : new One(NAME + name, Component.literal(name),
                hates ? Choice.HATES_NAMED : Choice.OF_NAMED, Map.of(RelationProvider.NAME, new WriteRequest.Text(name)), PLAYER);
    }

    /** One of his marks who is there, and what an order says that names them. */
    record Marked(MarkRow mark, Entity body, Input input) {}

    /**
     * Whom of his marks an order can name for this: never the target itself, and nobody but players where only a player will do.
     *
     * @param target the body of the target, null when it has none here
     */
    static Stream<Marked> marked(Choice choice, List<MarkRow> marks, Function<MarkRow, Entity> bodies, @Nullable Entity target) {
        return marks.stream().filter(mark -> !mark.isTrace() && (mark.player() || !choice.asksPlayer())).flatMap(mark -> {
            Entity body = bodies.apply(mark);
            return body == null || body == target ? Stream.empty() : Stream.of(new Marked(mark, body, new WriteRequest.Related(
                    new SubjectRef.Entity(mark.player() ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB,
                            body.level().dimension().location(), body.getUUID()))));
        });
    }

    /** His marks, then the other players around, who are known by their names whether they are marked or not. */
    private Stream<One> listed() {
        var level = session.level();
        Entity himself = session.body(TargetKind.SELF, -1);
        if (level == null || himself == null) {
            return Stream.empty();
        }
        Choice choice = hates ? Choice.HATES_MARKED : Choice.OF_MARKED;
        Stream<One> marked = marked(choice, session.page().marks(), mark -> session.body(TargetKind.MARK, mark.row()),
                session.body(target.kind(), target.row())).filter(there -> !there.mark().player())
                .map(there -> new One("mark:" + there.mark().row(), there.mark().name(), choice,
                        Map.of(RelationProvider.WHO, there.input()),
                        new LineIcon.Being(BuiltInRegistries.ENTITY_TYPE.getKey(there.body().getType()))));
        Stream<One> players = level.players().stream().filter(player -> player != himself && !player.isSpectator())
                .map(Player::getGameProfile).map(profile -> named(profile.getName())).filter(Objects::nonNull);
        return Stream.concat(marked, players);
    }

    @Override
    List<LineEntry> entries(String control, String search) {
        if (!control.equals(WHO) || !asks) {
            return List.of();
        }
        String typed = search.strip();
        List<One> some = new ArrayList<>(listed().filter(there -> there.name().getString().toLowerCase(Locale.ROOT)
                .contains(typed.toLowerCase(Locale.ROOT))).toList());
        One other = some.isEmpty() ? named(typed) : null;
        if (other != null) {
            some.add(other);
        }
        List<LineEntry> now = some.stream().map(there -> new LineEntry(there.id(), there.name(), there.icon(), null,
                one != null && one.id().equals(there.id()))).toList();
        if (!now.equals(found)) {
            found = now;
        }
        return found;
    }
}
