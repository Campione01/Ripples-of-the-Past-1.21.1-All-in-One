package rotp.addons.anubis.client.fx;

import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.client.render.Grains;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.sound.AnubisSounds;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.sounds.EntityStoppableSoundInstance;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What one hears of the blade, from whoever has it in hand. In its scabbard it is silent. Render thread only. */
final class BladeSounds {
    /** By then one knows whether it has come out for a stroke, which has a sound of its own. */
    private static final int OUT_AFTER_TICKS = 1;
    /** On either way home, when it is half way too: there it stops if it does not want to. */
    private static final int POINT_IN_AFTER_TICKS = 2;
    private static final int RESISTS_AFTER_TICKS = 4;
    private static final int HOME_AFTER_TICKS = Moment.SHEATHED.ticks() - Moment.AFTER_THE_CLICK_TICKS;
    private static final int HOME_AT_LAST_AFTER_TICKS = Moment.SHEATHED_AGAINST_ITS_WILL.ticks() - Moment.AFTER_THE_CLICK_TICKS;
    private static final int GIVES_IN_AFTER_TICKS = HOME_AT_LAST_AFTER_TICKS - (int) Gesture.GOES_HOME_IN_TICKS;

    /** The air swells before the blade is where it cuts. */
    private static final float SLASH_HEARD_BEFORE_TICKS = 2;
    private static final float PHASING_HEARD_BEFORE_TICKS = 1;
    /** How long the recording is. */
    private static final float BREATH_TICKS = 9;
    private static final double HIT_WITHIN_BLOCKS = 8;

    private static final int CROSSING_FADES_TICKS = 3;
    private static final int CREAKS_APART_TICKS = 4;
    private static final float HEAVY_PITCH = 0.82F;
    /** Half a blade is lighter. */
    private static final float STUMP_PITCH = 1.22F;

    private BladeSounds() {}

    /** Something has just happened with this body's sword. */
    static void of(Cue cue, LivingEntity body, Mood mood, Vec3 at) {
        switch (cue) {
            case STUCK -> play(body, AnubisSounds.STUCK, 1, 1);
            case LENT, TAKEN_BACK -> play(body, AnubisSounds.GRIP, 0.9F, 1);
            case LEARNT -> play(body, AnubisSounds.LEARNT, 1, 1);
            case PARRIED -> play(body, AnubisSounds.CLANG, 1, vary(body, Grains.isStruckByStand(body, at) ? HEAVY_PITCH : pitch(body)));
            case WEAKENED -> play(body, AnubisSounds.GLANCE, 1, vary(body, pitch(body)));
            case DODGED -> footOf(body);
            case FIT_COMING -> play(body, AnubisSounds.RESTLESS, 1, 1);
            case FIT_BEGINS -> play(body, AnubisSounds.GROWL, 1, 1);
            case FIT_ENDS, STRUGGLED_FREE -> {
                if (mood.since(Moment.CAUGHT, 0) < 0 && mood.since(Moment.BROKEN, 0) < 0) {
                    play(body, AnubisSounds.LETS_GO, 1, 1);
                }
            }
            case TAMED -> play(body, AnubisSounds.TAMED, 1, 1);
            case MOVE_BEGINS -> crossing(body, mood);
            case MOVED_OVER -> play(body, AnubisSounds.OVER, 1, 1);
            case CAUGHT -> play(body, AnubisSounds.CAUGHT, 1, 1);
            case BROKEN -> play(body, AnubisSounds.SNAP, 1, 1);
            case MENDED -> play(body, AnubisSounds.MENDED, 1, 1);
            // Heard in the course of what they begin, or with the stroke they belong to, or not at all.
            case DRAWN, DULL, SHEATHED, MOVE_BROKEN_OFF, PASSED_THROUGH, SPIRIT -> {}
        }
    }

    /** What is to be heard while something goes on, once in each tick of its holder. */
    static void during(Mood mood, LivingEntity holder) {
        if (mood.since(Moment.DRAWN, 0) == OUT_AFTER_TICKS) {
            MoveView move = MoveView.of(holder, 0);
            if (move == null || move.act() != HolderAct.DRAW_SLASH) {
                scabbard(holder, AnubisSounds.DRAW, 1, 1);
            }
        }
        if (mood.since(Moment.TAKEN_UP, 0) == OUT_AFTER_TICKS) {
            play(holder, AnubisSounds.UNEARTHED, 1, vary(holder, pitch(holder)));
        }
        float home = mood.since(Moment.SHEATHED, 0);
        if (home == POINT_IN_AFTER_TICKS) {
            scabbard(holder, AnubisSounds.SHEATHE, 1, 1);
        } else if (home == HOME_AFTER_TICKS) {
            scabbard(holder, AnubisSounds.LATCH, 0.9F, 1);
        }
        float homeAtLast = mood.since(Moment.SHEATHED_AGAINST_ITS_WILL, 0);
        if (homeAtLast == POINT_IN_AFTER_TICKS) {
            scabbard(holder, AnubisSounds.SHEATHE, 0.8F, 0.9F);
        } else if (homeAtLast == RESISTS_AFTER_TICKS) {
            scabbard(holder, AnubisSounds.PULL, 0.7F, 1.15F);
        } else if (homeAtLast == GIVES_IN_AFTER_TICKS) {
            scabbard(holder, AnubisSounds.SHEATHE, 1, 1.35F);
        } else if (homeAtLast == HOME_AT_LAST_AFTER_TICKS) {
            scabbard(holder, AnubisSounds.LATCH, 1, 0.9F);
        }
    }

    /** It turns to somebody. @param will 0 to 1 */
    static void pulls(LivingEntity holder, float will) {
        play(holder, AnubisSounds.PULL, Mth.lerp(will, 0.45F, 0.9F), vary(holder, 1));
    }

    /** They have wrung something from it in a fit. @param sinceLastTicks how long ago the last time was, or less than 0 */
    static void struggles(LivingEntity holder, float sinceLastTicks) {
        if (sinceLastTicks < 0 || sinceLastTicks >= CREAKS_APART_TICKS) {
            play(holder, AnubisSounds.GRIP, 0.8F, vary(holder, 0.8F));
        }
    }

    // -- Strokes ----------------------------------------------------------------------------------------------------------------------

    /**
     * A move goes on. Those of a Stand which are not our own sound as its other blows do.
     *
     * @param last what the same hand did a tick ago, or null
     * @param strikesAnew whether another stroke of it has begun since then
     */
    static void of(LivingEntity body, @Nullable MoveView last, MoveView now, boolean strikesAnew) {
        boolean begins = last == null || last.act() != now.act() || last.step() != now.step()
                || last.phase() != ActionPhase.WINDUP && now.phase() == ActionPhase.WINDUP;
        MoveView before = begins ? null : last;
        switch (now.act()) {
            case SLASH -> {
                if (comesWithin(SLASH_HEARD_BEFORE_TICKS, before, now)) {
                    play(body, slash(now.step()), 1, vary(body, pitch(body)));
                }
            }
            case FLURRY -> {
                if (strikesAnew) {
                    play(body, AnubisSounds.FLURRY, 0.9F, vary(body, pitch(body)));
                }
            }
            case PHASING -> {
                if (begins && now.phase() == ActionPhase.WINDUP) {
                    play(body, AnubisSounds.BREATH, 1, Mth.clamp(BREATH_TICKS / Math.max(now.phaseLengthTicks(), 1), 0.7F, 1.5F));
                }
                if (comesWithin(PHASING_HEARD_BEFORE_TICKS, before, now)) {
                    play(body, AnubisSounds.PHASING_SLASH, 1, vary(body, 1));
                }
            }
            case DRAW_SLASH -> drawSlash(body, before, now);
            case GUARD -> {
                if (begins) {
                    play(body, AnubisSounds.GRIP, 0.6F, vary(body, 1.15F));
                }
            }
            default -> {}
        }
    }

    private static void drawSlash(LivingEntity body, @Nullable MoveView before, MoveView now) {
        boolean cuts = now.phase() == ActionPhase.RECOVERY && (before == null || before.phase() != ActionPhase.RECOVERY);
        if (body instanceof Mob) {
            // It has the blade out already.
            if (cuts) {
                play(body, slash(AnubisSounds.SLASHES.size() - 1), 1, vary(body, pitch(body)));
            }
        } else if (cuts) {
            play(body, AnubisSounds.DRAW_SLASH, 1, vary(body, pitch(body)));
        } else if (isUnlatched(now) && (before == null || !isUnlatched(before))) {
            scabbard(body, AnubisSounds.LATCH, 1, 1.25F);
        }
    }

    private static boolean isUnlatched(MoveView drawSlash) {
        return drawSlash.phase() != ActionPhase.WINDUP || drawSlash.phaseTicks() >= Moment.DRAW_SLASH_CLICK_SHARE * drawSlash.phaseLengthTicks();
    }

    private static Supplier<SoundEvent> slash(int step) {
        return AnubisSounds.SLASHES.get(Math.min(step, AnubisSounds.SLASHES.size() - 1));
    }

    /** Whether the stroke is now, and was not before, so near. */
    private static boolean comesWithin(float ticks, @Nullable MoveView before, MoveView now) {
        return now.phase() != ActionPhase.RECOVERY && ticksToCut(now) <= ticks && (before == null || ticksToCut(before) > ticks);
    }

    private static float ticksToCut(MoveView move) {
        return move.phase() == ActionPhase.WINDUP ? move.phaseLengthTicks() - move.phaseTicks() : 0;
    }

    /** A stroke of this body has cut somebody in this tick, as far as this client has been told. */
    static boolean hasJustHit(LivingEntity body) {
        return !body.level().getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(HIT_WITHIN_BLOCKS), being -> {
            DamageSource last = being.hurtTime > 0 && being.hurtTime >= being.hurtDuration - 1 ? being.getLastDamageSource() : null;
            return last != null && last.getEntity() == body && being != body;
        }).isEmpty();
    }

    static void hits(LivingEntity body) {
        play(body, AnubisSounds.HIT, 0.9F, vary(body, pitch(body)));
    }

    // -- How it is played -------------------------------------------------------------------------------------------------------------

    /** Of a scabbard: only from somebody who has one. A creature has the blade out from its first moment with it. */
    private static void scabbard(LivingEntity body, Supplier<SoundEvent> sound, float volume, float pitch) {
        InteractionHand hand = body instanceof Mob ? null : SwordHand.ofAnyBlade(body);
        if (hand != null && Hosts.kindOf(body.getItemInHand(hand)).hasScabbard()) {
            play(body, sound, volume, pitch);
        }
    }

    /** They have jumped aside: what is under their feet says it. */
    private static void footOf(LivingEntity body) {
        BlockState ground = body.level().getBlockState(body.getOnPos());
        if (!ground.isAir()) {
            SoundType type = ground.getSoundType(body.level(), body.getOnPos(), body);
            play(body, type::getStepSound, 0.6F * type.getVolume(), vary(body, 1.1F * type.getPitch()));
        }
    }

    /** It ends when the two come apart, whoever pulls them. */
    private static void crossing(LivingEntity body, Mood mood) {
        if (canBeHeard(body)) {
            Minecraft.getInstance().getSoundManager().play(new EntityStoppableSoundInstance(AnubisSounds.CROSSING.get(), body.getSoundSource(), 1, 1,
                    false, body, body.getRandom().nextLong(), () -> mood.since(Moment.CROSSING, 0) < 0, CROSSING_FADES_TICKS));
        }
    }

    private static void play(LivingEntity body, Supplier<SoundEvent> sound, float volume, float pitch) {
        if (canBeHeard(body)) {
            body.level().playLocalSound(body, sound.get(), body.getSoundSource(), volume, pitch);
        }
    }

    private static boolean canBeHeard(LivingEntity body) {
        return !(body instanceof StandEntity stand) || ClientGlobals.canHearStand(stand);
    }

    private static float pitch(LivingEntity body) {
        InteractionHand hand = SwordHand.ofAnyBlade(body);
        ItemStack blade = hand == null ? ItemStack.EMPTY : body.getItemInHand(hand);
        return !blade.isEmpty() && Hosts.partOf(blade) != SwordPart.WHOLE ? STUMP_PITCH : 1;
    }

    private static float vary(LivingEntity body, float pitch) {
        return pitch * Mth.randomBetween(body.getRandom(), 0.95F, 1.05F);
    }
}
