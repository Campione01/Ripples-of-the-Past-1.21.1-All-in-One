package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.fate.clip.ClipRing;

import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;

/**
 * Every packet an entity's tracker tells its watchers passes here, watched or not: the game has already worked out
 * what changed. While a fate ledger keeps clips, the ring of each creature's and player's last moments is fed from
 * it; otherwise the hook reads one flag.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityFateMixin {
	@Shadow @Final Entity entity;

	@Inject(method = "broadcast", at = @At("HEAD"))
	private void jojo_ripples$fateClipRing(Packet<?> packet, CallbackInfo ci) {
		if (ClipRing.active) {
			FateRuntime runtime = FateRuntime.current();
			if (runtime != null) {
				runtime.clipPacket(entity, packet);
			}
		}
	}
}
