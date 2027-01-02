package rotp.addons.ger.evolution;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.evolution.GerEvolutionRise.Rise;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.init.ModItems;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mixin.entity_like_player.npc.LivingEntityAccessor;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser.Rotations;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.ItemUtil;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class GerEvolutionService {
    private static final ResourceLocation LOCK = GoldExperienceRequiemAddon.id("evolution");
    private static final int SYNC_INTERVAL = 10;
    /** Vanilla's after every blow. */
    private static final int BLOW_COOLDOWN_TICKS = 20;
    private static final Set<ServerPlayer> PENDING_EJECTS = Collections.newSetFromMap(new WeakHashMap<>());
    // The lock survives a player rewind on the Stand. A restored hand holds a different stack.
    private static final Map<StandEntity, ItemStack> DISPLAY_ARROWS = new WeakHashMap<>();

    public enum Interruption { DEATH, STAND_CHANGED, SPECTATOR, NULLIFIED, LOGOUT, DIMENSION }

    private GerEvolutionService() {}

    public static boolean evolving(LivingEntity user) {
        return user instanceof Player player && GoldExperienceRequiemAddon.playerState(player).isEvolving();
    }

    /** Called after the readiness and uniqueness checks. */
    public static boolean start(ServerPlayer player, StandPower power, GerPlayerState state, InteractionHand hand) {
        if (state.hasEmbeddedArrow()) {
            ItemStack stale = state.takeEmbeddedArrow();
            ItemUtil.giveItemTo(player, stale, true);
        }
        ItemStack stack = player.getItemInHand(hand);
        state.keepEvolutionArrow(stack.copyWithCount(1), hand);
        stack.split(1);
        StandEntity ge = summonGoldExperience(player, power);
        if (ge != null) {
            keepStandOut(player, ge);
            GoldExperienceRequiemGameEvents.interruptAction(player);
            GoldExperienceRequiemGameEvents.interruptAction(ge);
        }
        if (ge == null || !lockArrow(player, ge, state)) {
            giveArrowBack(player, state, state.takeEvolutionArrow());
            message(player, "geraddon.evolution.failed");
            return false;
        }
        int duration = state.hasEvolved() ? GerEvolutionTimeline.REPEAT_TOTAL : GerEvolutionTimeline.TOTAL;
        state.beginEvolution(duration, player.level().getGameTime());
        if (!state.hasEvolved()) {
            play(player, GoldExperienceRequiemAddon.GER_EVOLUTION_VOICELINE1.get());
        }
        sync(player);
        return true;
    }

    public static void tick(ServerPlayer player) {
        if (PENDING_EJECTS.remove(player)) {
            eject(player);
        }
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        GerEvolutionRise.clearLeftovers(player, state);
        if (!state.isEvolving()) {
            releaseRewoundStand(player);
            return;
        }
        if (TimeStopState.shouldFreezeOnServer(player)) {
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
            if (state.hasEvolved() && tick == GerEvolutionTimeline.SHATTER && ge != null) {
                state.setRepeatEntrance(whereItStands(player, ge));
            }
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
            case GerEvolutionTimeline.END_SOUND ->
                    play(player, GoldExperienceRequiemAddon.GER_EVOLUTION_END.get());
            default -> {}
        }
        boolean riseChanged = !state.hasEvolved() && GerEvolutionRise.tick(player, state);
        if (state.evolutionRemaining() == 0) {
            complete(player, true);
        }
        else if (riseChanged || state.hasEvolved() || tick % SYNC_INTERVAL == 0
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

    /** A repeat's picture ends where Gold Experience last stood: nobody leaves the ground in it. */
    private static GerEvolutionEntrance whereItStands(ServerPlayer player, StandEntity ge) {
        // It last followed a user who may have walked on since.
        ge.updatePosition(player);
        return new GerEvolutionEntrance(ge.position().subtract(player.position()), ge.getYRot(), player.getY(), false);
    }

    private static boolean ownsEvolutionHand(StandEntity ge, GerPlayerState state) {
        InteractionHand hand = state.evolutionHand();
        return hand != null && LOCK.equals(StandHeldItemLocks.owner(ge, hand));
    }

    private static boolean lockArrow(ServerPlayer player, StandEntity ge, GerPlayerState state) {
        InteractionHand hand = ge.getMainArm() == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack displaced = ge.getItemInHand(hand);
        boolean replacingDisplay = LOCK.equals(StandHeldItemLocks.owner(ge, hand))
                && ItemStack.matches(displaced, state.peekEvolutionArrow());
        if (!StandHeldItemLocks.lock(ge, hand, LOCK)) {
            return false;
        }
        ItemStack display = state.peekEvolutionArrow().copy();
        if (!StandHeldItemLocks.set(ge, hand, LOCK, display)) {
            StandHeldItemLocks.unlock(ge, hand, LOCK);
            return false;
        }
        DISPLAY_ARROWS.put(ge, display);
        state.setEvolutionHand(hand);
        if (!replacingDisplay && !displaced.isEmpty()) {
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
                DISPLAY_ARROWS.remove(ge);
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
            end(player, state, power, Outcome.RETURNED);
            message(player, "geraddon.evolution.failed");
            return;
        }
        hideGoldExperience(player, power, power.getSummonedStandEntity(), state);
        StandInstance replacement = new StandInstance(GoldExperienceRequiemAddon.GER_STAND.get());
        copyParts(current, replacement);
        state.handOverLooks(current, replacement);
        StandPowerTransitions.Result result = StandPowerTransitions.replace(power, current.getStandId(), replacement,
                new TransitionContext(LOCK, player));
        ItemStack arrow = state.takeEvolutionArrow();
        boolean first = !state.hasEvolved();
        Rise rise = state.rise();
        GerEvolutionEntrance entrance = first ? GerEvolutionRise.entrance(player, rise) : state.repeatEntrance();
        if (first) {
            GerEvolutionRise.letGo(player, state);
            GerEvolutionRise.sinkSlowly(player);
        }
        if (!result.applied()) {
            giveArrowBack(player, state, arrow);
            state.endEvolution(Outcome.RETURNED);
            if (summonGer) {
                ModStands.GOLD_EXPERIENCE.get().summon(player, power);
            }
            player.displayClientMessage(StandUniquenessApi.refusal(player, replacement.getStandId())
                    .orElseGet(() -> Component.translatable(onLoan(power)
                            ? "geraddon.evolution.loan" : "geraddon.evolution.veto")), true);
            sync(player);
            return;
        }
        state.embedArrow(arrow);
        state.endEvolution(Outcome.COMPLETED);
        // While Requiem is out her user's own blows pass the cooldown that this one hides in.
        takePointOfHealth(player);
        if (summonGer && player.isAlive()) {
            GoldExperienceRequiemAddon.GER_STAND.get().summon(player, power, stand -> {
                if (entrance != null && stand instanceof GerStandEntity requiem) {
                    requiem.appearAt(player, entrance);
                }
            }, true);
        }
        if (first) {
            player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE,
                    GoldExperienceRequiemGameEvents.EVOLUTION_RESOLVE_TICKS, 5, false, false, true));
        }
        sync(player);
    }

    /**
     * One point of damage by the player's own blow, which nobody sees or hears. Within the cooldown of a blow before it a
     * blow deals what it has beyond that one and gives no sign: here the one before it was of nothing.
     */
    private static void takePointOfHealth(ServerPlayer player) {
        int cooldown = player.invulnerableTime;
        float lastHurt = player.lastHurt;
        player.invulnerableTime = BLOW_COOLDOWN_TICKS;
        player.lastHurt = 0.0F;
        if (!player.hurt(player.damageSources().playerAttack(player), 1.0F)) {
            player.invulnerableTime = cooldown;
            player.lastHurt = lastHurt;
        }
        else if (player.isAlive()) {
            // Their own client takes a fall in the health packet for a blow (LocalPlayer.hurtTo), but not one in the entity data.
            player.connection.send(new ClientboundSetEntityDataPacket(player.getId(), List.of(
                    SynchedEntityData.DataValue.create(LivingEntityAccessor.jojo_ripples$healthData(), player.getHealth()))));
        }
    }

    private static void copyParts(StandInstance current, StandInstance replacement) {
        EnumSet<StandPart> parts = current.getAllParts();
        for (StandPart part : StandPart.values()) {
            if (!parts.contains(part)) {
                replacement.removePart(part);
            }
        }
    }

    public static boolean onLoan(StandPower power) {
        return StandPowerTransitions.isTemporaryLoanActive(power, power.temporaryLoanId());
    }

    /** While a Stand is lent to the player, their own is the one kept for them. */
    private static boolean ownsRequiem(@Nullable StandPower power) {
        if (power == null) {
            return false;
        }
        ResourceLocation kept = power.reservedStandDuringLoan();
        ResourceLocation own = kept != null ? kept
                : power.getStandInstance().map(StandInstance::getStandId).orElse(null);
        return GoldExperienceRequiemAddon.GER_STAND.getId().equals(own);
    }

    /**
     * The press of Eject the Arrow: refused here as ever, but the change back to Gold Experience waits for the player's next
     * tick. The press is replayed to the players tracking the user as soon as this returns, and they look the ability up by
     * name in the user's Stand as they hold it then; changing the Stand first left them without it.
     */
    public static boolean requestEject(ServerPlayer player) {
        if (!canEject(player)) {
            return false;
        }
        PENDING_EJECTS.add(player);
        return true;
    }

    private static boolean canEject(ServerPlayer player) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        if (state.isEvolving()) {
            message(player, "geraddon.evolution.in_progress");
            return false;
        }
        StandPower power = StandPower.get(player);
        StandInstance current = power != null ? power.getStandInstance().orElse(null) : null;
        if (current == null || current.getStandType() != GoldExperienceRequiemAddon.GER_STAND.get()) {
            return false;
        }
        if (onLoan(power)) {
            message(player, "geraddon.evolution.loan");
            return false;
        }
        if (!state.hasEmbeddedArrow()) {
            message(player, "geraddon.evolution.no_arrow");
            return false;
        }
        // Checked again on the tick that carries the press out: the player may have died or been stopped since.
        return player.isAlive() && !GoldExperienceRequiemAddon.livingState(player).undieActive()
                && power.canUsePower() && !TimeStopState.shouldFreezeOnServer(player)
                && !GoldExperienceRequiemGameEvents.actionsDisabled(player);
    }

    public static boolean eject(ServerPlayer player) {
        if (!canEject(player)) {
            return false;
        }
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        StandPower power = StandPower.get(player);
        StandInstance current = power.getStandInstance().orElseThrow();
        boolean summoned = power.isSummoned();
        StandInstance ge = new StandInstance(ModStands.GOLD_EXPERIENCE.get());
        copyParts(current, ge);
        state.handOverLooks(current, ge);
        var result = StandPowerTransitions.replace(power, current.getStandId(), ge,
                new TransitionContext(GoldExperienceRequiemAddon.id("arrow_eject"), player));
        if (!result.applied()) {
            message(player, "geraddon.evolution.veto");
            return false;
        }
        ItemUtil.giveItemTo(player, state.takeEmbeddedArrow(), true);
        if (summoned) {
            ModStands.GOLD_EXPERIENCE.get().summon(player, power);
        }
        sync(player);
        return true;
    }

    public static void interrupt(ServerPlayer player, Interruption reason) {
        PENDING_EJECTS.remove(player);
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        if (!state.isEvolving()) {
            return;
        }
        if (GerEvolutionTimeline.committed(state.evolutionElapsed())
                && (reason == Interruption.LOGOUT || reason == Interruption.DIMENSION)) {
            complete(player, false);
            return;
        }
        end(player, state, StandPower.get(player), Outcome.RETURNED);
        if (reason != Interruption.LOGOUT) {
            message(player, "geraddon.evolution.returned");
        }
    }

    public static void settleLogin(ServerPlayer player) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        // Asked before the evolution below ends: that one puts its own arrow into the Stand.
        if (state.takeFromR774() && ownsRequiem(StandPower.get(player))) {
            state.embedArrow(new ItemStack(ModItems.STAND_ARROW_BEETLE.get()));
            sync(player);
        }
        if (state.isEvolving()) {
            if (GerEvolutionTimeline.committed(state.evolutionElapsed())) {
                complete(player, false);
            }
            else {
                end(player, state, StandPower.get(player), Outcome.RETURNED);
            }
        }
    }

    public static void rewind(RewindAppliedEvent event) {
        for (ServerPlayer player : event.getLevel().players()) {
            if (event.isExcluded(player) || !event.getRegion().intersects(player.getBoundingBox())) {
                continue;
            }
            GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
            if (!state.isEvolving()) {
                // A logout before the next tick would discard the restored item in a locked hand.
                releaseRewoundStand(player);
                continue;
            }
            if (state.evolutionStartGameTime() > event.getRewindPoint()) {
                end(player, state, StandPower.get(player), Outcome.REWOUND);
            }
            else if (state.rise() != null) {
                // The rewind has put the user elsewhere.
                GerEvolutionRise.letGo(player, state);
                sync(player);
            }
        }
    }

    private static void releaseRewoundStand(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        StandEntity ge = power != null ? power.getSummonedStandEntity() : null;
        if (ge != null && ModStands.GOLD_EXPERIENCE.get().getId().equals(ge.getStandType())) {
            ItemStack display = DISPLAY_ARROWS.remove(ge);
            boolean unlocked = false;
            for (InteractionHand hand : InteractionHand.values()) {
                if (ge.getItemInHand(hand) == display) {
                    StandHeldItemLocks.set(ge, hand, LOCK, ItemStack.EMPTY);
                }
                unlocked |= StandHeldItemLocks.unlock(ge, hand, LOCK);
            }
            if (unlocked) {
                ge.offsetFromUser.resetToIdle();
                ge.offsetFromUser.syncToTracking();
            }
        }
    }

    private static void end(ServerPlayer player, GerPlayerState state, @Nullable StandPower power,
            Outcome outcome) {
        releaseStand(power != null ? power.getSummonedStandEntity() : null, state);
        ItemStack arrow = state.takeEvolutionArrow();
        if (outcome == Outcome.RETURNED) {
            giveArrowBack(player, state, arrow);
        }
        GerEvolutionRise.letGo(player, state);
        state.endEvolution(outcome);
        sync(player);
    }

    /** Into the hand it came from, else into the pack, else to their feet. */
    private static void giveArrowBack(ServerPlayer player, GerPlayerState state, ItemStack arrow) {
        InteractionHand hand = state.evolutionArrowHand();
        if (player.getItemInHand(hand).isEmpty()) {
            player.setItemInHand(hand, arrow);
        }
        else {
            ItemUtil.giveItemTo(player, arrow, true);
        }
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
