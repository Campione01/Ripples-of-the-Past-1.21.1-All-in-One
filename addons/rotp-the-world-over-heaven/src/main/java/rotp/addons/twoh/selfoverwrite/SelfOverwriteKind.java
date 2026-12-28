package rotp.addons.twoh.selfoverwrite;

/** How an overwrite of oneself is shown. */
public enum SelfOverwriteKind {
    /** The user in their own shape: a hand laid on the chest. */
    CHEST,
    /** The user already is something else: The World Over Heaven strikes them. */
    BLOW,
    /**
     * Neither can be shown (the Stand is steered from afar, or its fist would pass over a user as low as this,
     * {@link SelfOverwritePlacement#reaches}): only the light at the chest.
     */
    LIGHT
}
