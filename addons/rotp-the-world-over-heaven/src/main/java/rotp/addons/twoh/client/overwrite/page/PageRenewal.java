package rotp.addons.twoh.client.overwrite.page;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

/**
 * Final acceptance H5-D2, part 2: the server keeps a page session at most 6000 ticks after it opened it and takes a
 * renewal only in its last 600; an open page asks for one from 5400 ticks on, again every {@link #RESEND} ticks until
 * the new session's snapshot comes, so the page never closes under a player who is reading it. The server opened a
 * session {@link #IDLE} ticks before the expiry its snapshot carries.
 */
public final class PageRenewal {
    /** The server's idle window: a snapshot's expiry is its opening plus this. */
    static final int IDLE = 600;
    /** The server's cap less its renewal window: 6000 - 600. */
    static final int ASK_AFTER = 5_400;
    static final int RESEND = 100;

    /** What sends a renewal request; false when it could not go (no channel, the request limit full). */
    public interface Sender {
        boolean renew(SessionNonce nonce);
    }

    @Nullable
    private static Sender sender;
    @Nullable
    private static SessionNonce session;
    private static long openedAt;
    private static long askedAt = Long.MIN_VALUE;

    private PageRenewal() {}

    /**
     * A page snapshot, a first opening or a renewal: the session to renew next and when the server opened it. A
     * snapshot of the session already known keeps its opening: its expiry has moved on with the page's requests.
     */
    public static void opened(SessionNonce nonce, long expiresAt) {
        if (session != null && OwModel.sameSession(session, nonce)) {
            openedAt = Math.min(openedAt, expiresAt - IDLE);
            return;
        }
        session = nonce;
        openedAt = expiresAt - IDLE;
        askedAt = Long.MIN_VALUE;
    }

    /** Whether to ask now: inside the server's renewal window, and the last ask is a resend's time ago. */
    static boolean due(long now, long openedAt, long askedAt) {
        if (now - openedAt < ASK_AFTER) {
            return false;
        }
        return askedAt == Long.MIN_VALUE || now - askedAt >= RESEND || now < askedAt;
    }

    /** The payload side's sender. */
    public static void install(@Nullable Sender installed) {
        sender = installed;
    }

    /** Each tick while the page or its item editor is open on {@code nonce}. */
    public static void tick(SessionNonce nonce, long now) {
        if (sender != null) {
            tick(nonce, now, sender);
        }
    }

    static void tick(SessionNonce nonce, long now, Sender sender) {
        if (session == null || !OwModel.sameSession(session, nonce)) {
            return;
        }
        if (due(now, openedAt, askedAt) && sender.renew(nonce)) {
            askedAt = now;
        }
    }

    public static void reset() {
        session = null;
        openedAt = 0;
        askedAt = Long.MIN_VALUE;
    }
}
