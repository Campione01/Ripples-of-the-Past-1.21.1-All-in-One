package rotp.addons.tusk.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskLoveTrain;
import rotp.addons.tusk.compat.TuskLoveTrainBreachEvent;
import rotp.addons.tusk.compat.TuskLoveTrainBreachEvent.Stage;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.LoveTrainBreachTiming;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

final class LoveTrainBreach {
    private final TuskEntity stand;
    private Player victim;
    private Entity carrier;
    private boolean opened;
    private boolean execution;
    private boolean chomimi;
    private Followup followup;

    LoveTrainBreach(TuskEntity stand) {
        this.stand = stand;
    }

    boolean begin(Entity shot, Player target) {
        LivingEntity user = stand.getUser();
        if (!TuskLoveTrain.available() || stand.level().isClientSide() || user == null
                || !TuskLoveTrain.active(target) || TuskLoveTrain.staged(target) || !stand.carriesNail(shot)) {
            return false;
        }

        Vec3 origin = target.position();
        Vec3 facing = shot.position().subtract(origin).multiply(1.0, 0.0, 1.0).normalize();
        if (facing.lengthSqr() < 1.0E-6) {
            facing = user.position().subtract(origin).multiply(1.0, 0.0, 1.0).normalize();
        }
        if (facing.lengthSqr() < 1.0E-6) {
            facing = Vec3.directionFromRotation(0.0F, target.getYRot());
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-facing.x, facing.z));

        stand.getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        stand.endPerformPose();
        victim = target;
        carrier = shot;
        execution = shot instanceof NailEntity nail && nail.isExecutionNail()
                || shot instanceof NailHoleEntity hole && hole.isExecutionNail();
        stand.breachSnapshot(target, origin, yaw, execution);
        stand.summonLockTicks = 0;

        TuskLoveTrain.summonDefender(target);
        follow();
        playVoice(target, TuskAddon.D4C_BREACH_START.get());
        emit(Stage.START, target, execution);
        return true;
    }

    void follow() {
        if (!hasVictim()) {
            return;
        }
        float yaw = stand.getBreachYaw();
        Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
        Vec3 origin = stand.getBreachOrigin();
        stand.setPos(origin.add(forward.scale(LoveTrainBreachTiming.standDistance(stand.getNailTicks()))));
        stand.setYRot(yaw + 180.0F);
        stand.setXRot(0.0F);
        stand.yBodyRot = stand.getYRot();
        stand.setYHeadRot(stand.getYRot());
        stand.setDeltaMovement(Vec3.ZERO);

        if (execution && TimeStopState.shouldFreezeOnServer(victim)) {
            return;
        }
        if (victim instanceof ServerPlayer player) {
            player.connection.teleport(origin.x, origin.y, origin.z, yaw, 0.0F);
        } else {
            victim.setPos(origin);
            victim.setYRot(yaw);
            victim.setXRot(0.0F);
        }
        victim.yBodyRot = yaw;
        victim.setYHeadRot(yaw);
        victim.setDeltaMovement(Vec3.ZERO);
        victim.fallDistance = 0.0F;
        victim.hurtMarked = true;

        StandEntity defender = TuskLoveTrain.defender(victim);
        if (defender != null) {
            defender.setYRot(yaw);
            defender.yBodyRot = yaw;
            defender.setYHeadRot(yaw);
        }
    }

    void tick(int age) {
        if (!(stand.level() instanceof ServerLevel level) || !hasVictim() || !opened && !TuskLoveTrain.active(victim)) {
            stand.cancelNailAssault();
            return;
        }

        follow();
        if (age >= LoveTrainBreachTiming.CHOMIMI && !chomimi) {
            chomimi = true;
            playVoice(stand, TuskAddon.TUSK_BREACH_CHOMIMI.get());
        }
        if (age >= LoveTrainBreachTiming.OPEN && !opened) {
            if (!TuskLoveTrain.open(level, victim, stand)) {
                stand.cancelNailAssault();
                return;
            }
            opened = true;
            emit(Stage.OPEN, victim, execution);
        }
        if (age >= LoveTrainBreachTiming.END && victim != null) {
            complete();
        }
    }

    private boolean hasVictim() {
        return victim != null && victim.isAlive() && !victim.isRemoved() && victim.level() == stand.level();
    }

    private void complete() {
        Player target = victim;
        Entity shot = carrier;
        boolean special = execution;
        emit(Stage.COMPLETE, target, special);
        if (victim != target) {
            return;
        }

        resetStage();
        if (stand.resumeAfterBreach(shot, target, special)) {
            followup = new Followup(target, special);
        } else {
            end(target, special);
        }
    }

    private void resetStage() {
        victim = null;
        carrier = null;
        opened = false;
        execution = false;
        chomimi = false;
    }

    void clear() {
        if (victim == null) {
            return;
        }
        Player target = victim;
        boolean special = execution;
        resetStage();
        emit(Stage.CANCEL, target, special);
    }

    void followupEnded(boolean endDefenderLoveTrain) {
        Followup ended = followup;
        followup = null;
        if (ended != null) {
            if (endDefenderLoveTrain) {
                end(ended.victim(), ended.execution());
            } else {
                emit(Stage.END, ended.victim(), ended.execution());
            }
        }
    }

    private void end(Player target, boolean special) {
        TuskLoveTrain.end(target);
        emit(Stage.END, target, special);
    }

    private void emit(Stage stage, Player target, boolean special) {
        NeoForge.EVENT_BUS.post(new TuskLoveTrainBreachEvent(stand, target, stage, special));
    }

    private static void playVoice(LivingEntity speaker, SoundEvent voice) {
        TuskState state = TuskAddon.state(speaker);
        HoleBodyEntity body = state != null && state.holes().active() ? state.holes().projection() : null;
        speaker.level().playSound(null, body == null ? speaker : body, voice, SoundSource.VOICE, 1.0F, 1.0F);
    }

    private record Followup(Player victim, boolean execution) {}
}
