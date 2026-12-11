package rotp.addons.bdth.item;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.BdthClientHooks;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.ghost.GhostUtil;

public class GhostComputerItem extends GhostItem {
    public GhostComputerItem(GhostObjectType type, Properties properties) {
        super(type, properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!GhostUtil.canTouchGhosts(player)) {
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide()) {
            BdthClientHooks.openGhostComputer.run();
        }
        else if (player instanceof ServerPlayer serverPlayer) {
            // the server answers queries only for the computer this use opened (GhostComputerService)
            GhostComputerService.openSession(serverPlayer, hand);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    @Nullable
    protected Component getUsageHint() {
        return Component.translatable("tooltip.burningdownthehouse.computer_hint").withStyle(ChatFormatting.DARK_GRAY);
    }
}
