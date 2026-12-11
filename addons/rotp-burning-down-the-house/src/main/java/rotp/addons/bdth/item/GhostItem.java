package rotp.addons.bdth.item;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

public abstract class GhostItem extends Item {
    private final GhostObjectType type;

    protected GhostItem(GhostObjectType type, Item.Properties properties) {
        super(properties.stacksTo(1));
        this.type = type;
    }

    public GhostObjectType getGhostType() {
        return type;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.burningdownthehouse.ghost_item")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tooltip.burningdownthehouse.size", Component.translatable(type.getSize().translationKey()))
                .withStyle(ChatFormatting.GRAY));
        Component hint = getUsageHint();
        if (hint != null) {
            tooltip.add(hint);
        }
    }

    @Nullable
    protected Component getUsageHint() {
        return null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !StandManualInput.isShiftHeld(player)) {
            return InteractionResult.PASS;
        }
        return placeInWorld(context);
    }

    protected InteractionResult placeInWorld(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null || !GhostUtil.canTouchGhosts(player)) {
            if (player != null && !level.isClientSide()) {
                player.displayClientMessage(Component.translatable("message.burningdownthehouse.cant_touch"), true);
            }
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            Direction face = context.getClickedFace();
            Vec3 pos = context.getClickLocation();
            float halfWidth = type.getWidth() / 2.0F;
            switch (face) {
                case DOWN -> pos = pos.add(0.0, -type.getHeight(), 0.0);
                case UP -> {}
                default -> pos = pos.add(face.getStepX() * halfWidth, -type.getHeight() / 2.0F, face.getStepZ() * halfWidth);
            }
            float yaw = face.getAxis().isHorizontal() ? face.toYRot() : context.getRotation() + 180.0F;
            // the held item is spent only once its ghost really stands in the level
            if (GhostObjectEntity.spawn(level, context.getItemInHand(), pos, yaw) != null && !player.getAbilities().instabuild) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
