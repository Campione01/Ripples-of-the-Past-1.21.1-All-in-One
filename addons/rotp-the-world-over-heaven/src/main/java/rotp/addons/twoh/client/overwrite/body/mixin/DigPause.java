package rotp.addons.twoh.client.overwrite.body.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For how many ticks more the player's hand rests after a block it has broken. */
@Mixin(MultiPlayerGameMode.class)
public interface DigPause {
    @Accessor("destroyDelay")
    int twoh$pause();

    @Accessor("destroyDelay")
    void twoh$pause(int ticks);
}
