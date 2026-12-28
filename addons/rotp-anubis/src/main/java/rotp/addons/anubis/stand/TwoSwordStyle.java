package rotp.addons.anubis.stand;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.core.impl.stands.silverchariot.SilverChariotSweepingAttackAbility.SweepingStrike;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

/**
 * What the user of Silver Chariot calls out when it has the sword beside its rapier: the whole line and the pose as an opening,
 * else the short cry. It is one more line of a character to the core: nobody says it who sneaks or cannot be seen, and each client
 * has its setting. One for each grip; server thread only.
 */
final class TwoSwordStyle {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, AnubisAddon.MOD_ID);
    private static final DeferredHolder<SoundEvent, SoundEvent> WHOLE_LINE =
            SOUNDS.register("polnareff_two_blades", SoundEvent::createVariableRangeEvent);
    /** The last words of it. */
    private static final DeferredHolder<SoundEvent, SoundEvent> SHORT_CRY =
            SOUNDS.register("polnareff_two_blades_short", SoundEvent::createVariableRangeEvent);

    private static final int WHOLE_LINE_AGAIN_AFTER_TICKS = 3 * 60 * 20;
    /** The core's own pause between two lines that are the same. */
    private static final int SHORT_CRY_AGAIN_AFTER_TICKS = 200;
    /** So long after any of these cries a stroke is made without one. */
    private static final int STROKES_STAY_SILENT_TICKS = 30 * 20;
    private static final double A_STEP_BLOCKS = 0.25;
    private static final double SAME_PLACE_BLOCKS = 0.001;

    /** Whose Stand the spirit itself calls and arms at this moment ({@link #bySpirit}). */
    @Nullable
    private static LivingEntity taken;

    private int strokesCryFromTick;
    @Nullable
    private EntityActionInstance lastStroke;
    private int poseUntilTick;
    private Vec3 userStoodAt = Vec3.ZERO;
    private Vec3 standStoodAt = Vec3.ZERO;

    /** Made when the Stand has just been given the sword: that is a cry by itself, or the Stand's name was. */
    private TwoSwordStyle(int now) {
        strokesCryFromTick = now + STROKES_STAY_SILENT_TICKS;
    }

    static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }

    private static TwoSwordStyle of(Grip grip, int now) {
        return grip.state(TwoSwordStyle.class, () -> new TwoSwordStyle(now));
    }

    private static int now(LivingEntity user) {
        return user.getServer().getTickCount();
    }

    // -- It gets the sword ------------------------------------------------------------------------------------------------

    /** Their Stand, whichever it is, has just been given the sword. */
    static void opens(LivingEntity user, StandEntity stand, Grip grip) {
        if (!SecondBlade.isBesideTheRapier(user, stand) || user.isShiftKeyDown()) {
            return;
        }
        int now = now(user);
        TwoSwordStyle style = of(grip, now);
        // Both take the place of what is just being said: mostly that is the name of the Stand they have called for this.
        if (JojoModUtil.sayVoiceLine(user, WHOLE_LINE, 1, 1, WHOLE_LINE_AGAIN_AFTER_TICKS, true)) {
            style.strikesThePose(user, stand, now);
        } else {
            JojoModUtil.sayVoiceLine(user, SHORT_CRY, 1, 1, SHORT_CRY_AGAIN_AFTER_TICKS, true);
        }
        style.strokesCryFromTick = now + STROKES_STAY_SILENT_TICKS;
    }

    /** Somebody calls Silver Chariot by its name as it comes. When it will have the sword at once, they cry for both blades instead. */
    static void onNameCalled(PlayLevelSoundEvent.AtPosition event, ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (!player.position().closerThan(event.getPosition(), SAME_PLACE_BLOCKS)) {
                continue;
            }
            if (player == taken) {
                event.setCanceled(true);
                return;
            }
            StandPower power = StandPower.get(player);
            if (SecondBlade.isSilverChariot(power) && StandHands.canHold(power) && OpenLoan.waitsForAStand(player)) {
                event.setSound(SHORT_CRY);
                return;
            }
        }
    }

    /** The spirit calls their Stand and gives it the sword: they do not say its name then, and it strikes no pose, for it fights at once. */
    static void bySpirit(LivingEntity user, Runnable act) {
        taken = user;
        try {
            act.run();
        } finally {
            taken = null;
        }
    }

    // -- It fights --------------------------------------------------------------------------------------------------------

    /** Once a tick while the Stand has the sword. */
    static void tick(Wielder wielder, StandEntity stand) {
        if (SecondBlade.isSilverChariot(stand)) {
            int now = now(wielder.holder());
            of(wielder.grip(), now).goesOn(wielder, stand, now);
        }
    }

    private void goesOn(Wielder wielder, StandEntity stand, int now) {
        LivingEntity user = wielder.holder();
        EntityActionInstance action = stand.getCurStandAction();
        if (action instanceof SweepingStrike && action != lastStroke) {
            lastStroke = action;
            if (now >= strokesCryFromTick && SecondBlade.isBesideTheRapier(user, stand) && Ability.sayShoutOf(action.ability, user, SHORT_CRY)) {
                strokesCryFromTick = now + STROKES_STAY_SILENT_TICKS;
            }
        }
        if (OpeningPose.isStruckBy(stand) && (now >= poseUntilTick || action != null || hasStepped(user, stand)
                || AnubisServices.moves().running(wielder) != null)) {
            OpeningPose.end(stand);
        }
    }

    // -- The pose ---------------------------------------------------------------------------------------------------------

    private void strikesThePose(LivingEntity user, StandEntity stand, int now) {
        if (user != taken && stand.getCurStandAction() == null && OpeningPose.canBeStruckBy(stand)) {
            poseUntilTick = now + OpeningPose.LASTS_TICKS;
            userStoodAt = user.position();
            standStoodAt = stand.position();
            OpeningPose.begin(stand);
        }
    }

    /** At its user's side it moves with every turn of their head; that is no step. */
    private boolean hasStepped(LivingEntity user, StandEntity stand) {
        return !user.position().closerThan(userStoodAt, A_STEP_BLOCKS)
                || stand.isManuallyControlled() && !stand.position().closerThan(standStoodAt, A_STEP_BLOCKS);
    }
}
