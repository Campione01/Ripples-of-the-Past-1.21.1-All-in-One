package rotp.addons.maidinheaven.compat.tlm.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import rotp.addons.maidinheaven.compat.tlm.client.MihTaskName;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

/** TLM's list of jobs: Maid in Heaven's row shows its whole name inside its edge (see MihTaskName). */
@Pseudo
@Mixin(targets = TlmHooks.TASK_ROW, remap = false)
abstract class MihTaskRowNameMixin {
    @Shadow @Final private IMaidTask task;

    // applied only after the plugin's preflight found this method, its call and the field
    @WrapOperation(method = TlmHooks.TASK_ROW_SELECTOR, require = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;"
                    + "Lnet/minecraft/network/chat/Component;IIIZ)I"))
    private int mih$wholeTaskName(GuiGraphics graphics, Font font, Component name, int x, int y, int colour,
            boolean shadow, Operation<Integer> original) {
        return MihTaskName.drawInRow(task, graphics, font, name, x, y, colour) ? x
                : original.call(graphics, font, name, x, y, colour, shadow);
    }
}
