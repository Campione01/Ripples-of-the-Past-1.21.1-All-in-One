package rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.entity.animal.Fox;

@Mixin(Fox.class)
public interface FoxInvoker {
	@Invoker("clearStates") void callClearStates();
}
