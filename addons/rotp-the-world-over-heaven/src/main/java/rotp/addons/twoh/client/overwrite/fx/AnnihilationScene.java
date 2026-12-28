package rotp.addons.twoh.client.overwrite.fx;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;
import rotp.addons.twoh.net.AnnihilationPayload;

/**
 * The annihilations in progress on this client, by the payload's kind (AnnihilationTimeline). A kill's body is copied
 * when vanilla removes it at the end of its death fall, or at the hold's end if it is still there; an erased or executed
 * body is copied in its living pose when the payload arrives. The copy outlives the original. Each twirl joins the erase
 * group of bodies erased with it (RefTwirls), and every copy of a group shrinks to the group's centre and is gone at
 * its start + VANISH. Only the original body is masked; it never keeps a level or a body alive. Times are FxClock ticks.
 */
final class AnnihilationScene<T> {
    static final long UNSET = Long.MIN_VALUE;

    /** Records the body's copy, or null when its renderer failed; {@code last}: no later attempt follows. */
    interface Copier<T> {
        @Nullable
        T copy(LivingEntity body, boolean keepPose, boolean last);

        /** The copy's extent from its feet, or null. */
        @Nullable
        AABB bounds(T copy);
    }

    static final class Picture<T> {
        final byte kind;
        final int entityId;
        final int killerId;
        final long arrival;
        final long due;
        private final float width;
        private final float height;
        Vec3 feet;
        /** The twirl's start (its group's), UNSET while a kill holds. */
        long start = UNSET;
        @Nullable RefTwirls.Twirl twirl;
        boolean hidden;
        /** The copy is still to be taken. */
        boolean pending = true;
        /** The copy may be taken now (an erase or an execution at once, a kill when its body leaves or its hold ends). */
        boolean capturable;
        boolean souled;
        @Nullable T geometry;
        private final WeakReference<LivingEntity> original;
        private boolean confirmed;
        private boolean dropped;

        Picture(LivingEntity source, AnnihilationPayload fx, long now) {
            kind = fx.kind();
            entityId = fx.entityId();
            killerId = fx.killerId();
            arrival = now;
            due = now + AnnihilationTimeline.hold(kind, fx.holdTicks());
            feet = fx.feet();
            width = source.getBbWidth();
            height = source.getBbHeight();
            original = new WeakReference<>(source);
            hidden = AnnihilationTimeline.hiddenAtArrival(kind);
            confirmed = source.isDeadOrDying() || source.isSpectator();
        }

        /** Ticks since the twirl began ({@code now} with the partial tick); negative while a kill holds. */
        double age(double now) {
            return start == UNSET ? -1.0 : now - start;
        }

        /** The tick the picture ends: its twirl's vanish, or a holding kill's last wait for its death. */
        long end() {
            return start == UNSET ? due + AnnihilationTimeline.GRACE + AnnihilationTimeline.VANISH
                    : start + AnnihilationTimeline.VANISH;
        }

        /** The point the copy shrinks to: its group's centre once the twirl began. */
        Vec3 centre(double now) {
            return twirl != null ? RefTwirls.centre(twirl, now) : feet.add(0.0, EraseTwirl.CENTRE * height, 0.0);
        }

        void release() {
            pending = false;
            geometry = null;
            twirl = null;
        }

        boolean matches(@Nullable Entity body) {
            return body instanceof LivingEntity living && original.refersTo(living);
        }

        boolean stillMasked(@Nullable Entity entity, long now) {
            if (dropped || !(entity instanceof LivingEntity body) || !matches(body) || body.isRemoved() || now < arrival) {
                return false;
            }
            if (body.isDeadOrDying()) {
                confirmed = true;
                return true;
            }
            if (body.isSpectator()) {
                confirmed = true;
                return now < end();
            }
            // The death packet can follow the effect. A revive or a restored spectator is visible immediately.
            return !confirmed && now < end();
        }
    }

    private final Copier<T> copier;
    private WeakReference<Level> world = new WeakReference<>(null);
    private final Int2ObjectOpenHashMap<Picture<T>> masked = new Int2ObjectOpenHashMap<>();
    final List<Picture<T>> pictures = new ArrayList<>();

    AnnihilationScene(Copier<T> copier) {
        this.copier = copier;
    }

    void enter(Level level) {
        if (!world.refersTo(level)) {
            clear();
            world = new WeakReference<>(level);
        }
    }

    void unload(Level level) {
        if (world.refersTo(level)) clear();
    }

    /**
     * The payload's picture of this exact body, or null (another body or level, or a repeat). An erased or executed body
     * is copied now and its twirl begins; a killed one waits for its leave or its hold's end.
     */
    @Nullable
    Picture<T> start(Level level, @Nullable Entity entity, AnnihilationPayload fx, long now) {
        enter(level);
        if (!(entity instanceof LivingEntity body) || body.level() != level || body.getId() != fx.entityId()
                || !body.getUUID().equals(fx.victimId()) || !level.dimension().location().equals(fx.dimension())
                || fx.holdTicks() < 0 || has(body)) {
            return null;
        }
        Picture<T> picture = new Picture<>(body, fx, now);
        if (!body.isRemoved()) masked.put(body.getId(), picture);
        pictures.add(picture);
        if (!AnnihilationTimeline.keepsPose(picture.kind)) {
            picture.capturable = true;
            copy(picture, body, false);
            twirl(picture, now);
        } else if (body.isRemoved()) {
            left(body);
        }
        return picture;
    }

    private boolean has(LivingEntity body) {
        for (Picture<T> picture : pictures) {
            if (picture.matches(body)) return true;
        }
        return false;
    }

    /** A killed body leaves the level (vanilla removed it after its fall): copied where it lies. */
    void left(LivingEntity body) {
        for (Picture<T> picture : pictures) {
            if (picture.kind == AnnihilationPayload.KILL && picture.pending && !picture.capturable
                    && picture.matches(body)) {
                picture.capturable = true;
                picture.feet = body.position();
                copy(picture, body, false);
                return;
            }
        }
    }

    /** The one attempt inside a frame after a copy failed outside it. */
    void copyLate(Picture<T> picture, LivingEntity body) {
        if (picture.pending && picture.capturable && picture.matches(body)) {
            copy(picture, body, true);
            picture.pending = false;
        }
    }

    private void copy(Picture<T> picture, LivingEntity body, boolean last) {
        T copy = copier.copy(body, AnnihilationTimeline.keepsPose(picture.kind), last);
        if (copy != null) {
            picture.geometry = copy;
            picture.pending = false;
        }
    }

    boolean hides(Entity entity) {
        Picture<T> picture = masked.get(entity.getId());
        return picture != null && picture.hidden && picture.matches(entity);
    }

    /** The original's terminal puff, in every kind: the twirl takes the body instead. */
    boolean suppresses(LivingEntity body, byte event) {
        Picture<T> picture = masked.get(body.getId());
        return event == EntityEvent.POOF && picture != null && picture.matches(body);
    }

    /**
     * One client tick: due kills begin their twirl (with every kill due within MERGE_TICKS and MERGE_BLOCKS of them),
     * masks end, finished pictures go. Returns the executions whose soul leaves now.
     */
    List<Picture<T>> tick(Level level, long now) {
        enter(level);
        for (Picture<T> picture : pictures) {
            if (picture.start != UNSET || picture.dropped || now < picture.due) continue;
            if (!beginKill(level, picture, now) || picture.start == UNSET) continue;
            for (Picture<T> other : pictures) {
                if (other.start == UNSET && !other.dropped && other.due <= now + EraseTwirl.MERGE_TICKS
                        && other.feet.distanceTo(picture.feet) <= EraseTwirl.MERGE_BLOCKS) {
                    beginKill(level, other, now);
                }
            }
        }
        masked.values().removeIf(p -> !p.stillMasked(level.getEntity(p.entityId), now));
        List<Picture<T>> souls = new ArrayList<>();
        pictures.removeIf(p -> {
            if (p.start != UNSET && !p.souled && now >= p.start + AnnihilationTimeline.VANISH
                    && AnnihilationTimeline.soul(p.kind, p.killerId)) {
                p.souled = true;
                souls.add(p);
            }
            if (!p.dropped && now >= p.arrival && now < p.end()) return false;
            p.release();
            return true;
        });
        return souls;
    }

    /** A kill's hold ended: its twirl begins, unless its body is still alive (no death to take, yet or ever). */
    private boolean beginKill(Level level, Picture<T> picture, long now) {
        if (picture.pending && !picture.capturable) {
            Entity entity = level.getEntity(picture.entityId);
            if (entity instanceof LivingEntity body && picture.matches(body)) {
                if (!body.isDeadOrDying() && !picture.confirmed) {
                    if (now >= picture.due + AnnihilationTimeline.GRACE) picture.dropped = true;
                    return false;
                }
                // The corpse is still in the level when the hold ends (a player's until respawn, a slow removal).
                picture.capturable = true;
                picture.feet = body.position();
                picture.hidden = true;
                copy(picture, body, false);
            }
        }
        twirl(picture, now);
        return true;
    }

    private void twirl(Picture<T> picture, long now) {
        picture.twirl = RefTwirls.erase(picture.entityId, box(picture), now);
        picture.start = picture.twirl.start();
    }

    /** The body's box for its twirl: its copy's extent where it lies, else its living box at its feet. */
    AABB box(Picture<T> picture) {
        AABB own = RefTwirls.box(picture.feet, picture.height, picture.width);
        AABB recorded = picture.geometry != null ? copier.bounds(picture.geometry) : null;
        if (recorded == null) return own;
        AABB limit = own.inflate(2.0);
        AABB moved = recorded.move(picture.feet);
        return moved.intersects(limit) ? moved.intersect(limit) : own;
    }

    void clear() {
        pictures.forEach(Picture::release);
        pictures.clear();
        masked.clear();
        world.clear();
    }

    boolean isEmpty() {
        return pictures.isEmpty() && masked.isEmpty() && world.refersTo(null);
    }
}
