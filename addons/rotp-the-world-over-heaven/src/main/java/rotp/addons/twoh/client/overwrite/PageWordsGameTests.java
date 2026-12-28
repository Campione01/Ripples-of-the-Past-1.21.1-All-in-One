package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.morph.ui.MorphRowText;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.page.BlockShapes;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Rules;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits.Bounds;

/** The page says what is so, by its name. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PageWordsGameTests {
    private static final ResourceLocation FLIGHT = ResourceLocation.parse("neoforge:creative_flight");

    private PageWordsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void flightHasARowOfItsOwn(GameTestHelper helper) {
        List<OpDef> ops = catalogue();
        OpDef flight = AttrUi.find(ops, AttrUi.FLIGHT);
        OpDef toggle = AttrUi.find(ops, AttrUi.TOGGLE);
        OpDef value = AttrUi.find(ops, AttrUi.SET);
        helper.assertTrue(flight != null, "Flight is written only behind the on/off attributes");
        helper.assertTrue(AttrUi.attribute(flight) && AttrUi.toggle(flight) && FLIGHT.equals(AttrUi.attributeAt(flight, 0))
                && flight.options().size() == 1 && AttrUi.listed(flight, ops), "The flight row does not switch flight");
        helper.assertTrue(AttrUi.opFor(ops, value, FLIGHT) == flight, "Flight in the attribute list leads elsewhere");
        OpDef alone = offering(toggle, List.of(FLIGHT.toString()));
        helper.assertFalse(AttrUi.listed(alone, List.of(flight, alone, value)),
                "The on/off row has nothing left when flight has its own");
        OpDef more = offering(toggle, List.of("some_mod:elytra_flight", FLIGHT.toString()));
        helper.assertTrue(AttrUi.listed(more, List.of(flight, more, value)), "Another switch lost its row");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPercentGoesByWholeNumbers(GameTestHelper helper) {
        var speed = ResourceLocation.parse("minecraft:generic.movement_speed");
        OpDef percent = offering(AttrUi.find(catalogue(), AttrUi.PERCENT), List.of(speed.toString()));
        var range = AttrUi.range(percent, 0, bounded(speed, -96.15, 212.5));
        helper.assertTrue(range != null && range.min() == -96 && range.max() == 212.5 && range.step() == 1
                && range.initial() == Math.rint(range.initial()), "The steps from the least: " + range);
        var narrow = AttrUi.range(percent, 0, bounded(speed, -0.75, -0.25));
        helper.assertTrue(narrow != null && narrow.min() == -0.25 && narrow.max() == -0.25,
                "No whole number is allowed, and the most stays: " + narrow);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aSlotNamesTheAreaItIsWrittenOver(GameTestHelper helper) {
        var harden = new OpDef(1, TheWorldOverHeavenAddon.id("block_harden"), Group.BLOCK, Kind.STATE, OwModel.T_BLOCK, null,
                List.of(), List.of("single", "vein", "cube1"));
        var area = new Preset(0, harden.index(), 0, -1, null, null, null, 0, 2);
        helper.assertValueEqual(QuickSlots.choice(harden, area), BlockShapes.label("cube1"), "The area a slot is written over");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aLivingRowTakesASlotByItsRealName(GameTestHelper helper) {
        OpDef slots = AttrUi.find(catalogue(), AttrUi.SLOTS);
        helper.assertTrue(slots != null, "This server has no slots to write");
        int row = 41;
        int[] asked = {0};
        try {
            AttrCatalogue.reset();
            OwRows.put(TargetKind.MARK, row, new Facts(Target.PLAYER));
            helper.assertTrue(OwRows.fits(slots, TargetKind.MARK, row), "A player is not offered the slots");
            AttrCatalogue.install((nonce, requestId, kind, of) -> {
                asked[0] = requestId;
                return true;
            });
            AttrCatalogue.of(new SessionNonce(1, 2), TargetKind.MARK, row, 0);
            AttrCatalogue.accept(asked[0], new AttrCatalogue.View(List.of(), List.of("belt", "ring"), List.of(), 0, 0, true, false));
            var onTheBelt = OverwriteAvailability.stateKey(slots.id(), slots.source().handler(), "belt");
            OwRows.put(TargetKind.MARK, row, new Facts(Target.PLAYER, false, false, true, Code.OK, true, false,
                    Set.of(onTheBelt), Set.of()));
            helper.assertValueEqual(OwRows.check(slots.source(), Rules.DEFAULT, TargetKind.MARK, row, 1, 0), Code.OK,
                    "The slot written already, on a target that takes no further write");
            helper.assertValueEqual(OwRows.check(slots.source(), Rules.DEFAULT, TargetKind.MARK, row, 1, 1), Code.LIMIT_REACHED,
                    "Another slot of that target");
        } finally {
            OwRows.remove(TargetKind.MARK, row);
            AttrCatalogue.install((nonce, requestId, kind, of) -> false);
            AttrCatalogue.reset();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void whatHasNoNameIsWrittenInWords(GameTestHelper helper) {
        var op = new OpDef(0, ResourceLocation.parse("some_pack:blood_count"), Group.VITAL, Kind.EVENT, OwModel.T_SELF,
                null, List.of());
        helper.assertValueEqual(op.name().getString(), "Blood Count", "An operation no language names");
        helper.assertValueEqual(AttrText.name(ResourceLocation.parse("some_mod:generic.wing_span")).getString(), "Wing Span",
                "An attribute this client does not know");
        helper.assertValueEqual(AttrText.slotName("war_belt").getString(), "War Belt", "A slot kind no language names");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aFormWithoutANameIsWrittenInWords(GameTestHelper helper) {
        helper.assertValueEqual(MorphRowText.name(ResourceLocation.parse("some_pack:shadow_dive"), null).getString(),
                "Shadow Dive", "An ability of a form no language names");
        var title = (TranslatableContents) MorphRowText.title(ResourceLocation.parse("some_mod:night_crawler")).getContents();
        helper.assertValueEqual(((Component) title.getArgs()[0]).getString(), "Night Crawler", "A species no language names");
        helper.succeed();
    }

    /** The attribute operations as the client builds them from the server's catalogue. */
    private static List<OpDef> catalogue() {
        List<OpDef> out = new ArrayList<>();
        for (var definition : OverwriteDefinitions.current().operations()) {
            if ("attributes".equals(definition.group())) {
                out.add(new OpDef(out.size(), definition.id(), Group.ATTRIBUTES, Kind.STATE, OwRows.targetBits(definition),
                        null, definition.options().stream().map(PageWordsGameTests::option).toList(), List.of(),
                        definition));
            }
        }
        return out;
    }

    /** A target with one attribute, which may be written within these percentages. */
    private static AttrCatalogue.View bounded(ResourceLocation attribute, double min, double max) {
        return new AttrCatalogue.View(List.of(new AttributeRow(attribute, false, false, 1, new Bounds(min, max), null)),
                List.of(), List.of(), 0, 0, true, false);
    }

    private static OpDef offering(OpDef from, List<String> options) {
        return new OpDef(from.index(), from.id(), from.group(), from.kind(), from.targets(), from.magnitude(),
                options.stream().map(PageWordsGameTests::option).toList(), List.of(), from.source());
    }

    private static OwModel.Option option(String id) {
        return new OwModel.Option(id, Component.literal(id));
    }
}
