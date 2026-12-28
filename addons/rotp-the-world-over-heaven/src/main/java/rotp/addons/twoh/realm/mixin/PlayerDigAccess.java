package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a player digs at: the running dig, and the one that goes on after he let go too early (all private in vanilla). */
@Mixin(ServerPlayerGameMode.class)
public interface PlayerDigAccess {
    @Accessor("destroyPos")
    BlockPos twoh$digPos();

    @Accessor("isDestroyingBlock")
    void twoh$setDigging(boolean digging);

    @Accessor("hasDelayedDestroy")
    void twoh$setDiggingOn(boolean digging);
}
