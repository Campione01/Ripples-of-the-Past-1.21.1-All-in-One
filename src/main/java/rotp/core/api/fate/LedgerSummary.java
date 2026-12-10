package rotp.core.api.fate;

/**
 * How far a ledger session has come.
 *
 * @param nodes   the nodes of its ledger
 * @param applied nodes that came due and were brought about
 * @param voided  nodes that did not or will not happen: their subject was not there, died earlier, was exempt, or the
 *                session was ended; also a death that an answer avoided ({@code FateDamageSource#avoid}) and the injuries and
 *                effects of its hit ({@code FateKinds#HIT}), an effect that a rule turned down (he does not carry it at the
 *                recorded strength afterwards) and a removal that was cancelled
 * @param waiting nodes that are due and wait for their subject: he is offline, or frozen in a time stop
 * @param pending nodes whose moment has not come yet
 * @param shown   phantoms sent to the ones who remember
 */
public record LedgerSummary(int nodes, int applied, int voided, int waiting, int pending, int shown) {}
