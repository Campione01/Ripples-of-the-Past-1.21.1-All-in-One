package rotp.addons.twoh.mixin.worldrules;

import java.util.Optional;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;

@Mixin(Brain.class)
abstract class TwohBrainAttackTargetMixin implements TwohWorldRuleHooks.MonsterBrain {
    @Unique private Mob twoh$monster;

    @Override
    public void twoh$setMonster(Mob monster) {
        this.twoh$monster = monster;
    }

    // Retaliation and anger can write the attack memory without a LivingChangeTargetEvent.
    @Inject(method = "setMemoryInternal", at = @At("HEAD"), cancellable = true)
    private void twoh$denyPlayerAttackTarget(MemoryModuleType<?> type, Optional<? extends ExpirableValue<?>> memory,
                                           CallbackInfo ci) {
        if (twoh$monster != null && type == MemoryModuleType.ATTACK_TARGET && memory.isPresent()
                && memory.get().getValue() instanceof Player target
                && TwohWorldRuleHooks.deniesMonsterTarget(twoh$monster, target)) {
            ci.cancel();
        }
    }
}
