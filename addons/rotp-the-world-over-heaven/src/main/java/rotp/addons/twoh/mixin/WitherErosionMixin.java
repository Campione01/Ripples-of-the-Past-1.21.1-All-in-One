package rotp.addons.twoh.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.TwohErosion;
import rotp.addons.twoh.TwohTrueDamage;

@Mixin(WitherBoss.class)
abstract class WitherErosionMixin extends Monster implements TwohErosion.BossEffectTarget {

    protected WitherErosionMixin(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean twoh$addErosionEffect(MobEffectInstance effect, @Nullable Entity source) {
        return super.addEffect(effect, source);
    }

    @ModifyExpressionValue(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/boss/wither/WitherBoss;getInvulnerableTicks()I"))
    private int twoh$ignoreSpawnWardForErosion(int ticks, DamageSource source, float amount) {
        return TwohTrueDamage.isErosionPulse(source) ? 0 : ticks;
    }
}
