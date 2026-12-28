package rotp.addons.twoh.overwrite.past.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * The game lets a mob stay for good and notes how it came into the world, and never takes either back. How sure it is to
 * drop a thing tells whether it picked it up.
 */
@Mixin(Mob.class)
public interface PastMobAccess {
    @Accessor("persistenceRequired")
    void twoh$stays(boolean forGood);

    @Accessor("spawnType")
    void twoh$spawnType(@Nullable MobSpawnType way);

    @Invoker("getEquipmentDropChance")
    float twoh$dropChance(EquipmentSlot slot);
}
