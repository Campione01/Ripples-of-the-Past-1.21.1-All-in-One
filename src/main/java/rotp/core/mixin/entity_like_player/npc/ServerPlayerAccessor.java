package rotp.core.mixin.entity_like_player.npc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.server.level.ServerPlayer;

@Mixin(ServerPlayer.class)
public interface ServerPlayerAccessor {
	@Accessor("lastSentHealth") float jojo_ripples$lastSentHealth();
	@Accessor("lastSentHealth") void jojo_ripples$setLastSentHealth(float health);
}
