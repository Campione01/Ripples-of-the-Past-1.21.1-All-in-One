package rotp.addons.bdth.ability;

import java.util.UUID;

import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.addons.bdth.room.GhostCracks;
import rotp.addons.bdth.room.GhostRoomService;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.subsystems.target.ActionTarget;

/** Into the room through a crack within 3 blocks, or out of it from inside. */
public final class EnterRoomAbility extends GhostAbility {
    public static final int COOLDOWN = 40;

    public EnterRoomAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, COOLDOWN);
    }

    @Override
    protected ConditionCheck checkGhostConditions(LivingEntity user, ActionTarget target) {
        if (!(user instanceof Player player)) {
            return ConditionCheck.NEGATIVE;
        }
        if (GhostUtil.isInGhostRoom(user)) {
            return ConditionCheck.POSITIVE;
        }
        boolean hasCrack = GhostRoomService.findCrackNear(player, player.getUUID(), GhostRoomService.CRACK_REACH) != null;
        if (!hasCrack) {
            hasCrack = user instanceof ServerPlayer serverPlayer
                    ? GhostRoomService.findEnterableCrack(serverPlayer, GhostRoomService.CRACK_REACH) != null
                    : GhostRoomService.findAnyCrackNear(player, GhostRoomService.CRACK_REACH) != null;
        }
        return hasCrack ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("bdth_no_crack");
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide() || !(user instanceof ServerPlayer player)) {
            return;
        }
        if (GhostUtil.isInGhostRoom(player)) {
            GhostRoomService.leave(player, Direction.SOUTH);
            return;
        }
        GhostCrackEntity crack = GhostRoomService.findCrackNear(player, player.getUUID(), GhostRoomService.CRACK_REACH);
        if (crack == null || !GhostCracks.isActiveCrack(crack)) {
            crack = GhostRoomService.findEnterableCrack(player, GhostRoomService.CRACK_REACH);
        }
        UUID owner = crack != null ? crack.getOwnerId() : null;
        if (owner != null && GhostCracks.isActiveCrack(crack) && GhostRoomService.canEnter(player.server, owner, player)) {
            GhostRoomService.enter(player, owner, crack);
        }
        else {
            player.displayClientMessage(Component.translatable("message.burningdownthehouse.crack_unknown"), true);
        }
    }

    @Override
    public Component getName(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        return user != null && GhostUtil.isInGhostRoom(user) ? abilityName(context, ".leave") : super.getName(context);
    }
}
