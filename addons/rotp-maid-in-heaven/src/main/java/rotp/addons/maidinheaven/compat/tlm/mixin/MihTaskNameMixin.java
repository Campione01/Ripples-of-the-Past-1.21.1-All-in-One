package rotp.addons.maidinheaven.compat.tlm.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;

import net.minecraft.client.gui.GuiGraphics;

import rotp.addons.maidinheaven.compat.tlm.client.MihTaskName;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

/** TLM's maid screens: Maid in Heaven's job shows its whole name in the task switch (see MihTaskName). */
@Pseudo
@Mixin(targets = TlmHooks.MAID_SCREEN, remap = false)
abstract class MihTaskNameMixin {
    // applied only after the plugin's preflight found this method and every member MihTaskName calls
    @Inject(method = TlmHooks.TASK_NAME_SELECTOR, at = @At("HEAD"), cancellable = true, require = 1)
    private void mih$wholeTaskName(GuiGraphics graphics, CallbackInfo callback) {
        if (MihTaskName.draw((AbstractMaidContainerGui<?>) (Object) this, graphics)) {
            callback.cancel();
        }
    }
}
