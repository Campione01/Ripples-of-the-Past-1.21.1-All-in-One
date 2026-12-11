package rotp.addons.twoh.blackhole;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.time.event.RewindAppliedEvent;

final class BlackHoleHistoryLifecycle {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CUT_CLASS = "rotp.addons.madeinheaven.api.UniverseEvent$Cut";
    private static final String UNIVERSE_IMPLEMENTATION = "rotp/addons/madeinheaven/state/UniverseCut.class";
    private static final String CUT_SIGNATURE = "()Lnet/minecraft/server/MinecraftServer;";
    private WholeWorldSession applying;

    private BlackHoleHistoryLifecycle() {}

    static void register(Supplier<List<BlackHoleRuntime.ActiveHole>> holes, Consumer<BlackHoleRuntime.ActiveHole> end) {
        var lifecycle = new BlackHoleHistoryLifecycle();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerTickEvent.Pre event) -> lifecycle.applying = null);
        bus.addListener((WorldRewindEvent.Pre event) -> lifecycle.applying = event.getSession());
        bus.addListener((WorldRewindEvent.Post event) -> {
            lifecycle.applying = null;
            for (var state : holes.get()) {
                if (state.level.getServer() == event.getServer() && reaches(event.getSession(), state)) {
                    end.accept(state);
                }
            }
        });
        bus.addListener((RewindAppliedEvent event) -> {
            String source = event.getSource().getNamespace();
            if (lifecycle.applying != null || WorldHistory.isApplying(event.getLevel().getServer())
                    || source.equals("geraddon") || source.equals("rotp_ger")) {
                return;
            }
            for (var state : holes.get()) {
                double diameter = state.range() * 2;
                if (state.level == event.getLevel() && event.getRegion().intersects(
                        AABB.ofSize(state.hole.position(), diameter, diameter, diameter))) {
                    end.accept(state);
                }
            }
        });
        registerUniverseCut(server -> {
            for (var state : holes.get()) {
                if (state.level.getServer() == server) end.accept(state);
            }
        });
    }

    private static boolean reaches(WholeWorldSession session, BlackHoleRuntime.ActiveHole state) {
        Vec3 centre = state.hole.position();
        double radius = state.range();
        int minX = column(centre.x - radius);
        int maxX = column(centre.x + radius);
        int minZ = column(centre.z - radius);
        int maxZ = column(centre.z + radius);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (session.reaches(state.level.dimension(), new ChunkPos(x, z))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int column(double coordinate) {
        return SectionPos.blockToSectionCoord(net.minecraft.util.Mth.floor(coordinate));
    }

    private static void registerUniverseCut(Consumer<MinecraftServer> end) {
        var mih = ModList.get().getModFileById("rotp_mih");
        if (mih == null) {
            return;
        }
        try {
            Class<? extends Event> event = Class.forName(CUT_CLASS, false,
                    BlackHoleHistoryLifecycle.class.getClassLoader()).asSubclass(Event.class);
            MethodHandle server = MethodHandles.publicLookup().findVirtual(event, "server",
                    MethodType.methodType(MinecraftServer.class));
            addCutListener(event, server, end);
        } catch (ClassNotFoundException missing) {
            // Earlier MIH builds have a reset cinematic but no universe transaction or cut event.
            if (Files.isRegularFile(mih.getFile().findResource(UNIVERSE_IMPLEMENTATION))) {
                warn("class " + CUT_CLASS.replace('.', '/'));
            }
        } catch (LinkageError missing) {
            warn("class " + CUT_CLASS.replace('.', '/'));
        } catch (NoSuchMethodException | IllegalAccessException | ClassCastException missing) {
            warn("method server" + CUT_SIGNATURE);
        }
    }

    private static <E extends Event> void addCutListener(Class<E> event, MethodHandle server, Consumer<MinecraftServer> end) {
        MethodHandle readServer = server.asType(MethodType.methodType(MinecraftServer.class, Event.class));
        AtomicBoolean unavailable = new AtomicBoolean();
        NeoForge.EVENT_BUS.addListener(event, cut -> {
            if (unavailable.get()) return;
            MinecraftServer world;
            try {
                world = (MinecraftServer) readServer.invokeExact((Event) cut);
            } catch (Throwable failure) {
                if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
                if (unavailable.compareAndSet(false, true)) warn("cannot read server: " + failure.getClass().getSimpleName());
                return;
            }
            end.accept(world);
        });
    }

    private static void warn(String missing) {
        LOGGER.warn("[rotp_twoh] hook unavailable: black_hole_mih_universe_cut -> {}#server{} ({})",
                CUT_CLASS.replace('.', '/'), CUT_SIGNATURE, missing);
    }
}
