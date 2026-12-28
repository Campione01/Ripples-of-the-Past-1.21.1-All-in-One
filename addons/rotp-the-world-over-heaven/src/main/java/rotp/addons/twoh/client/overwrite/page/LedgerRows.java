package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.function.UnaryOperator;

import net.minecraft.network.chat.Component;
import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.LedgerEntry;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;

/**
 * My Overwrites as the search shows them, made anew only for another ledger, catalogue or text.
 *
 * @param ids   every write of his, also those the search hides: one that is not among them has ended
 * @param shown the writes found, in the ledger's order
 */
record LedgerRows(List<LedgerEntry> ledger, Defs defs, String typed, List<Long> ids, List<LedgerEntry> shown) {

    /**
     * Pure. A write is found by its name, its target, its place, or its operation's id.
     *
     * @param modName a mod's name by its namespace
     */
    static LedgerRows of(List<LedgerEntry> ledger, Defs defs, String typed, UnaryOperator<String> modName) {
        SearchQuery query = SearchQuery.parse(typed);
        return new LedgerRows(ledger, defs, typed, ledger.stream().map(LedgerEntry::id).toList(), query.isEmpty() ? ledger
                : ledger.stream().filter(write -> found(write, defs, query, modName)).toList());
    }

    boolean isFor(List<LedgerEntry> ledger, Defs defs, String typed) {
        return this.ledger == ledger && this.defs == defs && this.typed.equals(typed);
    }

    /** The write's name and its target. */
    static Component what(LedgerEntry write, Defs defs) {
        return Component.translatable("gui.rotp_twoh.page.ledger.at",
                defs.op(write.opIndex()).map(OpDef::name).orElse(Component.literal("?")), write.target());
    }

    /** Its place, and that it waits to be undone there; empty for one on himself. */
    static Component where(LedgerEntry write) {
        return write.where() == null ? Component.empty() : write.waiting()
                ? Component.translatable("gui.rotp_twoh.page.ledger.waiting", write.where()) : write.where();
    }

    private static boolean found(LedgerEntry write, Defs defs, SearchQuery query, UnaryOperator<String> modName) {
        String id = defs.op(write.opIndex()).map(op -> op.id().toString()).orElse("");
        String mod = defs.op(write.opIndex()).map(op -> modName.apply(op.id().getNamespace())).orElse("");
        return query.matches(what(write, defs).getString(), id, mod) || query.matches(where(write).getString(), id, mod);
    }
}
