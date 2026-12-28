package rotp.addons.twoh.overwrite.past.mixin;

import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The offers as they are: the getter of the game makes new ones when there are none. */
@Mixin(AbstractVillager.class)
public interface PastTraderAccess {
    @Nullable
    @Accessor("offers")
    MerchantOffers twoh$offers();

    @Accessor("offers")
    void twoh$offers(@Nullable MerchantOffers offers);
}
