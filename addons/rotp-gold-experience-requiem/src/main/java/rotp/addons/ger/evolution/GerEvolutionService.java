package rotp.addons.ger.evolution;

import java.util.EnumSet;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.entity.GerFieldEntity;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser.Rotations;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.ItemUtil;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class GerEvolutionService {
    private static final ResourceLocation LOCK = GoldExperienceRequiemAddon.id("evolution");
    private static final int SYNC_INTERVAL = 10;
    private static final int SLOW_FALLING_TICKS = 100;

    public enum Interruption { DEATH, STAND_CHANGED, SPECTATOR, NULLIFIED, LOGOUT, DIMENSION }

    private GerEvolutionService() {}

    public static boolean evolving(LivingEntity user) {
        return user instanceof Player player && GoldExperienceRequiemAddon.playerState(player).isEvolving();
    }

    /** Called after the readiness and uniqueness checks. */
    public static boolean start(ServerPlayer player, StandPower power, GerPlayerState state, ItemStack stack) {
        state.keepEvolutionArrow(stack.copyWithCount(1));
        stack.split(1);
        StandEntity ge = summonGoldExperience(player, power);
        if (ge != null) {
            keepStandOut(player, ge);
            GoldExperienceRequiemGameEvents.interruptAction(player);
            GoldExperienceRequiemGameEvents.interruptAction(ge);
        }
        if (ge == null || !lockArrow(player, ge, state)) {
            ItemUtil.giveItemTo(player, state.takeEvolutionArrow(), true);
            message(player, "geraddon.evolution.failed");
            return false;
        }
        state.beginEvolution(GerEvolutionTimeline.TOTAL, player.level().getGameTime());
        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, GerEvolutionTimeline.TOTAL, 0, false, false, true));
        play(player, GoldExperienceRequiemAddon.GER_EVOLUTION_VOICELINE1.get());
        sync(player);
        return true;
    }

    public static void tick(ServerPlayer player) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        if (!state.isEvolving() || TimeStopState.shouldFreezeOnServer(player)) {
            return;
        }
        StandPower power = StandPower.get(player);
        Interruption interruption = interruption(player, power);
        if (interruption != null) {
            interrupt(player, interruption);
            return;
        }

        state.advanceEvolution();
        int tick = state.evolutionElapsed();
        StandEntity ge = power.getSummonedStandEntity();
        if (tick < GerEvolutionTimeline.SHATTER) {
            ge = summonGoldExperience(player, power);
            if (ge == null || tick < GerEvolutionTimeline.ABSORB
                    && !ownsEvolutionHand(ge, state) && !lockArrow(player, ge, state)) {
                interrupt(player, Interruption.NULLIFIED);
                return;
            }
            keepStandOut(player, ge);
            if (tick >= GerEvolutionTimeline.MOVE_TO_FRONT) {
                moveToFront(ge);
            }
        }
        else if (tick < GerEvolutionTimeline.TOTAL && (tick == GerEvolutionTimeline.SHATTER || ge != null)) {
            hideGoldExperience(player, power, ge, state);
        }

        switch (tick) {
            case GerEvolutionTimeline.IMPACT ->
                    player.serverLevel().playSound(null, ge.getX(), ge.getY(), ge.getZ(),
                            GoldExperienceRequiemAddon.GER_EVOLUTION_INSERT.get(), SoundSource.PLAYERS, 1F, 1F);
            case GerEvolutionTimeline.ABSORB -> {
                InteractionHand hand = state.evolutionHand();
                if (hand != null) {
                    StandHeldItemLocks.set(ge, hand, LOCK, ItemStack.EMPTY);
                }
            }
            case GerEvolutionTimeline.VOICE_2 ->
                    play(player, GoldExperienceRequiemAddon.GER_EVOLUTION_VOICELINE2.get());
            case GerEvolutionTimeline.EFFECTS ->
                    player.serverLevel().addFreshEntity(new GerFieldEntity(player, GerFieldEntity.EVOLUTION, 2.5F,
                            GoldExperienceRequiemGameEvents.EVOLUTION_VFX_DURATION_TICKS));
            case GerEvolutionTimeline.END_SOUND ->
                    play(player, GoldExperienceRequiemAddon.GER_EVOLUTION_END.get());
            default -> {}
        }
        if (state.evolutionRemaining() == 0) {
            complete(player, true);
        }
        else if (tick % SYNC_INTERVAL == 0
                || tick == GerEvolutionTimeline.MOVE_TO_FRONT || tick == GerEvolutionTimeline.IMPACT
                || tick == GerEvolutionTimeline.ABSORB || tick == GerEvolutionTimeline.VOICE_2
                || tick == GerEvolutionTimeline.SHATTER || tick == GerEvolutionTimeline.EFFECTS
                || tick == GerEvolutionTimeline.END_SOUND) {
            sync(player);
        }
    }

    @Nullable
    private static Interruption interruption(ServerPlayer player, @Nullable StandPower power) {
        if (!player.isAlive() || GoldExperienceRequiemAddon.livingState(player).undieActive()) {
            return Interruption.DEATH;
        }
        if (power == null || !power.hasPower() || power.getPowerType() != ModStands.GOLD_EXPERIENCE.get()) {
            return Interruption.STAND_CHANGED;
        }
        if (player.isSpectator()) {
            return Interruption.SPECTATOR;
        }
        if (GoldExperienceRequiemGameEvents.actionsDisabled(player) || !power.canUsePower()) {
            return Interruption.NULLIFIED;
        }
        return null;
    }

    @Nullable
    private static StandEntity summonGoldExperience(ServerPlayer player, StandPower power) {
        if (!power.isSummoned()) {
            ModStands.GOLD_EXPERIENCE.get().summon(player, power);
        }
        return power.getSummonedStandEntity();
    }

    private static void keepStandOut(ServerPlayer player, StandEntity ge) {
        if (ge.isArmsOnlyMode()) {
            ge.setArmsOnlyMode(false);
        }
        if (ge.isManuallyControlled()) {
            StandEntityManualControlToggle.off(player.level(), ge, false);
        }
        var action = ge.getCurStandAction();
        if (ge.isBeingRetracted() || action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get()) {
            ge.stopRetraction();
        }
    }

    private static void moveToFront(StandEntity ge) {
        Vec3 front = new Vec3(0, ge.Y_OFFSET, GerEvolutionTimeline.STAND_FRONT_DISTANCE);
        if (!front.equals(ge.offsetFromUser.getRelativeOffset()) || ge.offsetFromUser.getRotations() != Rotations.HEAD) {
            ge.offsetFromUser.setOffset(front, Rotations.HEAD, false);
            ge.offsetFromUser.syncToTracking();
        }
    }

    private static boolean ownsEvolutionHand(StandEntity ge, GerPlayerState state) {
        InteractionHand hand = state.evolutionHand();
        return hand != null && LOCK.equals(StandHeldItemLocks.owner(ge, hand));
    }

    private static boolean lockArrow(ServerPlayer player, StandEntity ge, GerPlayerState state) {
        InteractionHand hand = ge.getMainArm() == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (!StandHeldItemLocks.lock(ge, hand, LOCK)) {
            return false;
        }
        ItemStack displaced = ge.getItemInHand(hand);
        if (!StandHeldItemLocks.set(ge, hand, LOCK, state.peekEvolutionArrow().copy())) {
            StandHeldItemLocks.unlock(ge, hand, LOCK);
            return false;
        }
        state.setEvolutionHand(hand);
        if (!displaced.isEmpty()) {
            InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            if (ge.getItemInHand(other).isEmpty() && !StandHeldItemLocks.isLocked(ge, other)) {
                ge.setItemInHand(other, displaced);
            }
            else {
                ItemUtil.giveItemTo(player, displaced, true);
            }
        }
        return true;
    }

    private static void releaseStand(@Nullable StandEntity ge, GerPlayerState state) {
        InteractionHand hand = state.evolutionHand();
        if (ge != null && ModStands.GOLD_EXPERIENCE.get().getId().equals(ge.getStandType())) {
            if (hand != null) {
                StandHeldItemLocks.set(ge, hand, LOCK, ItemStack.EMPTY);
                StandHeldItemLocks.unlock(ge, hand, LOCK);
            }
            ge.offsetFromUser.resetToIdle();
            ge.offsetFromUser.syncToTracking();
        }
        state.setEvolutionHand(null);
    }

    private static void hideGoldExperience(ServerPlayer player, StandPower power, @Nullable StandEntity ge,
            GerPlayerState state) {
        releaseStand(ge, state);
        if (ge != null) {
            ModStands.GOLD_EXPERIENCE.get().forceUnsummon(player, power);
        }
    }

    private static void complete(ServerPlayer player, boolean summonGer) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        StandPower power = StandPower.get(player);
        StandInstance current = power != null ? power.getStandInstance().orElse(null) : null;
        if (current == null || current.getStandType() != ModStands.GOLD_EXPERIENCE.get()) {
            end(player, state, power, Outcome.SPENT, true);
            message(player, "geraddon.evolution.failed");
            return;
        }
        hideGoldExperience(player, power, power.getSummonedStandEntity(), state);
        StandInstance replacement = new StandInstance(GoldExperienceRequiemAddon.GER_STAND.get());
        EnumSet<StandPart> parts = current.getAllParts();
        for (StandPart part : StandPart.values()) {
            if (!parts.contains(part)) {
                replacement.removePart(part);
            }
        }
        StandPowerTransitions.Result result = StandPowerTransitions.replace(power, current.getStandId(), replacement);
        ItemStack arrow = state.takeEvolutionArrow();
        finishMovementEffects(player);
        if (!result.applied()) {
            if (result.status() == StandPowerTransitions.Status.VETOED
                    && !StandUniquenessApi.canPlayerGain(player, replacement.getStandId())) {
                ItemUtil.giveItemTo(player, arrow, true);
                state.endEvolution(Outcome.RETURNED);
                if (summonGer) {
                    ModStands.GOLD_EXPERIENCE.get().summon(player, power);
                }
                player.displayClientMessage(StandUniquenessApi.refusal(player, replacement.getStandId())
                        .orElseGet(() -> Component.translatable("geraddon.evolution.failed")), true);
            }
            else {
                state.endEvolution(Outcome.SPENT);
                message(player, "geraddon.evolution.failed");
            }
            sync(player);
            return;
        }
        state.endEvolution(Outcome.COMPLETED);
        if (summonGer) {
            GoldExperienceRequiemAddon.GER_STAND.get().summon(player, power);
        }
        player.hurt(player.damageSources().playerAttack(player), 1.0F);
        player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE,
                GoldExperienceRequiemGameEvents.EVOLUTION_RESOLVE_TICKS, 5, false, false, true));
        message(player, "geraddon.evolution.complete");
        sync(player);
    }

    public static void interrupt(ServerPlayer player, Interruption reason) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        if (!state.isEvolving()) {
            return;
        }
        StandPower power = StandPower.get(player);
        if (!GerEvolutionTimeline.committed(state.evolutionElapsed())) {
            end(player, state, power, Outcome.RETURNED, true);
            if (reason != Interruption.LOGOUT) {
                message(player, "geraddon.evolution.returned");
            }
        }
        else if (reason == Interruption.LOGOUT || reason == Interruption.DIMENSION) {
            complete(player, false);
        }
        else {
            end(player, state, power, Outcome.SPENT, reason != Interruption.DEATH);
            if (reason != Interruption.DEATH) {
                message(player, "geraddon.evolution.spent");
            }
        }
    }

    public static void settleLogin(ServerPlayer player) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        if (state.isEvolving()) {
            if (GerEvolutionTimeline.committed(state.evolutionElapsed())) {
                complete(player, false);
            }
            else {
                end(player, state, StandPower.get(player), Outcome.RETURNED, true);
            }
        }
    }

    public static void rewind(RewindAppliedEvent event) {
        for (ServerPlayer player : event.getLevel().players()) {
            if (event.isExcluded(player) || !event.getRegion().intersects(player.getBoundingBox())) {
                continue;
            }
            GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
            if (state.isEvolving() && state.evolutionStartGameTime() > event.getRewindPoint()) {
                end(player, state, StandPower.get(player), Outcome.REWOUND, true);
            }
        }
    }

    private static void end(ServerPlayer player, GerPlayerState state, @Nullable StandPower power,
            Outcome outcome, boolean finishMovement) {
        releaseStand(power != null ? power.getSummonedStandEntity() : null, state);
        ItemStack arrow = state.takeEvolutionArrow();
        if (outcome == Outcome.RETURNED) {
            ItemUtil.giveItemTo(player, arrow, true);
        }
        if (finishMovement) {
            finishMovementEffects(player);
        }
        state.endEvolution(outcome);
        sync(player);
    }

    private static void finishMovementEffects(ServerPlayer player) {
        player.removeEffect(MobEffects.LEVITATION);
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, false, false, true));
    }

    private static void sync(ServerPlayer player) {
        player.syncData(GoldExperienceRequiemAddon.PLAYER_STATE.get());
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key), true);
    }

    private static void play(ServerPlayer player, SoundEvent sound) {
        player.serverLevel().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1F, 1F);
    }
}
