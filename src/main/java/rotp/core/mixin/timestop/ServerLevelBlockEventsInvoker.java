package rotp.core.mixin.timestop;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockEventData;

@Mixin(ServerLevel.class)
public interface ServerLevelBlockEventsInvoker {
	@Accessor("blockEvents")
	ObjectLinkedOpenHashSet<BlockEventData> jojo_ripples$blockEvents();

	@Invoker("runBlockEvents")
	void jojo_ripples$runBlockEvents();
}
