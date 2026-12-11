package rotp.addons.kingcrimson.epitaph.sandbox;

import java.util.Objects;

import rotp.core.api.fate.FateNode;

/**
 * A node of a running fate that names the one who foresees, put into his room at the tick it will come due. The room
 * brings it about on his phantom there as the core will on him (death, an injury, an effect), so that what he is shown is
 * what fate does to him (the owner, 2026-12-06). Only the prediction that begins ahead of a fate carries any.
 *
 * @param at   the tick of the future it comes due at: the ticks from the prediction's press, from the first
 * @param node the node of the ledger
 */
public record FatedBeat(int at, FateNode node) {
    public FatedBeat {
        Objects.requireNonNull(node, "node");
        if (at < 1) {
            throw new IllegalArgumentException("A beat comes due at a tick of the future, from the first: " + at);
        }
    }
}
