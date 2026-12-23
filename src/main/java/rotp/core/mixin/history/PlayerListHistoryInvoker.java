package rotp.core.mixin.history;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

/** Writes one player's file at once, as an autosave does, for the world-history service. */
@Mixin(PlayerList.class)
public interface PlayerListHistoryInvoker {
	@Invoker("save")
	void jojo_ripples$save(ServerPlayer player);
}
