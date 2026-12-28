package rotp.addons.twoh.client.overwrite.taken;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.taken.TakenHitEntry.Facts;
import rotp.addons.twoh.client.overwrite.taken.TakenHitEntry.Offer;
import rotp.addons.twoh.overwrite.taken.HitKind;
import rotp.addons.twoh.overwrite.taken.TakenHitView;

/** The hit just taken as an entry of the wheel and the strip: the facts it gives, and which blow letting go on it writes. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TakenHitEntryGameTests {
    private static final String BATCH = "twoh_hit_taken_entry";

    @Nullable private Offer offer;
    private final List<Integer> pressed = new ArrayList<>();
    private final TakenHitEntry entry = new TakenHitEntry(() -> offer, pressed::add);

    private TakenHitEntryGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void takenEntryGivesTheFactsAndLettingGoAsksForThatBlow(GameTestHelper helper) {
        var view = new TakenHitEntryGameTests();
        var entry = view.entry;
        helper.assertTrue(!entry.look() && entry.facts() == null && !entry.letGo(), "There is an entry without a blow");

        view.offer = offer(7, HitKind.SHOT, Component.literal("Skeleton").withStyle(ChatFormatting.RED), Component.literal("Arrow"), 30, 20,
                19);
        helper.assertTrue(entry.look(), "No entry for a blow that waits");
        helper.assertValueEqual(entry.facts(), new Facts(HitKind.SHOT, "Skeleton", "Arrow", 30, 20, 20, 0.25F, false, false),
                "Facts with one soul too few");

        view.offer = offer(8, HitKind.SHOT, null, HitKind.SHOT.words(), 7.5F, 7.5F, 20);
        helper.assertTrue(entry.look(), "The newer blow does not wait");
        helper.assertValueEqual(entry.facts(), new Facts(HitKind.SHOT, null, null, 7.5F, 7.5F, 20, 0.25F, true, true),
                "Facts of a shot that nobody and nothing names");
        helper.assertTrue(entry.letGo() && !entry.letGo() && view.pressed.equals(List.of(8)), "Letting go asked for " + view.pressed);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitIsAQuickWriteUntilItsTimeIsOver(GameTestHelper helper) {
        var view = new TakenHitEntryGameTests();
        var source = new TakenHitSource(view.entry);
        helper.assertTrue(source.entries().isEmpty(), "There is a quick write without a blow");

        var who = Component.literal("Skeleton");
        view.says(helper, source, offer(1, HitKind.ARROW, who, Component.literal("Arrow"), 6, 6, 20), "arrow.by", "Skeleton");
        view.says(helper, source, offer(2, HitKind.ARROW, null, Component.literal("Arrow"), 6, 6, 20), "arrow");
        view.says(helper, source, offer(3, HitKind.STAND, who, Component.literal("Barrage"), 6, 6, 20), "stand");
        view.says(helper, source, offer(4, HitKind.EFFECT, null, Component.literal("Poison"), 6, 6, 20), "other");
        view.says(helper, source, offer(5, HitKind.BLOW, who, Component.literal("Fist"), 35, 35, 19), "blow.by", "Skeleton");
        helper.assertTrue(source.entries() == source.entries() && source.entries().getFirst().left() == 0.25F
                && source.start() == null, "The entry of a blow that waits, which nobody has chosen: " + source.entries());
        helper.assertValueEqual(source.offer("hit").state(), LineOffer.State.SHORT, "Offer with one soul too few");

        view.offer = offer(6, HitKind.FALL, null, HitKind.FALL.words(), 6, 6, 20);
        source.entries();
        helper.assertTrue(source.offer("hit").ready() && source.offer("hit").souls() == 20, "Offer: " + source.offer("hit"));
        helper.assertTrue(source.cast("hit").taken() && view.pressed.equals(List.of(6)), "Letting go asked for " + view.pressed);
        view.offer = null;
        helper.assertTrue(source.entries().isEmpty() && !source.offer("hit").ready() && !source.cast("hit").taken()
                && view.pressed.size() == 1, "A blow that is over can still be written");
        helper.succeed();
    }

    private void says(GameTestHelper helper, TakenHitSource source, Offer now, String key, Object... names) {
        offer = now;
        helper.assertValueEqual(source.entries().getFirst().says(), Component.translatable("rotp_twoh.quick.hit." + key, names),
                "What it says of " + now.hit());
    }

    /** A quarter of its time is left, and its price is 20 souls. */
    private static Offer offer(int id, HitKind kind, @Nullable Component who, Component what, float taken, float back, long souls) {
        var hit = new TakenHitView(id, 1, taken, back, 20, 50, 200, false, kind, Optional.ofNullable(who), what);
        return new Offer(hit, hit.ticksLeft(), souls, true);
    }
}
