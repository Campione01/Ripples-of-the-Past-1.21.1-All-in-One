package rotp.addons.d4c;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import rotp.addons.d4c.world.D4CPalmLocator;

final class DesertRumorMapItem extends Item {
    DesertRumorMapItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack rumor = player.getItemInHand(hand);
        if (level.dimension() != Level.OVERWORLD) {
            return InteractionResultHolder.pass(rumor);
        }
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer reader)) {
            return InteractionResultHolder.success(rumor);
        }
        var registry = D4CCorpseRegistry.get(server.getServer());
        ChunkPos target = D4CPalmLocator.find(server, reader.chunkPosition(), skipped(server, registry));
        return InteractionResultHolder.consume(fill(reader, rumor, target));
    }

    // Looted Palms and Palms past the world border are passed over, so the search goes on to the next one.
    static java.util.function.LongPredicate skipped(ServerLevel level, D4CCorpseRegistry registry) {
        return start -> registry.palmLooted(start) || !level.getWorldBorder().isWithinBounds(new ChunkPos(start));
    }

    static ItemStack fill(ServerPlayer player, ItemStack rumor, @Nullable ChunkPos target) {
        if (target == null) {
            player.displayClientMessage(Component.translatable("message.rotp_d4c.desert_rumor_map.not_found"), true);
            return rumor;
        }
        int x = target.getMiddleBlockX();
        int z = target.getMiddleBlockZ();
        ItemStack map = MapItem.create(player.level(), x, z, (byte) 2, true, true);
        // Vanilla snaps the map to a grid and discards markers beyond 63 pixels from its centre.
        var data = MapItem.getSavedData(map, player.level());
        int limit = 63 << data.scale;
        double angle = player.getRandom().nextDouble() * Math.PI * 2;
        int radius = player.getRandom().nextInt(101);
        BlockPos marker = new BlockPos(
                Mth.clamp(x + (int) (radius * Math.cos(angle)), data.centerX - limit, data.centerX + limit), 0,
                Mth.clamp(z + (int) (radius * Math.sin(angle)), data.centerZ - limit, data.centerZ + limit));
        // The X never sends a reader past the border, even for a Palm just inside it.
        if (!player.level().getWorldBorder().isWithinBounds(marker)) {
            marker = new BlockPos(x, 0, z);
        }
        MapItemSavedData.addTargetDecoration(map, marker, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME, rumor.getHoverName());
        return map;
    }
}
