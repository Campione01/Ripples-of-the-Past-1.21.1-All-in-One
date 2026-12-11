package rotp.addons.twoh.mixin;

import javax.annotation.Nullable;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.TwohErosion;

@Mixin(EnderDragon.class)
abstract class EnderDragonErosionMixin extends Mob implements TwohErosion.BossEffectTarget {

    protected EnderDragonErosionMixin(EntityType<? extends Mob> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean twoh$addErosionEffect(MobEffectInstance effect, @Nullable Entity source) {
        return super.addEffect(effect, source);
    }
}
