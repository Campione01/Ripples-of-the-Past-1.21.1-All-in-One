package rotp.addons.mandom.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Mob.class)
public interface MobDropAccess {
    @Accessor("handDropChances")
    float[] rotpMandom$handDropChances();

    @Accessor("armorDropChances")
    float[] rotpMandom$armorDropChances();

    @Accessor("bodyArmorDropChance")
    float rotpMandom$bodyArmorDropChance();
}
