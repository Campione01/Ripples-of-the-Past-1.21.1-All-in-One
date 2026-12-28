package rotp.addons.anubis.strike;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.SlashShape;
import rotp.addons.anubis.api.StrikeResult;
import rotp.addons.anubis.api.Strikes;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.WieldProfile;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** The strokes of the blade in whatever hand it is. */
final class BladeStrikes implements Strikes {
    @Override
    public StrikeResult slash(Wielder wielder, SlashShape shape, WantedRule wanted) {
        return cut(wielder, Stroke.of(shape), wanted);
    }

    static StrikeResult cut(Wielder wielder, Stroke stroke, WantedRule wanted) {
        return cut(wielder, stroke, met -> wanted);
    }

    /** One stroke the holder has asked for: whom they mean with it shows only when the blade comes. */
    static StrikeResult asHolderMeans(Wielder wielder, Stroke stroke) {
        return cut(wielder, stroke, met -> HolderMeans.among(wielder.holder(), met));
    }

    /**
     * Whether somebody it would cut is nearer than this share of the stroke's reach.
     *
     * @param wanted null for whomever the holder means
     */
    static boolean comesTo(Wielder wielder, Stroke stroke, @Nullable WantedRule wanted, double shareOfReach) {
        List<Sweep.Met> met = met(wielder, stroke.shape(), reachBlocks(Vigor.profile(wielder), stroke.shape()) * shareOfReach);
        WantedRule rule = wanted == null ? HolderMeans.among(wielder.holder(), met) : wanted;
        return met.stream().anyMatch(one -> one.body() instanceof LivingEntity living && rule.wants(wielder, living));
    }

    static Optional<LivingEntity> nearestMeant(Wielder wielder, Stroke stroke, WantedRule wanted) {
        return met(wielder, stroke.shape(), reachBlocks(Vigor.profile(wielder), stroke.shape())).stream().map(Sweep.Met::body)
                .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast)
                .filter(living -> wanted.wants(wielder, living)).findFirst();
    }

    private static double reachBlocks(WieldProfile profile, SlashShape shape) {
        return profile.reachBlocks() + shape.extraReachBlocks();
    }

    private static List<Sweep.Met> met(Wielder wielder, SlashShape shape, double reachBlocks) {
        return Sweep.of(wielder.body(), reachBlocks, shape.arcDegrees(), shape.passesMatter(), contact -> mayMeet(wielder, contact));
    }

    private static StrikeResult cut(Wielder wielder, Stroke stroke, Function<List<Sweep.Met>, WantedRule> whomFor) {
        LivingEntity body = wielder.body();
        if (body.level().isClientSide()) {
            throw new IllegalStateException("The blade cuts on the server only");
        }
        SlashShape shape = stroke.shape();
        WieldProfile profile = Vigor.profile(wielder);
        double reach = reachBlocks(profile, shape);
        float scale = wielder.lent() && Stroke.SLASHES.contains(stroke) ? Math.max(1, shape.damageScale()) : shape.damageScale();
        float damage = profile.damagePoints() * scale * AnubisServices.will().strokeScale(wielder);
        List<Sweep.Met> met = met(wielder, shape, reach);
        WantedRule wanted = whomFor.apply(met);

        List<LivingEntity> cut = new ArrayList<>();
        List<Entity> passed = new ArrayList<>();
        Vec3 eye = body.getEyePosition();
        Vec3 tip = eye.add(Sweep.look(body).scale(reach));
        Vec3 wentThrough = shape.passesMatter() ? Matter.firstMet(body, eye, tip) : null;
        boolean stopped = !Matter.lets(body, eye, tip, shape.passesMatter());

        PowerAbilityScope.run(wielder.holder(), PowerClass.STAND, shape.move(), () -> {
            for (Sweep.Met one : met) {
                if (!body.isAlive() || Grips.of(wielder.holder()) != wielder.grip()) {
                    return;
                }
                if (one.body() instanceof LivingEntity living) {
                    if (!wanted.wants(wielder, living)) {
                        passed.add(living);
                    } else if (living.isAlive() && BladeHit.land(wielder, stroke, one, damage)) {
                        cut.add(living);
                    }
                } else if (one.aimedAt() && wanted.wants(wielder, one.body())) {
                    BladeHit.land(wielder, stroke, one, damage);
                }
            }
        });

        if (!cut.isEmpty()) {
            Vigor.landed(wielder);
        }
        if (body instanceof Player player) {
            player.resetAttackStrengthTicker();
        }
        if (shape.passesMatter()) {
            tellWhatItWentThrough(body, wentThrough, met, passed);
        }
        return new StrikeResult(List.copyOf(cut), List.copyOf(passed), stopped);
    }

    private static void tellWhatItWentThrough(LivingEntity body, @Nullable Vec3 matter, List<Sweep.Met> met, List<Entity> passed) {
        Vec3 at = matter != null ? matter
                : met.stream().filter(one -> passed.contains(one.body())).map(Sweep.Met::at).findFirst().orElse(null);
        if (at != null) {
            AnubisServices.cues().send(body, Cue.PASSED_THROUGH, at);
        }
    }

    /** Whoever can be in the way of the blade at all; whom of them it cuts is for the rule to say. */
    private static boolean mayMeet(Wielder wielder, Entity contact) {
        Entity being = TargetContacts.owner(contact);
        LivingEntity holder = wielder.holder();
        if (being == holder || being == wielder.body() || !being.isAlive() || being.isSpectator() || !contact.isPickable()
                || being.getRootVehicle() == holder.getRootVehicle()
                || being instanceof StandEntity stand && stand.getUser() == holder
                || PerceptionBlockers.isBlocked(wielder.body(), being)) {
            return false;
        }
        return !(being instanceof LivingEntity living) || DamageUtil.isNotFriendlyFire(holder, living);
    }

    @Override
    public WieldProfile profile(Wielder wielder) {
        return Vigor.profile(wielder);
    }

    @Override
    public void carryOn(Wielder wielder, int steps) {
        Vigor.carryOn(wielder, steps);
    }

    @Override
    public void tick(Wielder wielder) {
        Vigor.tick(wielder);
        BladeMoves.tick(wielder);
    }
}
