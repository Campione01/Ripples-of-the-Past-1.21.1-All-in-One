package rotp.addons.bdth.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.data.GhostClientState;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.room.GhostRoomService;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.subsystems.target.ActionTarget;

/** Click another player to let him through the crack, or to take that back. */
public final class InviteAbility extends GhostAbility {
    public static final int COOLDOWN = 10;

    public InviteAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, COOLDOWN);
    }

    @Override
    protected ConditionCheck checkTarget(LivingEntity user, ActionTarget target) {
        ConditionCheck check = checkEntityTarget(user, target);
        if (!check.isPositive()) {
            return check;
        }
        Entity entity = target.getEntity();
        return entity instanceof Player && entity != user ? ConditionCheck.POSITIVE
                : ConditionCheck.createNegative("bdth_players_only");
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        ActionTarget target = serverTarget(level, user);
        if (target == null || !(user instanceof ServerPlayer owner) || !(target.getEntity() instanceof Player guest)) {
            return;
        }
        boolean invited = GhostUserData.get(owner).toggleInvited(guest.getUUID());
        owner.displayClientMessage(Component.translatable(invited ? "message.burningdownthehouse.invited"
                : "message.burningdownthehouse.uninvited", guest.getDisplayName()), true);
        if (invited) {
            guest.displayClientMessage(Component.translatable("message.burningdownthehouse.you_are_invited", owner.getDisplayName()), true);
        }
        GhostRoomService.syncInvitations(owner);
    }

    @Override
    public Component getName(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        if (user instanceof Player player) {
            Entity entity = aim(user).getEntity();
            if (entity != null) {
                boolean invited = player.level().isClientSide() ? GhostClientState.isInvited(entity.getUUID())
                        : GhostUserData.get(player).isInvited(entity.getUUID());
                if (invited) {
                    return abilityName(context, ".revoke");
                }
            }
        }
        return super.getName(context);
    }
}
