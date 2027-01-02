package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.client.overwrite.fx.IndividualTimeFx;

/**
 * A body whose own time runs at another rate: a faint flame of the aura on it whose tongues move by that time, long and lazy
 * the slower it is, short and quick the faster, frozen and pale where it stands still. Which bodies, and how fast, is
 * {@link IndividualTimeFx}'s.
 */
@OnlyIn(Dist.CLIENT)
public final class RealBodyTime extends LastingItem {
    public static final RealBodyTime INSTANCE = new RealBodyTime();
    /**
     * So many of the nearest bodies wear the whole flame, the others {@link FewTongues}: at 3840 x 2400 a whole one near by
     * takes about 0.4 ms of the 1 ms that RealFxBudget grants, and this look lasts.
     */
    private static final int WHOLE_FLAMES = 2;
    /** Faster than this the tongues would only flicker. */
    private static final float FASTEST_SHOWN = 4.0F;
    private static final float SLOWEST_SHOWN = 0.25F;
    /** A longer gap between two frames is not caught up with, in ticks. */
    private static final double LONGEST_FRAME_TICKS = 5.0;

    private final Tongues tongues = new Tongues();
    private final Map<Integer, OwnClock> clocks = new HashMap<>();

    /** @param much 0 to 1: how far the look has come in, or how much of it is left */
    public record Timed(Entity body, float rate, float much) {}

    private static final class OwnClock {
        double ticks;
        double seenAt;

        OwnClock(double now) {
            ticks = now;
            seenAt = now;
        }

        double at(double now, float rate) {
            ticks += Math.clamp(now - seenAt, 0.0, LONGEST_FRAME_TICKS) * Math.min(rate, FASTEST_SHOWN);
            seenAt = now;
            return ticks;
        }
    }

    private RealBodyTime() {
        super(RealFx.Item.BODY_TIME);
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return IndividualTimeFx.anyShown();
    }

    private static List<Timed> nearestFirst(float partial) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        List<Timed> all = IndividualTimeFx.timed(partial);
        all.sort(Comparator.comparingDouble(timed -> timed.body().getPosition(partial).distanceToSqr(eye)));
        return all;
    }

    @Override
    public boolean stands(int entityId, float partial) {
        List<Timed> all = nearestFirst(partial);
        for (Timed timed : all.subList(0, Math.min(all.size(), WHOLE_FLAMES))) {
            if (timed.body().getId() == entityId) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void collect(RealFxFrame frame) {
        tongues.begin(frame.now());
        for (Look look : looks(frame.partial(), frame.now())) {
            if (look.whole()) {
                AuraFlames.stand(frame, look.timed().body(), look.stance());
            } else {
                few(tongues, look, frame.camera(), frame.view().right(), frame.view().up(), frame.partial());
            }
        }
        tongues.draw(frame.batch());
    }

    /**
     * One of the bodies in one frame.
     *
     * @param whole  it wears the whole flame, by {@link #stance}; else {@link #few} tongues of it
     * @param stance with the body's own clock in it
     */
    public record Look(Timed timed, boolean whole, FlameStance stance) {}

    /** The bodies to be seen, the nearest first, for either style; asked once a frame, for it moves their clocks on. */
    public List<Look> looks(float partial, double now) {
        List<Timed> all = nearestFirst(partial);
        List<Look> looks = new ArrayList<>(all.size());
        Set<Integer> shown = new HashSet<>();
        for (Timed timed : all) {
            int id = timed.body().getId();
            shown.add(id);
            double clock = clocks.computeIfAbsent(id, key -> new OwnClock(now)).at(now, StoppedTime.holds(timed.body()) ? 0.0F : timed.rate());
            looks.add(new Look(timed, looks.size() < WHOLE_FLAMES, stance(timed).atClock(clock)));
        }
        clocks.keySet().retainAll(shown);
        return looks;
    }

    private static FlameStance stance(Timed timed) {
        if (timed.rate() <= 0.0F) {
            return FlameStance.of(0.24F * timed.much()).withLength(0.85F).withWidth(0.95F).withBreath(0.20F * timed.much())
                    .withPale(0.45F * timed.much());
        }
        float quick = quick(timed.rate());
        return FlameStance.of(0.32F * timed.much()).withLength(length(quick)).withWidth(0.95F - 0.25F * quick)
                .withBreath(0.15F * timed.much());
    }

    /** 0 at the slowest rate that is told apart, 1 at the fastest. */
    private static float quick(float rate) {
        double slow = Math.log(SLOWEST_SHOWN);
        return (float) Math.clamp((Math.log(rate) - slow) / (Math.log(FASTEST_SHOWN) - slow), 0.0, 1.0);
    }

    private static float length(float quick) {
        return 1.05F - 0.43F * quick;
    }

    /** @param camera in the world; {@code right} and {@code up}: its axes */
    public static void few(TongueSink tongues, Look look, Vec3 camera, Vector3f right, Vector3f up, float partial) {
        Timed timed = look.timed();
        Entity body = timed.body();
        FewTongues.lay(tongues, body.getPosition(FxShapes.drawnTick(body, partial)).subtract(camera).toVector3f(), right, up, body.getBbWidth(), body.getBbHeight(),
                look.stance().longer(), timed.much(), look.stance().clock(), body.getId());
    }

    @Override
    public void clear() {
        clocks.clear();
    }

    @Override
    public void close() {
        tongues.close();
    }
}
