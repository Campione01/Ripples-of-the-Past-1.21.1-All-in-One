package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;

/**
 * A thing that is written on, in a hand, in a cell or lying: the aura flares up on it for a moment, a small core and a few
 * short tongues round it. The hand's own star at a write on oneself is the same. Which, where and how large is
 * {@link TrueHitFx}'s and SelfOverwriteClassicLight's.
 */
@OnlyIn(Dist.CLIENT)
final class PixelItems {
    private static final int TICKS = 2;
    /** Of the picture's own size, for a thing at the hand of a player's body. */
    private static final float CELL = 1.0F / 32.0F;
    private static final float WHOLE_SCALE = 0.7F;
    /** Its frames stand at ages of 1, 3 and 5 ticks: at 0 there is nothing yet. */
    static final float BEGINS_AT = 1.0F;
    private static final int TONGUES = 7;
    private static final float LONGEST = 0.34F;
    private static final float WIDE = 0.07F;
    /** A hand's thing lies 0.45 before the body's middle, half an arm is 0.13. Nearer than two blocks it is the viewer's own. */
    private static final double BEFORE_THE_ARM = 0.70;
    private static final double BEFORE_THE_ARM_FROM = 2.0;

    /**
     * One of them in one frame.
     *
     * @param key   its own for as long as it lasts
     * @param at    in the world, as it is seen
     * @param age   in ticks, {@link TrueHitFx#TICKS} at most
     * @param scale {@link TrueHitFx}'s
     */
    record Flash(long key, Vec3 at, float age, float scale) {}

    private final PixelRoster places = new PixelRoster(PixelPlaces.ITEMS, PixelPlaces::item);

    void clear() {
        places.clear();
    }

    /** @param others besides the things that are written on */
    void render(PixelFrame frame, List<Flash> others) {
        List<Flash> all = new ArrayList<>(others);
        for (TrueHitFx.Hit hit : TrueHitFx.hits()) {
            if (hit.written()) {
                all.add(new Flash(31L * hit.seed() + Math.round(hit.first()), shown(hit.place(), frame.ctx().camera()),
                        (float) frame.now() - hit.first(), hit.scale()));
            }
        }
        // the youngest have the places
        List<Flash> shown = all.subList(Math.max(all.size() - PixelPlaces.ITEMS, 0), all.size());
        Set<Long> keys = new HashSet<>();
        for (Flash flash : shown) {
            keys.add(flash.key());
        }
        places.keep(keys);
        for (Flash flash : shown) {
            PixelSlot slot = places.of(flash.key());
            slot.receive(frame.sheet());
            double at = slot.due(frame.now(), TICKS, 0L);
            if (!Double.isNaN(at)) {
                float age = flash.age() - (float) (frame.now() - at) + BEGINS_AT;
                long seed = flash.key();
                slot.ask(frame.worker(), at, TICKS, (painter, into) -> paint(painter, into[0], age, seed));
            }
            PixelPicture picture = slot.picture(0);
            if (picture != null) {
                Vector3f middle = frame.relative(flash.at());
                frame.lay(slot.places[0], picture, middle, CELL * flash.scale() / WHOLE_SCALE);
            }
        }
    }

    /** Nearer to the eye than the glow, which shines round an arm: before the arm that holds the thing, also as seen from behind. */
    private static Vec3 shown(Vec3 at, Vec3 eye) {
        Vec3 way = eye.subtract(at);
        double length = way.length();
        return length < BEFORE_THE_ARM_FROM ? TrueHitFx.shown(at, eye) : at.add(way.scale(BEFORE_THE_ARM / length));
    }

    /** An empty one, as large as {@link #paint} needs it. */
    static PixelPicture picture() {
        return new PixelPicture(PixelPlaces.ITEM_SIDE, PixelPlaces.ITEM_SIDE, PixelPlaces.ITEM_SIDE / 2);
    }

    /** @param age in ticks, from {@link #BEGINS_AT} on */
    static void paint(PixelPainter painter, PixelPicture picture, float age, long seed) {
        picture.clear();
        float left = 1.0F - Math.clamp(age / (TrueHitFx.TICKS + BEGINS_AT), 0.0F, 1.0F);
        float grown = (float) PixelTongue.smooth(age / 2.0F);
        PixelStrokes strokes = PixelStrokes.flat(CELL);
        for (int i = 0; i < TONGUES; i++) {
            CanonRandom random = new CanonRandom(seed * 6151L + i * 104729L + 71L);
            double turn = 2.0 * Math.PI * (i + 0.7 * random.f()) / TONGUES;
            float far = LONGEST * (0.55F + 0.45F * random.f()) * (0.5F + 0.5F * grown);
            float x = (float) Math.cos(turn) * far;
            // a flame: the upper ones are longer, and all bend up
            float y = (float) Math.sin(turn) * far * (Math.sin(turn) > 0.0 ? 1.25F : 0.8F);
            float bend = (random.f() - 0.5F) * 0.4F;
            strokes.flat(0.15F * x, 0.15F * y, 0.55F * x - bend * y, 0.55F * y + bend * x, x, y + 0.25F * far, WIDE, (float) Math.sqrt(left),
                    0.71F * i + 0.13F * Math.floorMod(seed, 31L));
        }
        painter.strokes(picture, PixelHues.PLAIN, strokes, CELL);
        painter.patch(picture, PixelHues.PLAIN, 0.0F, 0.0F, 0.5F, left, 0.0F, CELL, Math.round(age));
        picture.close();
    }
}
