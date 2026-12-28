package rotp.addons.sbrextras.plate;

import java.util.Optional;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

final class NumberPlateItem extends Item {
    NumberPlateItem() {
        super(new Item.Properties().stacksTo(1).component(PlateFeature.DATA.get(), NumberPlate.DEFAULT));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (player instanceof ServerPlayer rider) {
            var request = new RaceTransfer.Request(RaceTransfer.Action.VIEW, hand,
                    NumberPlate.get(held).number(), Optional.empty());
            PacketDistributor.sendToPlayer(rider, RaceTransfer.handle(rider, request));
        }
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide());
    }
}
