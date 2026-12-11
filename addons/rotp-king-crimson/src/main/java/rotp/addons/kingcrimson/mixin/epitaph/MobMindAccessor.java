package rotp.addons.kingcrimson.mixin.epitaph;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Mob state needed for prediction and the native equipment drops of its body. */
@Mixin(Mob.class)
public interface MobMindAccessor {
    @Accessor("target")
    void kingCrimson$setTargetField(@Nullable LivingEntity target);

    @Invoker("getEquipmentDropChance")
    float kingCrimson$getEquipmentDropChance(EquipmentSlot slot);
}
