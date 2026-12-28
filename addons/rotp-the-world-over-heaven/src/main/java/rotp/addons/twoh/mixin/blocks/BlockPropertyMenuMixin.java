package rotp.addons.twoh.mixin.blocks;

import java.util.OptionalInt;
import java.util.function.Consumer;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;

/** A Stand's stand-in player opens menus for its user in its own way. */
@Mixin({ServerPlayer.class, ServerPlayerLivingWrapper.class})
abstract class BlockPropertyMenuMixin {
    // Remote terminals and other items open a block's menu without a click on it.
    @WrapMethod(method = "openMenu(Lnet/minecraft/world/MenuProvider;Ljava/util/function/Consumer;)Ljava/util/OptionalInt;")
    private OptionalInt twoh$openSealedMenuForItsAuthor(MenuProvider menu, Consumer<RegistryFriendlyByteBuf> data,
            Operation<OptionalInt> original) {
        var player = (ServerPlayer) (Object) this;
        if (menu instanceof BlockEntity opened && opened.getLevel() instanceof ServerLevel level
                && BlockOverwrites.containerSealedFor(level, opened.getBlockPos(), player)) {
            return OptionalInt.empty();
        }
        return BlockOverwrites.byHand(player, () -> original.call(menu, data));
    }
}
