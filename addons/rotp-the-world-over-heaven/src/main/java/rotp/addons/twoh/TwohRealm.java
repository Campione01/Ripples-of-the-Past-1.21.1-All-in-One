package rotp.addons.twoh;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.realm.RealmAbility;
import rotp.addons.twoh.realm.RealmCues;
import rotp.addons.twoh.realm.RealmEnvironment;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.addons.twoh.realm.RealmRadius;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmRules;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.ability.AbilityType;

public final class TwohRealm {
    public static final ResourceKey<Level> DIMENSION =
            ResourceKey.create(Registries.DIMENSION, TheWorldOverHeavenAddon.id("over_heaven"));
    public static final String ABILITY_NAME = "realm";
    public static final String COPY_ABILITY_NAME = "realm_copy";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);
    public static final DeferredHolder<AbilityType<?>, AbilityType<RealmAbility>> ABILITY =
            ABILITIES.register(ABILITY_NAME, id -> new AbilityType<>(id, RealmAbility::new));
    public static final DeferredHolder<AbilityType<?>, AbilityType<RealmAbility>> COPY_ABILITY =
            ABILITIES.register(COPY_ABILITY_NAME, id -> new AbilityType<>(id,
                    (type, abilityId) -> new RealmAbility(type, abilityId, true)));

    private static final DeferredHolder<Block, Block> FLOOR =
            BLOCKS.register("over_heaven_floor", () ->
                new Block(BlockBehaviour.Properties.of().strength(-1.0F, 3_600_000.0F)
                        .noOcclusion().lightLevel(state -> 12).noLootTable()) {
                    @Override
                    protected RenderShape getRenderShape(BlockState state) {
                        return RenderShape.INVISIBLE;
                    }
                });

    private static Supplier<Settings> settings = () -> Settings.DEFAULT;
    private static Supplier<CopySettings> copySettings = () -> CopySettings.DEFAULT;
    private static Integration integration = new Integration() {};
    private static WorldRuleHooks worldRuleHooks = new WorldRuleHooks() {};

    /** Installed independently of the overwrite-state and effects integration. */
    public interface WorldRuleHooks {
        default void opened(ServerPlayer caster, UUID session) {}
        default void closed(MinecraftServer server, UUID session) {}
    }

    public static WorldRuleHooks configureWorldRules(WorldRuleHooks hooks) {
        WorldRuleHooks previous = worldRuleHooks;
        worldRuleHooks = java.util.Objects.requireNonNull(hooks);
        return previous;
    }

    public static WorldRuleHooks worldRuleHooks() {
        return worldRuleHooks;
    }

    public interface Integration {
        default void opened(MinecraftServer server, UUID session, ServerPlayer caster, Vec3 centre, double radius) {}
        /**
         * The session ends; nobody has left the arena yet. It is called again while that is cleared out, and only then for one that was
         * open when its server died.
         */
        default void closing(MinecraftServer server, UUID session) {}
        default void left(Entity entity, UUID session) {}
        default Entity beforeReturn(Entity entity, UUID session) {
            left(entity, session);
            return entity;
        }
        /**
         * The session is over, and all that leaves its arena has left or waits for its home to load. It is called again when the last
         * of them is home, and only then for an arena that was open when its server died.
         *
         * @param ground whether a place in the level of the Dark Dimension lies in the arena
         * @param homes  the place where one who wrote in there has his things back, by his id: his own entrance, else the caster's
         */
        default void closed(MinecraftServer server, UUID session, Predicate<BlockPos> ground, Function<UUID, GlobalPos> homes) {}
        default int[] ruleIndices(MinecraftServer server, UUID session) { return new int[0]; }
    }

    public static void configureIntegration(Integration hooks) {
        integration = java.util.Objects.requireNonNull(hooks);
    }

    public static Integration integration() {
        return integration;
    }

    public static double ownArenaRadius(ServerPlayer caster) {
        return RealmService.ownArenaRadius(caster);
    }

    /** The arena of the realm the caster is in and casts, while he stands in it; else empty. */
    public static Optional<ArenaGeometry> ownArena(ServerPlayer caster) {
        return RealmService.ownArena(caster);
    }

    private TwohRealm() {}

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ABILITIES.register(modBus);
        RealmRecovery.register(modBus);
        RealmRadius.register(modBus);
        RealmCues.register(modBus);
        RealmRules.register();
        RealmService.register();
        RealmHomeField.register();
        TwohTimeStop.setOwnRealmSessionCheck(RealmHomeField::active);
    }

    /** The mainline config supplies live values; each session snapshots its casting and billing terms. */
    public static void configure(Supplier<Settings> configured) {
        settings = java.util.Objects.requireNonNull(configured);
    }

    public static Settings settings() {
        return settings.get();
    }

    public static Supplier<CopySettings> configureRealityCopy(Supplier<CopySettings> configured) {
        Supplier<CopySettings> previous = copySettings;
        copySettings = java.util.Objects.requireNonNull(configured);
        return previous;
    }

    public static CopySettings realityCopySettings() {
        return copySettings.get();
    }

    public static Optional<RealmFxPayload.CopyFrame> realityCopyProgress(ServerPlayer caster) {
        return RealmService.realityCopyProgress(caster);
    }

    public static BlockState arenaFloor() {
        return FLOOR.get().defaultBlockState();
    }

    public record CopySettings(int radius, int depth, int height, int blocksPerTick, double millisPerTick) {
        public static final CopySettings DEFAULT = new CopySettings(128, 4, 24, 2048, 3.0);

        public CopySettings(int radius, int depth, int height, int blocksPerTick) {
            this(radius, depth, height, blocksPerTick, DEFAULT.millisPerTick());
        }

        public CopySettings {
            if (radius < 0 || radius > 256 || depth < 0 || height < 0 || height > 4096 || blocksPerTick < 1
                    || !Double.isFinite(millisPerTick) || millisPerTick < 0.001
                    || millisPerTick > Long.MAX_VALUE / 1_000_000.0) {
                throw new IllegalArgumentException("Invalid realm reality copy settings");
            }
        }
    }

    public record ArenaGeometry(Vec3 centre, double radius) {}

    public static Optional<ArenaGeometry> geometry(MinecraftServer server, UUID session) {
        return RealmService.geometry(server, session);
    }

    /** Geometry for the world-rule wire. An arena in another level produces no column. */
    public static Optional<ArenaGeometry> ruleGeometry(ServerLevel level, UUID session) {
        return RealmService.ruleGeometry(level, session);
    }

    /** Positional scope for all rules attached to this live session, including rule sources on the floor. */
    public static boolean containsRulePosition(ServerLevel level, BlockPos pos, UUID session) {
        return RealmService.containsRulePosition(level, pos, session);
    }

    public static Optional<RealmEnvironment> environment(ServerPlayer caster) {
        return ownSessionId(caster).flatMap(id -> environment(caster.server, id));
    }

    public static Optional<RealmEnvironment> environment(MinecraftServer server, UUID session) {
        return RealmService.environment(server, session);
    }

    public static boolean isInOwnRealm(ServerPlayer player) {
        return ownSessionId(player).isPresent();
    }

    public static Optional<UUID> ownSessionId(ServerPlayer player) {
        return RealmService.ownSessionId(player);
    }

    public static boolean isInsideOwnRealm(ServerPlayer caster, Entity target) {
        return RealmService.isInsideOwnRealm(caster, target);
    }

    public static boolean isOwnRealmClosing(ServerPlayer caster) {
        return RealmService.isOwnRealmClosing(caster);
    }

    public static boolean isInSession(Entity entity, UUID session) {
        return RealmService.isInSession(entity, session);
    }

    public static boolean isSessionLive(MinecraftServer server, UUID session) {
        return RealmService.isSessionLive(server, session);
    }

    public static boolean blink(ServerPlayer caster, Entity stand, LivingEntity target, Vec3 to) {
        return RealmService.blink(caster, stand, target, to);
    }

    /** Called only after the external Requiem ability successfully performs Return to Zero. */
    public static boolean onReturnToZero(ServerPlayer requiem) {
        return RealmService.onReturnToZero(requiem);
    }

    /** Handles an already accepted Return to Zero during the Heaven formation window. */
    public static Optional<UUID> escapeFormingRealm(ServerPlayer user) {
        return RealmService.escapeFormingRealm(user);
    }

    public record Settings(double pullRadius, double arenaRadius, int seconds, int castSouls,
            int overtimeBase, int overtimeDoublingSeconds, int overtimeMaxSeconds, int maxPulled,
            boolean allowPlayers, boolean homeField, double soulRegenFactor, int cooldownFactor,
            double remoteSpeedFactor, boolean infiniteStamina, boolean unboundRange, boolean instantStep,
            double soulCostFactor, double auraReduction, boolean auraBlocksStandDamage) {
        public static final Settings DEFAULT = new Settings(42, 45, 45, 100, 1, 5, 300, 64, true, true, 3,
                2, 2, true, true, true, 0.1, 0.35, true);

        public Settings withRadius(int radius) {
            return new Settings(Math.max(8, radius - 3), radius, seconds, castSouls, overtimeBase,
                    overtimeDoublingSeconds, overtimeMaxSeconds, maxPulled, allowPlayers, homeField, soulRegenFactor,
                    cooldownFactor, remoteSpeedFactor, infiniteStamina, unboundRange, instantStep, soulCostFactor,
                    auraReduction, auraBlocksStandDamage);
        }

        public Settings {
            if (!Double.isFinite(pullRadius) || !Double.isFinite(arenaRadius)
                    || pullRadius < 1 || arenaRadius < 1 || arenaRadius > 256
                    || seconds < 1 || seconds > 3600 || castSouls < 0 || overtimeBase < 0
                    || overtimeDoublingSeconds < 1 || overtimeMaxSeconds < 0 || overtimeMaxSeconds > 3600
                    || maxPulled < 0 || maxPulled > 512
                    || !Double.isFinite(soulRegenFactor) || soulRegenFactor < 1 || cooldownFactor < 1
                    || !Double.isFinite(remoteSpeedFactor) || remoteSpeedFactor < 1
                    || !Double.isFinite(soulCostFactor) || soulCostFactor < 0 || soulCostFactor > 1
                    || !Double.isFinite(auraReduction) || auraReduction < 0 || auraReduction > 1) {
                throw new IllegalArgumentException("Invalid realm settings");
            }
            pullRadius = Math.min(pullRadius, arenaRadius);
        }
    }
}
