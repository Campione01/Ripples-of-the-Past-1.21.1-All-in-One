package rotp.addons.anubis.client.fx;

import java.util.Optional;

import net.minecraft.Util;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.client.render.Grains;
import rotp.addons.anubis.client.render.RenderSetup;
import rotp.addons.anubis.client.render.Slits;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.core.client.hitfeel.HitStop;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What one sees and hears of the blade. */
public final class EffectSetup {
    private static final long TICK_NANOS = 50_000_000L;
    private static final double PALMS_WITHIN_BLOCKS = 1.5;
    private static final double TAKES_UP_WITHIN_BLOCKS = 8;
    private static final int DODGE_GROUND_BITS = 3;

    private EffectSetup() {}

    public static void register(IEventBus modBus) {
        LookSettings.register();
        RenderSetup.register(modBus);
    }

    /**
     * Something has just happened with this body's sword.
     *
     * @param body a holder or their Stand, there on this client now
     * @param at where it happened, or empty for the body itself
     */
    public static void play(LivingEntity body, Cue cue, Optional<Vec3> at) {
        Mood mood = Moods.of(body);
        BladeSounds.of(cue, body, mood, at.orElseGet(() -> chestOf(body)));
        switch (cue) {
            case DRAWN -> mood.begin(comesOutOfTheGround(body) ? Moment.TAKEN_UP : Moment.DRAWN);
            // The stone that stays dark says that there is only steel.
            case DULL -> mood.begin(Moment.DRAWN);
            case SHEATHED -> mood.beginSheathing();
            case STUCK -> mood.begin(Moment.STUCK);
            case LENT, TAKEN_BACK -> mood.begin(Moment.HANDED_OVER);
            case LEARNT -> {
                mood.begin(Moment.LEARNT);
                Jackals.mayCome(mood, body, JackalScene.LEARNS);
            }
            case PARRIED -> {
                mood.begin(Moment.PARRIED);
                Grains.sparks(body, at.orElseGet(() -> chestOf(body)), false);
                Jackals.shade(mood, body);
            }
            case WEAKENED -> Grains.sparks(body, at.orElseGet(() -> chestOf(body)), true);
            case FIT_COMING -> mood.begin(Moment.FIT_COMING);
            case FIT_BEGINS -> {
                mood.end(Moment.FIT_COMING);
                Jackals.comes(mood, body, JackalScene.TAKES);
            }
            case FIT_ENDS, STRUGGLED_FREE -> mood.end(Moment.FIT_COMING);
            case TAMED -> {
                mood.begin(Moment.TAMED);
                Jackals.comes(mood, body, JackalScene.BOWS);
            }
            case MOVE_BEGINS -> {
                mood.begin(Moment.CROSSING);
                Jackals.comes(mood, body, JackalScene.GOES_OVER);
            }
            case MOVE_BROKEN_OFF -> {
                mood.end(Moment.CROSSING);
                if (mood.jackal().scene() == JackalScene.GOES_OVER) {
                    mood.jackal().breakOff();
                }
            }
            case MOVED_OVER -> {
                mood.begin(Moment.MOVED_OVER);
                Jackals.shade(mood, body);
            }
            case SPIRIT -> Jackals.mayCome(mood, body, JackalScene.LOOKS_ON);
            case CAUGHT -> {
                mood.begin(Moment.CAUGHT);
                holdStill(body, at.orElseGet(() -> chestOf(body)));
            }
            case BROKEN -> {
                mood.beginBreaking(body);
                Grains.splinters(body);
                Jackals.comes(mood, body, JackalScene.TORN);
            }
            case MENDED -> mood.begin(Moment.MENDED);
            case PASSED_THROUGH -> at.ifPresent(place -> Slits.passed(body, place));
            case DODGED -> Grains.ground(body, DODGE_GROUND_BITS + body.getRandom().nextInt(2), Vec3.ZERO);
        }
    }

    /** The news come first: it still stands there, and their hand is still empty. */
    private static boolean comesOutOfTheGround(LivingEntity body) {
        return SwordHand.of(body) == null && !body.level().getEntitiesOfClass(LooseBlade.class,
                body.getBoundingBox().inflate(TAKES_UP_WITHIN_BLOCKS), blade -> blade.isBare() && Dwelling.of(blade.sword()) != null).isEmpty();
    }

    /** Whoever has the blade, and the Stand between whose palms it is now. */
    private static void holdStill(LivingEntity body, Vec3 palms) {
        long forNanos = Moment.CAUGHT.ticks() * TICK_NANOS;
        long now = Util.getNanos();
        HitStop.hold(body.getId(), forNanos, now);
        for (StandEntity stand : body.level().getEntitiesOfClass(StandEntity.class,
                AABB.ofSize(palms, PALMS_WITHIN_BLOCKS, PALMS_WITHIN_BLOCKS, PALMS_WITHIN_BLOCKS), stand -> stand != body)) {
            HitStop.hold(stand.getId(), forNanos, now);
        }
    }

    private static Vec3 chestOf(LivingEntity body) {
        return body.position().add(0, body.getBbHeight() * 0.65, 0);
    }
}
