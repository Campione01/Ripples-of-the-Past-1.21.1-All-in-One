package rotp.addons.twoh.mixin.worldrules;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.Brain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks.MonsterBrain;

@Mixin(LivingEntity.class)
abstract class TwohMonsterBrainOwnerMixin {
    @Shadow protected Brain<?> brain;

    @Inject(method = {"<init>", "readAdditionalSaveData"}, at = @At("RETURN"), require = 2)
    private void twoh$attachMonsterBrain(CallbackInfo ci) {
        if ((Object) this instanceof Mob monster && monster.level() instanceof ServerLevel
                && monster.getType().getCategory() == MobCategory.MONSTER) {
            ((MonsterBrain) brain).twoh$setMonster(monster);
        }
    }
}
