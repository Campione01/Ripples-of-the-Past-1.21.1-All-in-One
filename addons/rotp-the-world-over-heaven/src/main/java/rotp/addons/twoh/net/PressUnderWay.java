package rotp.addons.twoh.net;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

import org.jetbrains.annotations.Nullable;

/**
 * What goes with a client's own press of Reality Overwrite's key while the packet of that press is on its way out. The client
 * thread makes it, the network thread reads it as the packet is encoded, which happens twice for one packet: the connection
 * measures it before it sends it.
 */
public final class PressUnderWay {
    private final AtomicReference<TouchPress> press = new AtomicReference<>();

    /**
     * @param packetGone runs a task once the packet of this press is encoded for good. From then on no packet says the press
     *                   again, not even one for which this client held the key back itself and made nothing
     */
    public void made(TouchPress made, Executor packetGone) {
        press.set(made);
        packetGone.execute(() -> press.compareAndSet(made, null));
    }

    /** The connection is gone, and with it the packet. */
    public void forget() {
        press.set(null);
    }

    /** Null when nothing is under way. Reading changes nothing. */
    @Nullable
    public TouchPress read() {
        return press.get();
    }
}
