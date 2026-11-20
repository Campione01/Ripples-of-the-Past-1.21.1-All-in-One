package rotp.core.mixin.fate;

import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.logging.LogUtils;

import rotp.core.subsystems.fate.FateDamageSource;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;

/**
 * A death that fate brings about is announced to nobody in chat (owner, R773 G7): a later rewind may take it back while
 * the line would stay. The dying player still sees its cause once, on his death screen, which {@code die} sends him
 * before these broadcasts; the server's log keeps the line.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerFatedDeathMixin {
	@Unique
	private static final Logger jojo_ripples$LOGGER = LogUtils.getLogger();

	@WrapWithCondition(method = "die", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
	private boolean jojo_ripples$fatedDeathToEveryone(PlayerList players, Component message, boolean overlay,
			@Local(argsOnly = true) DamageSource cause) {
		return jojo_ripples$announced(message, cause);
	}

	@WrapWithCondition(method = "die", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemToTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"))
	private boolean jojo_ripples$fatedDeathToTeam(PlayerList players, Player player, Component message,
			@Local(argsOnly = true) DamageSource cause) {
		return jojo_ripples$announced(message, cause);
	}

	@WrapWithCondition(method = "die", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemToAllExceptTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"))
	private boolean jojo_ripples$fatedDeathToOthers(PlayerList players, Player player, Component message,
			@Local(argsOnly = true) DamageSource cause) {
		return jojo_ripples$announced(message, cause);
	}

	@Unique
	private static boolean jojo_ripples$announced(Component message, DamageSource cause) {
		if (cause instanceof FateDamageSource) {
			jojo_ripples$LOGGER.info("Fated death, not announced in chat: {}", message.getString());
			return false;
		}
		return true;
	}
}
