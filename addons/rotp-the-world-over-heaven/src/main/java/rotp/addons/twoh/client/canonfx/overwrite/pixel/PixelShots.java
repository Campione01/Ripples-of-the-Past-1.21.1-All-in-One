package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.joml.Vector3f;

import net.minecraft.Util;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealHeldShots;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealHeldShots.Shot;

/** Projectiles held in the air and let go, in cells: a dark patch round the shaft and a tongue at the tail. */
@OnlyIn(Dist.CLIENT)
final class PixelShots {
    private static final int TICKS = 2;
    private static final float CELL = 1.0F / 32.0F;
    /** Behind the shaft, or the patch would cover it. */
    private static final float BEHIND = 0.06F;
    /** So far behind an arrow's place a round root begins where its feathers end, in blocks. */
    private static final float ARROWS_END = 0.82F;
    /** What is let go has at least as long a streak as the flame it had, or it would begin behind its own end. */
    private static final double SHORTEST_STREAK = 0.5;
    /** Of the light alone, for the farthest: smaller than a write's on a body. */
    private static final float FAR_CELL = CELL / 3.0F;

    private final PixelRoster places = new PixelRoster(PixelPlaces.SHOTS, PixelPlaces::shot);

    void clear() {
        places.clear();
    }

    void render(PixelFrame frame, PixelStill still) {
        Vec3 eye = frame.ctx().camera();
        List<Shot> shots = RealHeldShots.INSTANCE.nearestFirst(eye, frame.partial());
        // smoke may hang on where a trail has ended, whole cells would lie there by themselves
        shots.removeIf(Shot::loose);
        List<Shot> near = shots.subList(0, Math.min(shots.size(), PixelPlaces.SHOTS));
        Set<Long> keys = new HashSet<>();
        for (Shot shot : near) {
            keys.add(key(shot));
        }
        places.keep(keys);
        for (Shot shot : near) {
            Vector3f at = frame.relative(shot.at()).fma(BEHIND, frame.forward());
            PixelSlot slot = places.of(key(shot));
            slot.receive(frame.sheet());
            double due = slot.due(frame.now(), TICKS, 0L);
            long millis = Util.getMillis();
            if (Double.isNaN(due)) {
                // in a stopped time one walks round what hangs in the air
                due = slot.again(at, frame.forward(), TICKS, millis);
            }
            if (!Double.isNaN(due)) {
                slot.seen(at, frame.forward(), millis);
                PixelStrokes strokes = new PixelStrokes(at, frame.right(), frame.up(), frame.forward(), CELL);
                RealHeldShots.whole(strokes, alongShaft(shot), eye);
                slot.ask(frame.worker(), due, TICKS, (painter, into) -> {
                    into[0].clear();
                    painter.haze(into[0], PixelHues.PLAIN, strokes, CELL);
                    painter.strokes(into[0], PixelHues.PLAIN, strokes, CELL);
                    into[0].close();
                });
            }
            PixelPicture picture = slot.picture(0);
            if (picture != null) {
                frame.lay(slot.places[0], picture, at, CELL);
            }
        }
        if (shots.size() > near.size() && still.ready(frame)) {
            for (Shot shot : shots.subList(near.size(), shots.size())) {
                if (!shot.left()) {
                    frame.lay(still.place(PixelStill.SPARK), still.picture(PixelStill.SPARK), frame.relative(RealHeldShots.tail(shot)), FAR_CELL);
                }
            }
        }
    }

    /**
     * The dark patch lies round the middle of the shaft. Smoke may lie over the shaft's end, whole cells would cut the feathers
     * off: the tongue begins where they end.
     */
    private static Shot alongShaft(Shot shot) {
        float back = (float) shot.at().distanceTo(shot.shaft());
        float tail = back > 0.0F ? ARROWS_END - back : shot.tail();
        List<Vec3> trail = shot.trail();
        if (!trail.isEmpty() && shot.heading() != null) {
            Vec3 root = shot.shaft().subtract(shot.heading().scale(tail));
            if (root.subtract(trail.getFirst()).dot(shot.heading()) < SHORTEST_STREAK) {
                trail = List.of(root.subtract(shot.heading().scale(SHORTEST_STREAK)), root.subtract(shot.heading().scale(0.5 * SHORTEST_STREAK)));
            }
        }
        return new Shot(shot.shaft(), shot.heading(), tail, shot.much(), shot.age(), shot.number(), trail, shot.left(), shot.shaft(),
                shot.loose());
    }

    /** What is held, what flies and what is left behind of one projectile are three pictures. */
    private static long key(Shot shot) {
        return 4L * shot.number() + (shot.left() ? 2L : shot.trail().isEmpty() ? 0L : 1L);
    }
}
