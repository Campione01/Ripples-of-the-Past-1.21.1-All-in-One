package rotp.addons.d4c.mummy;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

import javax.annotation.Nullable;

/**
 * The dried copies of the textures vessels are drawn with, one per texture and stage, made on first use: the texels
 * are read on the render thread, dried on the worker and uploaded on the render thread, the draw taking the stage's
 * tint until then. A texture replaced under its id (a skin that finished downloading) is dried again while the old
 * copy is still drawn. Copies go only in {@link #tick} and {@link #clear}, between frames, so no draw already batched
 * loses its texture: those unused for {@link #IDLE_TICKS} (nothing is held once no vessel is drawn) and the least
 * recently used beyond {@link #CAPACITY}. A texture that cannot be read or is larger than {@link #MAX_SIZE} keeps the
 * tint until it is released. Render thread only, but for the worker's drying; no client classes, so the GameTest
 * server tests it with a recording backend.
 */
public final class D4CMummyTextureCache<T> {
    public static final int CAPACITY = 256;
    public static final int IDLE_TICKS = 600;
    public static final int RETRY_TICKS = 20;
    public static final int MAX_SIZE = 1024;

    /** Texels of a texture; argb may be null when the texture is too large to read. */
    public record Image(int width, int height, @Nullable int[] argb) {}

    public interface Backend<T> {
        /** The texture registered under the id now, compared by identity; null while there is none. */
        @Nullable
        Object identity(String id);

        /** Its texels, or null while it is not uploaded yet (asked again later); throws when it cannot be read. */
        @Nullable
        Image read(String id) throws Exception;

        /** Registers the dried texels under the id, in place of a copy registered there before. */
        T upload(String driedId, Image image);

        void release(String driedId, T texture);
    }

    public enum State {
        WAITING,
        DRYING,
        READY,
        FAILED
    }

    private final Backend<T> backend;
    private final Executor worker;
    private final Map<String, Entry<T>> entries = new LinkedHashMap<>(64, 0.75F, true);
    private final Queue<Dried<T>> finished = new ConcurrentLinkedQueue<>();

    public D4CMummyTextureCache(Backend<T> backend, Executor worker) {
        this.backend = backend;
        this.worker = worker;
    }

    /** The id of the dried copy of a texture at a stage once there is one, else null (draw with the tint). */
    @Nullable
    public String get(String namespace, String path, int stage, long now) {
        drain();
        int s = D4CMummyLook.clamp(stage);
        if (s == 0) {
            return null;
        }
        String id = namespace + ":" + path;
        String key = s + "|" + id;
        Object identity = backend.identity(id);
        Entry<T> entry = entries.get(key);
        if (entry == null) {
            entry = new Entry<>(id, D4CMummyRouting.DRIED_NAMESPACE + ":" + D4CMummyRouting.driedPath(s, namespace, path),
                    s);
            entries.put(key, entry);
        }
        else if (identity != null && entry.identity != null && entry.identity != identity
                && entry.state != State.DRYING) {
            entry.state = State.WAITING;
            entry.retryAt = Long.MIN_VALUE;
        }
        entry.lastUsed = now;
        if (entry.state == State.WAITING && now >= entry.retryAt) {
            start(entry, identity, now);
            drain();
        }
        return entry.texture != null ? entry.driedId : null;
    }

    /** Uploads what the worker dried and releases the copies left unused or beyond capacity. */
    public void tick(long now) {
        drain();
        List<Entry<T>> gone = new ArrayList<>();
        Iterator<Map.Entry<String, Entry<T>>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry<T> entry = it.next().getValue();
            if (now - entry.lastUsed >= IDLE_TICKS || entries.size() > CAPACITY) {
                it.remove();
                gone.add(entry);
            }
        }
        gone.forEach(this::release);
    }

    /** Releases every copy (resource reload, leaving the world). */
    public void clear() {
        List<Entry<T>> all = new ArrayList<>(entries.values());
        entries.clear();
        finished.clear();
        all.forEach(this::release);
    }

    public int size() {
        return entries.size();
    }

    @Nullable
    public State state(String namespace, String path, int stage) {
        Entry<T> entry = entries.get(D4CMummyLook.clamp(stage) + "|" + namespace + ":" + path);
        return entry == null ? null : entry.state;
    }

    private void start(Entry<T> entry, @Nullable Object identity, long now) {
        Image image;
        try {
            image = identity == null ? null : backend.read(entry.sourceId);
        }
        catch (Exception unreadable) {
            entry.state = State.FAILED;
            return;
        }
        if (image == null) {
            entry.retryAt = now + RETRY_TICKS;
            return;
        }
        entry.identity = identity;
        if (image.width() <= 0 || image.height() <= 0 || image.width() > MAX_SIZE || image.height() > MAX_SIZE
                || image.argb() == null || image.argb().length != image.width() * image.height()) {
            entry.state = State.FAILED;
            return;
        }
        entry.state = State.DRYING;
        int stage = entry.stage;
        worker.execute(() -> {
            int[] dried;
            try {
                dried = D4CMummyLook.dry(image.argb(), image.width(), image.height(), stage);
            }
            catch (RuntimeException failed) {
                dried = null;
            }
            finished.add(new Dried<>(entry, dried == null ? null : new Image(image.width(), image.height(), dried)));
        });
    }

    private void drain() {
        for (Dried<T> done; (done = finished.poll()) != null; ) {
            Entry<T> entry = done.entry;
            if (entry.state != State.DRYING) {
                continue;
            }
            if (done.image == null) {
                entry.state = State.FAILED;
                continue;
            }
            try {
                entry.texture = backend.upload(entry.driedId, done.image);
                entry.state = State.READY;
            }
            catch (RuntimeException failed) {
                entry.state = State.FAILED;
            }
        }
    }

    private void release(Entry<T> entry) {
        entry.state = State.FAILED;
        if (entry.texture != null) {
            T texture = entry.texture;
            entry.texture = null;
            backend.release(entry.driedId, texture);
        }
    }

    private static final class Entry<T> {
        final String sourceId;
        final String driedId;
        final int stage;
        State state = State.WAITING;
        @Nullable Object identity;
        @Nullable T texture;
        long lastUsed;
        long retryAt = Long.MIN_VALUE;

        Entry(String sourceId, String driedId, int stage) {
            this.sourceId = sourceId;
            this.driedId = driedId;
            this.stage = stage;
        }
    }

    private record Dried<T>(Entry<T> entry, @Nullable Image image) {}
}
