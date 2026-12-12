package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.util.SortedArraySet;

@Mixin(DistanceManager.class)
public interface DistanceManagerFlightTransitAccessor {
	@Accessor("playersPerChunk")
	Long2ObjectMap<ObjectSet<ServerPlayer>> jojo_ripples$flightPlayersPerChunk();

	@Accessor("tickets")
	Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>> jojo_ripples$flightTickets();
}
