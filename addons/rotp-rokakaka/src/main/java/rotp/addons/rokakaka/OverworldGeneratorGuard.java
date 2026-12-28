package rotp.addons.rokakaka;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** The generation context has no dimension key. A matching noise preset alone would admit parallel worlds. */
final class OverworldGeneratorGuard {
    private record Active(MinecraftServer server, ChunkGenerator generator) {}

    private static volatile Active active;

    private OverworldGeneratorGuard() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(OverworldGeneratorGuard::beforeStart);
        NeoForge.EVENT_BUS.addListener(OverworldGeneratorGuard::started);
        NeoForge.EVENT_BUS.addListener(OverworldGeneratorGuard::stopped);
    }

    private static void beforeStart(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        LevelStem stem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
        active = stem == null ? null : new Active(server, stem.generator());
    }

    private static void started(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        active = new Active(server, server.overworld().getChunkSource().getGenerator());
    }

    private static void stopped(ServerStoppedEvent event) {
        Active current = active;
        if (current != null && current.server() == event.getServer()) {
            active = null;
        }
    }

    static boolean isOverworld(ChunkGenerator generator) {
        Active current = active;
        return current != null && current.generator() == generator;
    }
}
