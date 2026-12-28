package rotp.addons.twoh.client.overwrite.looks.mixin;

import javax.annotation.Nullable;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface LookSeat {
    /** Whether it burns, crouches, sprints, swims, glides, glows, and whether it is seen at all, in one byte. */
    @Accessor("DATA_SHARED_FLAGS_ID")
    static EntityDataAccessor<Byte> twoh$flags() {
        throw new AssertionError();
    }

    /** Without telling the vehicle, which does not carry the picture of a rider. */
    @Accessor("vehicle")
    void twoh$sitOn(@Nullable Entity vehicle);
}
