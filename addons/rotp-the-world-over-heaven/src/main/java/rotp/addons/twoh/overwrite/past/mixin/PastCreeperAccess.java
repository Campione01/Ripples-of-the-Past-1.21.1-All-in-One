package rotp.addons.twoh.overwrite.past.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The charge that lightning gives: the game can only ever give it, never take it away. */
@Mixin(Creeper.class)
public interface PastCreeperAccess {
    @Accessor("DATA_IS_POWERED")
    static EntityDataAccessor<Boolean> twoh$charge() {
        throw new AssertionError();
    }
}
