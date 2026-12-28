package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

/** The item editor's total is the server's price for exactly the changes ticked now. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemEditQuoteGameTests {
    private static final SessionNonce NONCE = new SessionNonce(21, 22);
    private static final int CHIEF = 3, REFUSED = 9;

    private ItemEditQuoteGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anotherTickIsAnotherPriceAndARefusalNamesItsChange(GameTestHelper helper) {
        var one = OwQuotes.Key.itemEdit(TargetKind.HELD, 0, CHIEF, edit(true, false), false);
        var both = OwQuotes.Key.itemEdit(TargetKind.HELD, 0, CHIEF, edit(true, true), false);
        List<Integer> asked = new ArrayList<>();
        try {
            OwRequests.reset();
            OwRequests.installClock(() -> 0L);
            OwQuotes.install(new OwQuotes.Wire() {
                @Override
                public boolean ready() {
                    return true;
                }

                @Override
                public List<?> send(SessionNonce session, int requestId, List<OwQuotes.Key> keys) {
                    asked.add(requestId);
                    return keys.stream().map(ItemEditQuoteGameTests::wire).toList();
                }
            });
            OwQuotes.quotable(key -> key.target() == TargetKind.HELD);
            OwQuotes.session(NONCE);
            OwQuotes.answer(NONCE, one, 0);
            OwQuotes.pump(0);
            reply(asked, new OverwriteQuotes.Quote(wire(one), Code.OK, 30), StateCode.OK);
            var priced = OwQuotes.answer(NONCE, one, 0);
            helper.assertTrue(priced != null && priced.priced() && priced.souls() == 30, "The price asked for was lost");
            helper.assertTrue(OwQuotes.answer(NONCE, both, 0) == null, "Another tick was shown at the old total");
            OwQuotes.pump(0);
            reply(asked, new OverwriteQuotes.Quote(wire(both), Code.CORPSE_PART_REQUIRED, -1, REFUSED),
                    StateCode.CORPSE_THRESHOLD);
            var refused = OwQuotes.answer(NONCE, both, 0);
            helper.assertTrue(refused != null && !refused.priced() && refused.refusedOp() == REFUSED,
                    "The refusal does not say which change it is about: " + refused);
        } finally {
            OwRequests.reset();
            OwRequests.installClock(null);
            OwQuotes.install(null);
            OwQuotes.quotable(key -> key.target() == TargetKind.STAND);
        }
        helper.succeed();
    }

    private static void reply(List<Integer> asked, OverwriteQuotes.Quote quote, StateCode state) {
        OwQuotes.accept(new OverwriteQuotes.Reply(NONCE, asked.getLast(), List.of(quote)), List.of(state), 0);
    }

    private static OwRequests.ItemEdit edit(boolean unbreakable, boolean neverConsumed) {
        return new OwRequests.ItemEdit("HELD", List.of(), 0, false, false, 0, unbreakable, neverConsumed);
    }

    private static OverwriteQuotes.Selection wire(OwQuotes.Key key) {
        var edit = key.edit();
        var effects = List.of(new OverwriteWire.EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 1));
        return new OverwriteQuotes.Selection(new OverwriteWire.TargetRef(OverwriteWire.TargetKind.HELD_MAIN, -1),
                new OverwriteWire.Operation(key.opIndex(), OverwriteWire.TargetMode.HELD_MAIN, 0, -1, -1, false, null, -1),
                new OverwriteWire.ItemEdit(edit.mode(), effects, edit.ticks(), edit.permanent(), edit.removeGrant(),
                        edit.extraDurability(), edit.unbreakable(), edit.neverConsumed()));
    }
}
