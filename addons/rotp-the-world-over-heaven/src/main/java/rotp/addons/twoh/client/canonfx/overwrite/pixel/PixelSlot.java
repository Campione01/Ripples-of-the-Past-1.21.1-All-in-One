package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.concurrent.atomic.AtomicReference;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Something that is seen in cells and painted anew every few ticks, as a hand drawn film: what the worker paints next and
 * what is shown meanwhile, one or more pictures each, and their places on the sheet. All but the painting is the render
 * thread's.
 */
final class PixelSlot extends PixelWorker.Job {
    /** The cosine of three degrees, and a share of the distance: as long as it is seen so nearly alike no cell would change. */
    private static final float AS_IT_WAS = 0.9986F;
    private static final float AS_FAR_AS_IT_WAS = 0.08F;
    private static final long MILLIS_A_TICK = 50L;

    /** Fills the pictures, from numbers alone; on the worker thread. */
    interface Painting {
        void paint(PixelPainter painter, PixelPicture[] into);
    }

    final PixelSheet.Place[] places;
    private PixelPicture[] shown;
    private PixelPicture[] next;
    /** The newest order, until the worker takes it. */
    private final AtomicReference<Painting> order = new AtomicReference<>();
    @Nullable private PixelWorker worker;
    /** The frame that was last asked for, and when the count of frames began: a new event begins it anew. */
    private long asked = Long.MIN_VALUE;
    private double begun;
    /** The time of that frame, and what {@code now} was when it was asked for. */
    private double askedAt;
    private double askedNow = Double.NaN;
    private double dueNow;
    /** From where and when it was last painted, for {@link #again}. */
    private final Vector3f seenAt = new Vector3f(Float.NaN);
    private final Vector3f seenForward = new Vector3f(Float.NaN);
    private long seenMillis;
    private long event;
    private boolean ready;
    /** What is being painted is of something that is over. */
    private boolean stale;

    /** Both arrays are the slot's own and alike in size, one picture for each place. */
    PixelSlot(PixelSheet.Place[] places, PixelPicture[] shown, PixelPicture[] next) {
        this.places = places;
        this.shown = shown;
        this.next = next;
    }

    @Override
    void paint(PixelPainter painter) {
        // an order that has come meanwhile overtakes the one before it
        for (Painting painting = order.getAndSet(null); painting != null; painting = order.getAndSet(null)) {
            painting.paint(painter, next);
        }
    }

    /** What has been painted since is shown from now on; false when there is nothing new. */
    boolean receive(PixelSheet sheet) {
        if (!takePainted()) {
            return false;
        }
        if (order.get() != null) {
            // it came just as the worker had done with the one before
            worker.hand(this);
            return false;
        }
        if (stale) {
            stale = false;
            return false;
        }
        PixelPicture[] before = shown;
        shown = next;
        next = before;
        ready = true;
        for (int i = 0; i < places.length; i++) {
            if (shown[i].rects > 0) {
                sheet.upload(places[i], shown[i]);
            }
        }
        return true;
    }

    /** What is shown and what is on its way belong to something that is over: neither is laid any more. */
    void forget() {
        order.set(null);
        stale = busy();
        ready = false;
        asked = Long.MIN_VALUE;
    }

    /**
     * Whether a new frame is due, and at which time it stands.
     *
     * @param now   in ticks
     * @param ticks how long a frame lasts
     * @param event the number of what has just begun, for that is shown at once: it overtakes what is still being painted
     * @return the frame's time, never later than {@code now}; NaN when none is due or the last is still being painted
     */
    double due(double now, int ticks, long event) {
        dueNow = now;
        if (asked == Long.MIN_VALUE || event != this.event || now < begun) {
            this.event = event;
            begun = now;
            asked = -1L;
            return begun;
        }
        long frame = (long) Math.floor((now - begun) / ticks);
        // while the level's time stands there is no other frame, not even if they last longer or shorter now
        return frame == asked || now == askedNow || busy() ? Double.NaN : begun + (double) frame * ticks;
    }

    /**
     * Where the level's time stands no frame is due any more, but the watcher may walk round: then the last one is painted once
     * more as it is seen from there. As often as frames would be due, by real time. To be asked after {@link #due}.
     *
     * @param at      what the picture is of, camera-relative; {@code forward}: the unit direction the camera looks in
     * @param millis  a clock that never stands
     * @return the last frame's time; NaN while it is seen as it was painted, or it is too soon
     */
    double again(Vector3f at, Vector3f forward, int ticks, long millis) {
        boolean asItWas = at.angleCos(seenAt) >= AS_IT_WAS && forward.dot(seenForward) >= AS_IT_WAS
                && Math.abs(at.length() / seenAt.length() - 1.0F) < AS_FAR_AS_IT_WAS;
        // while time runs the next frame is about to come, and would find the thread at work
        boolean stands = dueNow == askedNow;
        return asked == Long.MIN_VALUE || !stands || busy() || asItWas || millis - seenMillis < ticks * MILLIS_A_TICK ? Double.NaN : askedAt;
    }

    /** With every order of a picture that is another one from another side; the parameters are {@link #again}'s. */
    void seen(Vector3f at, Vector3f forward, long millis) {
        seenAt.set(at);
        seenForward.set(forward);
        seenMillis = millis;
    }

    /** What was ordered lacks something that is not known yet: it is to be painted again as soon as may be. */
    void seenInPart(long millis) {
        seenAt.set(Float.NaN);
        seenMillis = millis;
    }

    /** @param at what {@link #due} or {@link #again} gave, {@code ticks} the same as there */
    void ask(PixelWorker worker, double at, int ticks, Painting painting) {
        asked = Math.round((at - begun) / ticks);
        askedAt = at;
        askedNow = dueNow;
        this.worker = worker;
        stale = false;
        order.set(painting);
        if (!busy()) {
            worker.hand(this);
        }
    }

    /** The picture that lies on the sheet, or will; {@link #picture} is what may be laid of it. */
    PixelPicture shown(int i) {
        return shown[i];
    }

    /** Whether a frame has been painted, be it an empty one. */
    boolean ready() {
        return ready;
    }

    /** The picture to be laid, or null while there is none or it is empty. */
    @Nullable
    PixelPicture picture(int i) {
        return ready && shown[i].rects > 0 ? shown[i] : null;
    }
}
