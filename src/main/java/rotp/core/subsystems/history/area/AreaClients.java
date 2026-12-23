package rotp.core.subsystems.history.area;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Shows written blocks to the players around within the same tick: a chunk with many of them as a whole, any other cell
 * by cell. Light follows by itself as the light engine gets to it.
 */
final class AreaClients {
	private static final int WHOLE_CHUNK_CELLS = 1024;

	private AreaClients() {}

	static void show(AreaChunks chunks, AreaDelta delta) {
		ServerLevel level = chunks.level;
		ChunkMap map = level.getChunkSource().chunkMap;
		for (long packed : delta.dataAfter().keySet()) {
			level.getChunkSource().blockChanged(BlockPos.of(packed));
		}
		for (ChunkDelta part : delta.cells()) {
			LevelChunk chunk = chunks.at(part.chunk);
			if (part.size() > WHOLE_CHUNK_CELLS) {
				showWhole(level, map, chunk);
				continue;
			}
			for (int index = 0; index < part.size(); index++) {
				level.getChunkSource().blockChanged(part.pos(index));
			}
			ChunkHolder holder = map.getVisibleChunkIfPresent(part.chunk.toLong());
			if (holder != null) {
				holder.broadcastChanges(chunk);
			}
		}
	}

	private static void showWhole(ServerLevel level, ChunkMap map, LevelChunk chunk) {
		for (ServerPlayer player : map.getPlayers(chunk.getPos(), false)) {
			// a packet of its own for each: some mods change it on its way to one player
			player.connection.send(chunk.getAuxLightManager(chunk.getPos()).sendLightDataTo(
					new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null)));
		}
	}
}
