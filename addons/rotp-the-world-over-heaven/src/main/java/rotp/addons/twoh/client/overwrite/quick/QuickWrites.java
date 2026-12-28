package rotp.addons.twoh.client.overwrite.quick;

import java.util.List;

import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.overwrite.taken.TakenHitClient;
import rotp.addons.twoh.client.overwrite.taken.TakenHitSource;
import rotp.addons.twoh.net.SlotPricesPayload;

/** His quick writes on this client: the one row that the strip and the second ring of the skill wheel both show. */
public final class QuickWrites {
    private static final SlotPrices PRICES = new SlotPrices();
    private static QuickRow row = new QuickRow(List.of());

    private QuickWrites() {}

    /**
     * Where they come from in the game, in the order they stand in the row.
     *
     * @param press does for them what the key of Reality Overwrite does
     */
    public static List<QuickSource> sources(QuickLink press) {
        return List.of(new TakenHitSource(TakenHitClient.entry()), new RewriteSource(press, AimedNames::rewrite),
                new SlotsSource(PRICES, press, AimedNames::name, TwohClientState::souls), new HeldShotsSource());
    }

    /** The server's answer to {@link QuickLink#ask}; one that comes too late is dropped. Client thread. */
    public static void answered(SlotPricesPayload answer) {
        PRICES.accept(answer.number(), answer.prices());
    }

    /** Says where they come from; once, as the client starts. Client thread. */
    public static void from(List<QuickSource> sources) {
        row = new QuickRow(sources);
    }

    /** Client thread. */
    public static QuickRow row() {
        return row;
    }
}
