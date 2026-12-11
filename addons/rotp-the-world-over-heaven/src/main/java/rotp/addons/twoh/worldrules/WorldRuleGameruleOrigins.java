package rotp.addons.twoh.worldrules;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.CodeSource;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

import net.minecraft.world.level.GameRules;
import net.neoforged.fml.ModList;

/** A successful native registration can be attributed without depending on an active FML context. */
public final class WorldRuleGameruleOrigins {
    private static final StackWalker CALLERS = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final Map<String, Origin> REGISTRATIONS = new ConcurrentHashMap<>();
    private static final Set<String> VANILLA = Set.of(
            "announceAdvancements", "blockExplosionDropDecay", "commandBlockOutput", "commandModificationBlockLimit",
            "disableElytraMovementCheck", "disableRaids", "doDaylightCycle", "doEntityDrops", "doFireTick",
            "doImmediateRespawn", "doInsomnia", "doLimitedCrafting", "doMobLoot", "doMobSpawning", "doPatrolSpawning",
            "doTileDrops", "doTraderSpawning", "doVinesSpread", "doWardenSpawning", "doWeatherCycle", "drowningDamage",
            "enderPearlsVanishOnDeath", "fallDamage", "fireDamage", "forgiveDeadPlayers", "freezeDamage",
            "globalSoundEvents", "keepInventory", "lavaSourceConversion", "logAdminCommands", "maxCommandChainLength",
            "maxCommandForkCount", "maxEntityCramming", "mobExplosionDropDecay", "mobGriefing", "naturalRegeneration",
            "playersNetherPortalCreativeDelay", "playersNetherPortalDefaultDelay", "playersSleepingPercentage",
            "projectilesCanBreakBlocks", "randomTickSpeed", "reducedDebugInfo", "sendCommandFeedback", "showDeathMessages",
            "snowAccumulationHeight", "spawnChunkRadius", "spawnRadius", "spectatorsGenerateChunks",
            "tntExplosionDropDecay", "universalAnger", "waterSourceConversion");

    private WorldRuleGameruleOrigins() {}

    public record Source(String id, String name) {}

    private record Origin(GameRules.Type<?> type, @Nullable String module, @Nullable URI location, boolean vanilla) {}

    public static void register(GameRules.Key<?> key, GameRules.Type<?> type) {
        var caller = CALLERS.walk(frames -> frames.map(StackWalker.StackFrame::getDeclaringClass)
                .dropWhile(klass -> klass == WorldRuleGameruleOrigins.class || klass == GameRules.class)
                .findFirst().orElse(null));
        if (caller == null) return;
        boolean vanilla = CALLERS.walk(frames -> frames.anyMatch(frame -> frame.getDeclaringClass() == GameRules.class
                && "<clinit>".equals(frame.getMethodName())));
        REGISTRATIONS.put(key.getId(), new Origin(type, caller.getModule().getName(), location(caller), vanilla));
    }

    @Nullable
    private static URI location(Class<?> caller) {
        CodeSource source = caller.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) return null;
        try {
            return source.getLocation().toURI();
        } catch (URISyntaxException ignored) {
            return null;
        }
    }

    static boolean sawRegistration(WorldRuleGameRuleIndex.Registered<?> rule) {
        Origin origin = REGISTRATIONS.get(rule.key().getId());
        return origin != null && origin.type() == rule.type();
    }

    @Nullable
    static Source resolve(WorldRuleGameRuleIndex.Registered<?> rule, WorldRuleGameRuleIndex.Settings settings) {
        String key = rule.key().getId();
        Origin origin = REGISTRATIONS.get(key);
        String override = settings.sourceOverrides().get(key);
        if (override != null) return mod(override);
        if (VANILLA.contains(key) && (origin == null || origin.type() == rule.type() && origin.vanilla())) {
            return new Source("minecraft", "Minecraft");
        }
        if (origin == null || origin.type() != rule.type() || origin.vanilla()) return null;
        var files = ModList.get().getModFiles().stream().filter(file -> origin.module() != null
                && origin.module().equals(file.moduleName())
                || origin.location() != null && origin.location().equals(file.getFile().getFilePath().toUri())).toList();
        if (files.size() != 1) return null;
        var mods = files.getFirst().getMods();
        return mods.size() == 1 ? new Source(mods.getFirst().getModId(), mods.getFirst().getDisplayName()) : null;
    }

    @Nullable
    private static Source mod(String id) {
        if ("minecraft".equals(id)) return new Source(id, "Minecraft");
        return ModList.get().getModContainerById(id)
                .map(container -> new Source(id, container.getModInfo().getDisplayName())).orElse(null);
    }
}
