package rotp.addons.speedwagon.power;

import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

import rotp.addons.speedwagon.SpeedwagonAddon;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class SpeedwagonTeaching {
    private SpeedwagonTeaching() {}

    /** Whether a click of this player asks the other one to teach them, for the first time. Either side. */
    public static boolean asksToLearn(
            Player learner, Player teacher) {
        PlayerPower learnerPower = PlayerPower.get(learner);
        return learnerPower != null
                && learnerPower.canGetPower(
                        SpeedwagonAddon.SPEEDWAGON.get())
                && PlayerPower.getPowerData(
                        teacher, SpeedwagonAddon.SPEEDWAGON)
                        .filter(data -> !data.hasPendingLearner(
                                learner.getUUID()))
                        .isPresent();
    }

    /** Whether a click of this player teaches the other one, who has asked for it. Either side. */
    public static boolean teaches(
            Player teacher, Player learner) {
        return PlayerPower.getPowerData(
                teacher, SpeedwagonAddon.SPEEDWAGON)
                .filter(data -> data.hasPendingLearner(
                        learner.getUUID()))
                .isPresent();
    }

    /** Whether a click at this entity asks or teaches, for a Stand's arms' mode. Either side. */
    public static boolean answersClick(
            Player player, Entity target) {
        return !player.isShiftKeyDown()
                && target instanceof Player other
                && (asksToLearn(player, other)
                        || teaches(player, other));
    }

    public static boolean requestFromPlayer(
            ServerPlayer learner, LivingEntity teacher) {
        PlayerPower learnerPower = PlayerPower.get(learner);
        SpeedwagonData teacherData = PlayerPower.getPowerData(
                teacher, SpeedwagonAddon.SPEEDWAGON)
                .orElse(null);
        if (learnerPower == null
                || !learnerPower.canGetPower(
                        SpeedwagonAddon.SPEEDWAGON.get())
                || teacherData == null) {
            return false;
        }
        return teacherData.addPendingLearner(
                teacher, learner);
    }

    public static boolean teachPendingPlayer(
            LivingEntity teacher, ServerPlayer learner) {
        SpeedwagonData teacherData = PlayerPower.getPowerData(
                teacher, SpeedwagonAddon.SPEEDWAGON)
                .orElse(null);
        if (teacherData == null
                || !teacherData.hasPendingLearner(
                        learner.getUUID())) {
            return false;
        }
        teacherData.removePendingLearner(
                teacher, learner.getUUID());
        return grantPower(learner);
    }

    public static boolean grantFromInstructor(
            ServerPlayer learner) {
        return grantPower(learner);
    }

    private static boolean grantPower(ServerPlayer learner) {
        PlayerPower power =
                PowerClass.PLAYER_POWER.attachGet(learner);
        if (!power.trySetPowerType(
                SpeedwagonAddon.SPEEDWAGON.get())) {
            learner.displayClientMessage(
                    Component.translatable(
                            "rotp_sp.chat.message.cant_learn_sp"),
                    true);
            return false;
        }
        learner.sendSystemMessage(
                Component.translatable(
                        "rotp_sp.chat.message.learnt_sp"));
        return true;
    }
}
