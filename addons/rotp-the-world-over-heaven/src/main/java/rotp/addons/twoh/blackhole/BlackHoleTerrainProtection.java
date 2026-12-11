package rotp.addons.twoh.blackhole;

import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;

final class BlackHoleTerrainProtection {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OPAC = "openpartiesandclaims";
    private static final String OPAC_API = "xaero.pac.common.server.api.OpenPACServerAPI";
    private static final String OPAC_PROTECTION_API = "xaero.pac.common.server.claims.protection.api.IChunkProtectionAPI";
    private static final String OPAC_DATA = "xaero.pac.common.server.ServerData";
    private static final String OPAC_DATA_INTERFACE = "xaero.pac.common.server.IServerData";
    private static final String OPAC_PROTECTION = "xaero.pac.common.server.claims.protection.ChunkProtection";
    private static final String DIM_DUNGEONS = "dimdungeons";

    private BlackHoleTerrainProtection() {}

    static boolean allows(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer caster) {
        return allows(level, pos, state, caster, (Entity) caster);
    }

    static boolean allows(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer caster, BlackHoleEntity hole) {
        return allows(level, pos, state, caster, (Entity) hole);
    }

    private static boolean allows(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer caster,
            Entity directSource) {
        if (TwohWorldRules.denies(level, pos, Denial.BLOCK_BREAK, caster, null, null)
                || TwohWorldRules.denies(level, pos, Denial.EXPLOSION_BLOCK_DAMAGE, caster, null, null)
                || !Hosts.PYLONS.available() || !allowsDungeonTerrain(level)
                || !Hosts.OPAC_BREAK.available() || !Hosts.OPAC_EXPLOSION.available()
                || !EraseProbe.allowsWithBreakEvent(level, pos, state, caster)) {
            return false;
        }
        // A protection listener can replace the block or unload its chunk synchronously.
        return level.hasChunkAt(pos) && level.getBlockState(pos) == state
                && Hosts.OPAC_BREAK.allows(hook -> hook.allows(level, pos, caster))
                && Hosts.OPAC_EXPLOSION.allows(hook -> hook.allows(level, pos, caster, directSource));
    }

    private static boolean allowsDungeonTerrain(ServerLevel level) {
        if (!Hosts.DUNGEON.installed()) {
            return true;
        }
        var dimension = level.dimension().location();
        return !dimension.getPath().equals("dungeon_dimension") && !dimension.getPath().equals("build_dimension")
                && (!dimension.getNamespace().equals(DIM_DUNGEONS)
                        || Hosts.DUNGEON.available() && Hosts.DUNGEON_BUILD.available());
    }

    private static BlackHoleProtectionHooks.Gate inspect(String mod, String branch) {
        var file = ModList.get().getModFileById(mod);
        return BlackHoleProtectionHooks.inspect(mod, branch, file == null ? null : owner -> {
            var path = file.getFile().findResource(owner + ".class");
            return Files.isRegularFile(path) ? Files.readAllBytes(path) : null;
        }, LOGGER::warn);
    }

    private static final class Hosts {
        private static final BlackHoleProtectionHooks.Gate PYLONS = inspect("pylons", "pylons-break-event");
        private static final BlackHoleProtectionHooks.Gate DUNGEON = inspect(DIM_DUNGEONS, "dimdungeons-dungeon");
        private static final BlackHoleProtectionHooks.Gate DUNGEON_BUILD = inspect(DIM_DUNGEONS, "dimdungeons-build");
        private static final OptionalHook<OpenPacBreak> OPAC_BREAK =
                OptionalHook.bind(OPAC, "opac-break", OpenPacBreak::bind);
        private static final OptionalHook<OpenPacExplosion> OPAC_EXPLOSION =
                OptionalHook.bind(OPAC, "opac-explosion", OpenPacExplosion::bind);
    }

    @FunctionalInterface
    private interface Binder<T> {
        T bind() throws ReflectiveOperationException;
    }

    @FunctionalInterface
    private interface Probe<T> {
        boolean allows(T hook) throws Throwable;
    }

    private record OptionalHook<T>(BlackHoleProtectionHooks.Gate gate, T hook) {
        private static <T> OptionalHook<T> bind(String mod, String branch, Binder<T> binder) {
            var gate = inspect(mod, branch);
            if (gate.installed() && gate.available()) {
                try {
                    return new OptionalHook<>(gate, binder.bind());
                }
                catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                    gate.reject("cannot link " + failure.getClass().getSimpleName());
                }
            }
            return new OptionalHook<>(gate, null);
        }

        private boolean available() {
            return !gate.installed() || gate.available() && hook != null;
        }

        private boolean allows(Probe<T> probe) {
            if (!gate.installed()) {
                return true;
            }
            if (!available()) {
                return false;
            }
            try {
                return probe.allows(hook);
            }
            catch (Throwable failure) {
                if (failure instanceof Error error && !(error instanceof LinkageError)) {
                    throw error;
                }
                return gate.reject("provider failed: " + failure.getClass().getSimpleName());
            }
        }
    }

    private record OpenPacBreak(MethodHandle api, MethodHandle protection, MethodHandle onBreak) {
        private static OpenPacBreak bind() throws ReflectiveOperationException {
            return new OpenPacBreak(
                    method(OPAC_API, "get", true, "(Lnet/minecraft/server/MinecraftServer;)Lxaero/pac/common/server/api/OpenPACServerAPI;"),
                    method(OPAC_API, "getChunkProtection", false, "()Lxaero/pac/common/server/claims/protection/api/IChunkProtectionAPI;"),
                    method(OPAC_PROTECTION_API, "onBlockInteraction", false, "(Lnet/minecraft/world/entity/Entity;"
                            + "Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;"
                            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;ZZ)Z"));
        }

        private boolean allows(ServerLevel level, BlockPos pos, ServerPlayer caster) throws Throwable {
            Object access = protection.invoke(api.invoke(level.getServer()));
            return !(boolean) onBreak.invoke(access, caster, InteractionHand.MAIN_HAND, null, level, pos,
                    Direction.UP, true, false);
        }
    }

    private record OpenPacExplosion(MethodHandle data, MethodHandle protection, MethodHandle detonate) {
        private static OpenPacExplosion bind() throws ReflectiveOperationException {
            return new OpenPacExplosion(
                    method(OPAC_DATA, "from", true, "(Lnet/minecraft/server/MinecraftServer;)Lxaero/pac/common/server/IServerData;"),
                    method(OPAC_DATA_INTERFACE, "getChunkProtection", false, "()Lxaero/pac/common/server/claims/protection/ChunkProtection;"),
                    method(OPAC_PROTECTION, "onExplosionDetonate", false, "(Lxaero/pac/common/server/IServerData;"
                            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/Explosion;Ljava/util/List;Ljava/util/List;)V"));
        }

        private boolean allows(ServerLevel level, BlockPos pos, ServerPlayer caster, Entity direct)
                throws Throwable {
            Object serverData = data.invoke(level.getServer());
            Object access = protection.invoke(serverData);
            // The descriptor supplies ownership and destruction type to OPAC's filter only.
            var explosion = new Explosion(level, direct, direct.getX(), direct.getY(), direct.getZ(), 1,
                    false, Explosion.BlockInteraction.DESTROY) {
                @Override public ServerPlayer getIndirectSourceEntity() {
                    return caster;
                }
            };
            var blocks = new ArrayList<>(List.of(pos.immutable()));
            detonate.invoke(access, serverData, level, explosion, new ArrayList<Entity>(0), blocks);
            return blocks.contains(pos);
        }
    }

    private static MethodHandle method(String owner, String name, boolean isStatic, String descriptor)
            throws ReflectiveOperationException {
        ClassLoader loader = BlackHoleTerrainProtection.class.getClassLoader();
        Class<?> target = Class.forName(owner, false, loader);
        var signature = MethodType.fromMethodDescriptorString(descriptor, loader);
        var lookup = MethodHandles.publicLookup();
        return isStatic ? lookup.findStatic(target, name, signature) : lookup.findVirtual(target, name, signature);
    }
}
