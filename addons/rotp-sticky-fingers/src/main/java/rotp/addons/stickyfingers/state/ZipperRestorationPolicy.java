package rotp.addons.stickyfingers.state;

public final class ZipperRestorationPolicy {
    public enum ObservedState {
        OWNED_ZIPPER,
        ORIGINAL_SNAPSHOT,
        FOREIGN_BLOCK
    }

    public enum Decision {
        RESTORE_SNAPSHOT,
        FINALIZE_WITHOUT_OVERWRITE
    }

    private ZipperRestorationPolicy() {}

    public static boolean canAttempt(
            boolean pendingRestore, boolean chunkLoaded) {
        return pendingRestore && chunkLoaded;
    }

    public static Decision decideLoaded(
            ObservedState observedState) {
        return switch (observedState) {
            case OWNED_ZIPPER -> Decision.RESTORE_SNAPSHOT;
            // A block that is back already, by a rewind or in an older
            // save, keeps what is in it now.
            case ORIGINAL_SNAPSHOT, FOREIGN_BLOCK ->
                    Decision.FINALIZE_WITHOUT_OVERWRITE;
        };
    }
}
