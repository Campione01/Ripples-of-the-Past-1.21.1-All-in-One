package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;

/** What the operation list makes of the answers it has been given. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PageOpsGameTests {
    private static final int COW = 1, ERASED = 2, VESSEL = 3, STAND = 4;
    private static final int NONE = -1;

    private PageOpsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void choicesWiderThanTheirColumnGoOnBelow(GameTestHelper helper) {
        // "Single" and "Within 4 blocks", "Within 8 blocks" with their locks, in the widest column and narrower ones
        int[] widths = {40, 97, 97};
        for (int column : new int[] {199, 140, 110}) {
            int[][] placed = ChipRows.place(widths, 10, column, 0, 14);
            int right = 10;
            int line = 0;
            for (int i = 0; i < widths.length; i++) {
                int[] at = placed[i];
                helper.assertTrue(at[2] == widths[i] && at[0] >= 10 && at[0] + at[2] <= 10 + column
                                && (at[1] == line ? at[0] >= right : at[1] >= line + 14 && at[0] == 10),
                        "Choice " + i + " of a column of " + column + " stands at " + Arrays.toString(at));
                right = at[0] + at[2];
                line = at[1];
            }
            helper.assertValueEqual(ChipRows.height(placed), line + 14, "The height of a column of " + column);
        }
        helper.assertValueEqual(ChipRows.height(ChipRows.place(widths, 10, 240, 0, 14)), 14, "Choices that fit in one line");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anOperationIsListedWhenOneOfItsSelectionsCanBeWritten(GameTestHelper helper) {
        var listing = list(TargetKind.MARK, COW, NONE, new Answers(Map.of(
                "heal", List.of(StateCode.NO_PERMISSION, StateCode.OK),
                "harm", List.of(StateCode.PROTECTED, StateCode.LIMIT_REACHED),
                "restore_full", List.of(StateCode.CORPSE_THRESHOLD),
                "undying", List.of(StateCode.WRONG_TARGET, StateCode.CORPSE_THRESHOLD),
                "erase", List.of(StateCode.ASCENSION_REQUIRED)), Set.of("cleanse")), "heal", "harm", "restore_full",
                "undying", "erase", "cleanse");
        helper.assertValueEqual(paths(listing), List.of("heal", "restore_full", "undying"),
                "Listed must be what can be written now and what only a missing part shuts");
        var heal = listing.rows().getFirst();
        helper.assertTrue(heal.state() == StateCode.OK && heal.query().option() == 1,
                "The row must show the option that can be written: " + heal);
        helper.assertTrue(listing.rows().stream().skip(1).allMatch(row -> row.state() == StateCode.CORPSE_THRESHOLD),
                "A missing part must show as the lock: " + listing);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anAmountThatOpensItLeavesTheRowAsItOpens(GameTestHelper helper) {
        var asks = new Answers(Map.of("heal", List.of(StateCode.LIMIT_REACHED, StateCode.OK)), Set.of()) {
            @Override
            public List<OwPricing.Query> selections(OpDef op, TargetKind kind, int row) {
                return List.of(new OwPricing.Query(op, kind, row, 20, 0, false, -1),
                        new OwPricing.Query(op, kind, row, 1, 0, false, -1));
            }

            @Override
            public StateCode state(OwPricing.Query query) {
                return query.magnitude() == 1 ? StateCode.OK : StateCode.LIMIT_REACHED;
            }
        };
        var rows = list(TargetKind.MARK, COW, NONE, asks, "heal").rows();
        helper.assertTrue(rows.size() == 1 && rows.getFirst().state() == StateCode.OK
                && rows.getFirst().query().magnitude() == 20, "The row must open as its detail does: " + rows);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void theChosenOperationStaysForItsReceipt(GameTestHelper helper) {
        var refused = new Answers(Map.of("heal", List.of(StateCode.ALREADY_EXISTS), "harm", List.of(StateCode.PROTECTED)),
                Set.of());
        int heal = op("heal").index();
        helper.assertValueEqual(paths(list(TargetKind.MARK, COW, heal, refused, "heal", "harm")), List.of("heal"),
                "What he has just written must stay on the page with its receipt");
        helper.assertValueEqual(paths(list(TargetKind.SELF, NONE, op("harm").index(), refused, "harm")), List.of(),
                "A chosen operation that never fits the target must leave");
        var stands = new Answers(Map.of("heal", List.of(StateCode.ALREADY_EXISTS), "will_pacify",
                List.of(StateCode.ALREADY_EXISTS)), Set.of());
        helper.assertValueEqual(paths(list(TargetKind.MARK, COW, NONE, stands, "heal", "will_pacify")),
                List.of("will_pacify"), "What he can write again for another time must stay listed");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aChangedBeingCanBecomeSomethingElse(GameTestHelper helper) {
        for (var each : Map.of(StateCode.ALREADY_SO, List.of("form"), StateCode.FORM_DECIDES, List.<String>of()).entrySet()) {
            helper.assertValueEqual(paths(list(TargetKind.MARK, COW, NONE, new Answers(Map.of("form", List.of(each.getKey())), Set.of()), "form")),
                    each.getValue(), "Listed when the server says " + each.getKey() + " of what the page asks it by");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anEmptyListSaysWhatShutIt(GameTestHelper helper) {
        var listing = list(TargetKind.MARK, COW, NONE, new Answers(Map.of("heal", List.of(StateCode.PROTECTED),
                "harm", List.of(StateCode.LIMIT_REACHED), "purge", List.of(StateCode.PROTECTED)), Set.of()), "harm", "heal",
                "purge");
        helper.assertTrue(listing.rows().isEmpty() && listing.nothing() == StateCode.PROTECTED,
                "The list must say what most of its operations were refused for: " + listing);
        helper.assertTrue(list(TargetKind.MARK, COW, NONE, new Answers(Map.of("heal", List.of(StateCode.OK),
                "harm", List.of(StateCode.PROTECTED)), Set.of()), "heal", "harm").nothing() == null,
                "A list with something in it needs no reason");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void whatNeedsAFieldFirstIsListed(GameTestHelper helper) {
        var asks = new Answers(Map.of("heal", List.of(StateCode.PROTECTED)), Set.of()) {
            @Override
            public List<OwPricing.Query> selections(OpDef op, TargetKind kind, int row) {
                return Arrays.asList((OwPricing.Query) null);
            }
        };
        var rows = list(TargetKind.MARK, COW, NONE, asks, "heal").rows();
        helper.assertTrue(rows.size() == 1 && rows.getFirst().state() == StateCode.OK && rows.getFirst().query() == null,
                "An operation that still asks for something must open: " + rows);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void restoreTruthStandsWhereSomethingCanBeRestored(GameTestHelper helper) {
        var open = new Answers(Map.of("restore_truth", List.of(StateCode.OK)), Set.of());
        for (var there : Map.of(TargetKind.SELF, NONE, TargetKind.MARK, COW, TargetKind.STAND, STAND,
                TargetKind.CROSSHAIR, NONE).entrySet()) {
            helper.assertTrue(list(there.getKey(), there.getValue(), NONE, open, "restore_truth").rows().isEmpty(),
                    "Restore Truth is offered on " + there.getKey() + ", where nothing was taken away");
        }
        for (var there : Map.of(TargetKind.MARK, ERASED, TargetKind.DEAD, VESSEL).entrySet()) {
            helper.assertValueEqual(paths(list(there.getKey(), there.getValue(), NONE, open, "restore_truth")),
                    List.of("restore_truth"), "Restore Truth on " + there.getKey() + " " + there.getValue());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aRenewedPageKeepsItsTargetOrFollowsIt(GameTestHelper helper) {
        var renewed = page(TargetKind.NONE, NONE);
        var cow = new PageOps.Target(TargetKind.MARK, COW);
        helper.assertValueEqual(PageOps.renewed(renewed, cow, cow), cow, "The target of a page that was only renewed");
        helper.assertValueEqual(PageOps.renewed(renewed, new PageOps.Target(TargetKind.MARK, 77), cow), PageOps.Target.NONE,
                "A target the renewed page no longer has");
        for (var became : List.of(new PageOps.Target(TargetKind.DEAD, VESSEL), new PageOps.Target(TargetKind.CROSSHAIR, NONE))) {
            var next = page(became.kind(), became.row());
            helper.assertValueEqual(PageOps.renewed(next, cow, cow), became, "The page after its target became something else");
            var other = new PageOps.Target(TargetKind.STAND, STAND);
            helper.assertValueEqual(PageOps.renewed(next, other, cow), other, "The page once he looks at something else");
        }
        var back = page(TargetKind.MARK, COW);
        for (var over : List.of(new PageOps.Target(TargetKind.DEAD, 77), new PageOps.Target(TargetKind.MARK, 77))) {
            helper.assertValueEqual(PageOps.renewed(back, over, null), cow, "The page once the time of a form is up");
        }
        helper.assertValueEqual(PageOps.renewed(back, new PageOps.Target(TargetKind.DEAD, VESSEL), null),
                new PageOps.Target(TargetKind.DEAD, VESSEL), "The page on a form that lasts, once another one is over");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aTargetWithoutItsMarkStaysChosenAndLeavesTheList(GameTestHelper helper) {
        var marked = page();
        var cow = marked.mark(COW).orElseThrow();
        var held = new OwModel.Page(marked.nonce(), marked.expiresAt(), marked.openKind(), marked.openRow(), List.of(),
                marked.dead(), marked.crosshair(), marked.insideOwnRealm(), marked.selfName(), marked.self(), marked.ledger(),
                marked.processes(), marked.presets(), marked.armedPreset(), marked.souls(), marked.stands(), marked.registered(),
                marked.restorable(), 0, List.of(cow));
        var chosen = new PageOps.Target(TargetKind.MARK, COW);
        helper.assertTrue(held.marks().isEmpty() && PageOps.exists(held, TargetKind.MARK, COW)
                && PageOps.renewed(held, chosen, null).equals(chosen), "The page lets go of whom it stands at");
        var name = Component.literal("Someone");
        var theirs = ResourceLocation.parse("some_mod:some_stand");
        var harm = op("harm");
        for (boolean stays : List.of(true, false)) {
            var stand = new OwModel.StandRow(STAND, 11, theirs, name, name, 0, 4, true, null, List.of(), -1, stays);
            helper.assertTrue(StandOps.offers(harm, stand, index -> Optional.empty()) == stays
                    && StandOps.listed(stand) != stays, "A Stand without his mark, the page still at it: " + stays);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anEmptyHandIsNotCalledLost(GameTestHelper helper) {
        helper.assertValueEqual(PageOps.gone(TargetKind.HELD), Component.translatable("gui.rotp_twoh.page.hand.empty"),
                "What the page says of a hand with nothing in it");
        for (var kind : List.of(TargetKind.MARK, TargetKind.DEAD, TargetKind.CROSSHAIR, TargetKind.STAND)) {
            helper.assertValueEqual(PageOps.gone(kind), Component.translatable("gui.rotp_twoh.page.target.lost"),
                    "What the page says of a " + kind + " that is gone");
        }
        helper.succeed();
    }

    /**
     * The hourglass of a pinned clock, five seconds: until restored is not true of it. A process says that it goes on
     * costing however long it runs, and what happens once says nothing.
     */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aWriteThatEndsByItselfDoesNotSayItStaysUntilRestored(GameTestHelper helper) {
        var ends = quoted(100);
        var stays = quoted(0);
        var time = op("individual_time").id();
        helper.assertTrue(!StateTimes.ends(time, TargetKind.SELF, 0, -1)
                && StateTimes.ends(time, TargetKind.MARK, 0, -1)
                && StateTimes.ends(time, TargetKind.CROSSHAIR, 0, -1), "Only his own time can last until restored");
        helper.assertTrue(StateTimes.ends(TheWorldOverHeavenAddon.id("corpse_visibility"), TargetKind.SELF, 0, -1)
                && StateTimes.ends(TheWorldOverHeavenAddon.id("corpse_passive_suppression"), TargetKind.MARK, 0, -1)
                && !StateTimes.ends(TheWorldOverHeavenAddon.id("corpse_resonance_pull"), TargetKind.SELF, 0, -1),
                "Only visibility and suppression have a record deadline");
        var forbid = op("will_forbid").id();
        var limits = Map.of("stand_duration_seconds", 20.0, "player_duration_seconds", 5.0);
        helper.assertTrue(StateTimes.ends(forbid, TargetKind.MARK, 0, StateTimes.longestSeconds(forbid, "stand", false, limits))
                && StateTimes.ends(forbid, TargetKind.MARK, 0, StateTimes.longestSeconds(forbid, "attack", true, limits))
                && !StateTimes.ends(forbid, TargetKind.MARK, 0, StateTimes.longestSeconds(forbid, "attack", false, limits))
                && StateTimes.ends(forbid, TargetKind.MARK, 5, -1), "A choice, its target or an explicit hold can set the end");
        helper.assertTrue(KindLine.timed(ends) && !KindLine.timed(stays), "The server can supply a target-specific duration");
        var refused = new OwQuotes.Answer(StateCode.PROTECTED, -1, 0);
        for (var kind : OwCodes.Kind.values()) {
            boolean process = kind == OwCodes.Kind.PROCESS;
            boolean lasts = process || kind == OwCodes.Kind.STATE;
            helper.assertTrue(KindLine.shown(kind, false) == lasts && KindLine.shown(kind, true) == process,
                    "A " + kind + " of this module's own, without and with a time set");
            var line = new KindLine();
            helper.assertTrue(line.shown(kind) == process, "A " + kind + " before the server has said anything");
            line.told(true, null, () -> false);
            helper.assertTrue(line.shown(kind) == process, "A " + kind + " while its first answer is on its way");
            line.told(true, ends, () -> false);
            helper.assertTrue(line.shown(kind) == process, "A " + kind + " that ends by itself");
            line.told(true, null, () -> false);
            helper.assertTrue(line.shown(kind) == process, "The same " + kind + " while its price is asked for again");
            line.told(true, refused, () -> true);
            helper.assertTrue(line.shown(kind) == process, "The same " + kind + " just written");
            line.told(true, refused, () -> false);
            helper.assertTrue(line.shown(kind) == lasts, "A " + kind + " that is refused");
            line.told(true, ends, () -> false);
            line.told(true, stays, () -> false);
            helper.assertTrue(line.shown(kind) == lasts, "A " + kind + " that stays");
            line.told(true, null, () -> false);
            helper.assertTrue(line.shown(kind) == lasts, "The same " + kind + " while its price is asked for again");
            var asked = new KindLine();
            helper.assertValueEqual(asked.nameRoom(kind, 201), lasts ? 100 : 201,
                    "The name's room of a " + kind + " not answered yet");
            asked.told(true, ends, () -> false);
            helper.assertValueEqual(asked.nameRoom(kind, 201), process ? 100 : 201, "... that ends by itself");
            asked.told(true, null, () -> false);
            helper.assertValueEqual(asked.nameRoom(kind, 201), process ? 100 : 201, "... while its price is asked for again");
            asked.told(true, stays, () -> false);
            helper.assertValueEqual(asked.nameRoom(kind, 201), lasts ? 100 : 201, "... that stays");
            var locked = new KindLine();
            locked.told(false, null, () -> false);
            helper.assertTrue(locked.shown(kind) == lasts, "A " + kind + " the server is not asked about");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void theRowOfAWriteKeepsItsTimeHoweverLongItsName(GameTestHelper helper) {
        String name = "Pause the clock pin on a player";
        ToIntFunction<Component> letters = text -> text.getString().length();
        var record = new OwModel.StateRecord(0, 0, Component.literal(name), 0, false, 80, "", 0);
        var label = WrittenStates.label(record, 0);
        int whole = letters.applyAsInt(label);
        helper.assertTrue(label.getString().startsWith(name) && WrittenStates.fitted(label, whole, letters) == label,
                "A row with room for all of it: " + label);
        String time = label.getString().substring(name.length());
        for (int width = whole - 1; width >= time.length() + 3; width--) {
            helper.assertValueEqual(WrittenStates.fitted(label, width, letters).getString(),
                    name.substring(0, width - time.length() - 3) + "..." + time, "The row " + width + " wide");
        }
        var lasting = WrittenStates.label(new OwModel.StateRecord(0, 0, Component.literal(name), 0, false, 0, "", 0), 0);
        helper.assertTrue(WrittenStates.fitted(lasting, 5, letters) == lasting, "A row without a time: " + lasting);
        helper.succeed();
    }

    /** The server's price for a write that lasts so long; 0 for until restored. */
    private static OwQuotes.Answer quoted(long durationTicks) {
        return new OwQuotes.Answer(StateCode.OK, 15, 0, new OverwriteQuotes.Detail(null, durationTicks, 1, Map.of(), null,
                Map.of()), null, -1, null);
    }

    private static List<String> paths(PageOps.Listing listing) {
        return listing.rows().stream().map(row -> row.op().id().getPath()).toList();
    }

    private static PageOps.Listing list(TargetKind kind, int row, int chosen, PageOps.Asks asks, String... paths) {
        OwRows.clear();
        return PageOps.list(page(), Arrays.stream(paths).map(PageOpsGameTests::op).toList(), kind, row, chosen, asks);
    }

    private static OpDef op(String path) {
        var id = ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, path);
        int index = OverwriteDefinitions.current().indexOf(id);
        var definition = OverwriteDefinitions.current().operation(index);
        return new OpDef(index, id, OwCodes.parse(OwCodes.Group.class, definition.group(), OwCodes.Group.VITAL),
                OwCodes.Kind.EVENT, OwRows.targetBits(definition), null, List.of(), List.of(), definition);
    }

    private static OwModel.Page page() {
        return page(TargetKind.MARK, COW);
    }

    private static OwModel.Page page(TargetKind openKind, int openRow) {
        var name = Component.literal("Someone");
        var type = ResourceLocation.withDefaultNamespace("cow");
        var truth = OwModel.Truth.NONE;
        var cow = new OwModel.MarkRow(COW, 10, name, type, false, 4, truth, null, false, false);
        var erased = new OwModel.MarkRow(ERASED, -1, name, type, false, 0, truth, null, false, false, null, true, StateCode.OK);
        var vessel = new OwModel.RestorableRow(VESSEL, name, type, ResourceLocation.withDefaultNamespace("overworld"),
                BlockPos.ZERO, 0, StateCode.OK, null);
        var stand = new OwModel.StandRow(STAND, 11, ResourceLocation.parse("some_mod:some_stand"), name, name, 0, 4, true,
                null, List.of(), -1);
        var stone = new OwModel.CrosshairRow(OwCodes.CrosshairKind.BLOCK, name, BlockPos.ZERO, 2, 4, true, truth, null, null);
        return new OwModel.Page(new SessionNonce(1, 1), 500, openKind, openRow, List.of(cow, erased), List.of(), stone, false,
                name, truth, List.of(), List.of(), List.of(), -1, 50, List.of(stand), List.of(), List.of(vessel));
    }

    /** The answers given to an operation's selections, in their order; its option says which selection it is. */
    private static class Answers implements PageOps.Asks {
        private final Map<String, List<StateCode>> states;
        private final Set<String> off;

        Answers(Map<String, List<StateCode>> states, Set<String> off) {
            this.states = states;
            this.off = off;
        }

        @Override
        public List<OwPricing.Query> selections(OpDef op, TargetKind kind, int row) {
            var out = new ArrayList<OwPricing.Query>();
            for (int i = 0; i < states.getOrDefault(op.id().getPath(), List.of()).size(); i++) {
                out.add(new OwPricing.Query(op, kind, row, 0, i, false, -1));
            }
            return out;
        }

        @Override
        public StateCode state(OwPricing.Query query) {
            return states.get(query.op().id().getPath()).get(query.option());
        }

        @Override
        public StateCode change(OpDef form, TargetKind kind, int row) {
            return states.get(form.id().getPath()).getFirst();
        }

        @Override
        public boolean switchedOff(OpDef op) {
            return off.contains(op.id().getPath());
        }
    }
}
