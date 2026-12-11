package rotp.addons.twoh.realm;

/** Marks the short window when a dimension transfer can enqueue many chunk saves. */
public interface RealmChunkUnloadBudget {
    void twoh$spreadTransferUnloads();
}
