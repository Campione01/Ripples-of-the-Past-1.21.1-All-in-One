package rotp.addons.twoh.client.overwrite.page;

import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

/**
 * Keeps an open Truth Page's session alive while the player only reads it (final acceptance H5-D2: the page closed by
 * itself about 30 s after opening). The server keeps a session 600 ticks past its last request with the page's nonce;
 * every {@link #EVERY} ticks the page sends the lightest such request, an empty quote ({@link OwQuotes#keepAlive}),
 * whose empty reply is dropped. Prices and targets still come from the server on every write.
 */
public final class PageKeepAlive {
    /** Ten seconds, well inside the server's 600 idle ticks. */
    static final int EVERY = 200;

    private static SessionNonce sentFor;
    private static long sentAt;

    private PageKeepAlive() {}

    /** Whether the next keep-alive is due: {@link #EVERY} ticks after the last, or at once when the clock went back. */
    static boolean due(long now, long lastSent) {
        return now - lastSent >= EVERY || now < lastSent;
    }

    /**
     * Each tick while the page or its item editor is open. A session's opening counts as its first request; a
     * keep-alive that could not go (no channel, the request limit full) is tried again next tick.
     */
    public static void tick(SessionNonce nonce, long now) {
        if (!OwModel.sameSession(sentFor, nonce)) {
            sentFor = nonce;
            sentAt = now;
            return;
        }
        if (due(now, sentAt) && OwQuotes.keepAlive(nonce)) {
            sentAt = now;
        }
    }

    /** Logging out, or the page gone for good. */
    public static void reset() {
        sentFor = null;
        sentAt = 0;
    }
}
