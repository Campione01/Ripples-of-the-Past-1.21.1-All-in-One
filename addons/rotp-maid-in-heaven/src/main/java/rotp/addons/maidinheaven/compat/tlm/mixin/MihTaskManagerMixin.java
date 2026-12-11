package rotp.addons.maidinheaven.compat.tlm.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.MihLittleMaidExtension;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

@Pseudo
@Mixin(targets = "com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager", remap = false)
abstract class MihTaskManagerMixin {
    // TLM eagerly loads annotated SPI classes. Add ours to this local SPI iteration only after the preflight.
    @ModifyExpressionValue(method = "init()V", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/TouhouLittleMaid;EXTENSIONS:Ljava/util/List;"), require = 1)
    private static List<?> mih$includeGuardedTask(List<?> extensions) {
        if (MaidInHeavenAddon.isActive() && TlmHooks.ready("maid-task")) {
            return MihLittleMaidExtension.appendTo(extensions);
        }
        return extensions;
    }
}
