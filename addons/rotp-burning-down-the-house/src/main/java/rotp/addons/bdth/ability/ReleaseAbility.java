package rotp.addons.bdth.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.data.GhostPocket;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.subsystems.target.ActionTarget;

/** Grab's Shift variation: puts the last pocket stack down 1.8 blocks ahead as a ghost object. */
public final class ReleaseAbility extends GhostAbility {
    public static final int COOLDOWN = 5;
    public static final double PLACE_DISTANCE = 1.8;

    public ReleaseAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, COOLDOWN);
    }

    @Override
    protected ConditionCheck checkGhostConditions(LivingEntity user, ActionTarget target) {
        if (user instanceof Player player && GhostUserData.get(player).getPocketStacks(user.level().isClientSide()) > 0) {
            return ConditionCheck.POSITIVE;
        }
        return ConditionCheck.createNegative("bdth_pocket_empty");
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide() || !(user instanceof Player player)) {
            return;
        }
        GhostPocket pocket = GhostUserData.get(player).getPocket();
        int slot = pocket.lastOccupiedSlot();
        if (slot < 0) {
            return;
        }
        ItemStack stack = pocket.getItem(slot);
        Vec3 look = user.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0, look.z).normalize();
        Vec3 pos = user.position().add(horizontal.scale(PLACE_DISTANCE * StandUserSize.stand(user).reachScale()));
        // the stack leaves the pocket only once its ghost really stands in the level
        if (GhostObjectEntity.spawn(level, stack, pos, user.getYRot() + 180.0F) != null) {
            pocket.removeItemNoUpdate(slot);
            pocket.setChanged();
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.3F, 1.6F);
        }
    }
}
