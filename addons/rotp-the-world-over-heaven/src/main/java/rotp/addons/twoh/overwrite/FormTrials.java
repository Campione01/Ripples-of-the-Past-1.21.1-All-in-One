package rotp.addons.twoh.overwrite;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.mixin.BlockEntityLevelAccessor;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.WorldCopies;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

/**
 * Finds out which of all registered kinds can really be made, before anybody can pick one. Each is made once, aside: nothing
 * of it comes into a world or is saved. What fails, here or later in play, is offered to nobody until the server stops.
 * Server thread.
 */
public final class FormTrials {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** So long the trials may hold up one tick, but for a single kind that takes longer. */
    private static final long TICK_BUDGET_NANOS = 2_000_000;
    private static final double NANOS_PER_MILLISECOND = 1_000_000;
    /**
     * A body is tried so far above the highest place for a block. Some look for players near them while they are read, to show
     * them a boss bar; the game's own follow range ends at 2048 blocks, and up there no question about a block loads a chunk.
     */
    private static final int TRIAL_ABOVE_WORLD_BLOCKS = 10_000;
    private static final String MADE = "";
    /** So many causes of a failure are looked at; some go round in a circle. */
    private static final int CAUSES = 16;
    /** The kinds without a body, each with whether that is so on the client: asked by both sides from their own threads. */
    private static final Set<Map.Entry<EntityType<?>, Boolean>> BODILESS = ConcurrentHashMap.newKeySet();

    private static @Nullable FormTrials running;
    private static Consumer<MinecraftServer> changed = server -> {};

    private final ServerLevel level;
    /** By the kind itself, an {@link EntityType}, a {@link Block} or an {@link Item}: why it is left out, or {@link #MADE}. */
    final Map<Object, String> tried = new IdentityHashMap<>();
    private final Iterator<Runnable> rest;
    private long spentNanos;
    private long longestNanos;

    private FormTrials(MinecraftServer server) {
        level = server.overworld();
        rest = Stream.of(
                BuiltInRegistries.ENTITY_TYPE.stream().<Runnable>map(kind -> () -> OverwriteEntityCatalogue.formResult(kind, level)),
                BuiltInRegistries.BLOCK.stream().<Runnable>map(kind -> () -> passes(kind)),
                BuiltInRegistries.ITEM.stream().<Runnable>map(kind -> () -> passes(kind))).flatMap(kinds -> kinds).iterator();
    }

    /** @param onChange hears of it when more kinds are known, or one is left out from now on */
    public static void register(IEventBus bus, Consumer<MinecraftServer> onChange) {
        changed = onChange;
        bus.addListener(ServerTickEvent.Post.class, event -> of(event.getServer()).goOn());
        bus.addListener(ServerStoppedEvent.class, event -> running = null);
    }

    static FormTrials of(MinecraftServer server) {
        if (running == null || running.level.getServer() != server) running = new FormTrials(server);
        return running;
    }

    public static boolean makes(MinecraftServer server, EntityType<?> kind) {
        return of(server).passes(kind);
    }

    public static boolean makes(MinecraftServer server, Block kind) {
        return of(server).passes(kind);
    }

    public static boolean makes(MinecraftServer server, Item kind) {
        return of(server).passes(kind);
    }

    /** All that is left out so far, with the reason, by registry and id. */
    public static Map<String, String> leftOut(MinecraftServer server) {
        var out = new TreeMap<String, String>();
        of(server).tried.forEach((kind, reason) -> {
            if (!reason.isEmpty()) out.put(name(kind), reason);
        });
        return out;
    }

    /** The ids of those of one registry that are left out so far. */
    public static <T> Set<ResourceLocation> leftOut(MinecraftServer server, Registry<T> registry) {
        var tried = of(server).tried;
        return registry.stream().filter(kind -> !tried.getOrDefault(kind, MADE).isEmpty()).map(registry::getKey)
                .collect(Collectors.toSet());
    }

    /** Whether it has been tried, with whatever result. */
    static boolean knows(MinecraftServer server, EntityType<?> kind) {
        return of(server).tried.containsKey(kind);
    }

    /** Tries all that is left at once, however long it takes. */
    public static void finish(MinecraftServer server) {
        var trials = of(server);
        while (trials.rest.hasNext()) trials.goOn();
    }

    /**
     * Runs the step of a change that brings the new thing about. If its mod breaks that off, nobody is offered the kind any more.
     *
     * @throws IllegalStateException in that case; the caller sees to it that everything is as it was before
     */
    public static <T> T making(MinecraftServer server, ConversionResult form, Supplier<T> step) {
        try {
            return step.get();
        } catch (RuntimeException | LinkageError failure) {
            brokeOff(server, form, failure.toString(), failure);
            throw new IllegalStateException(form.word() + " could not be made", failure);
        }
    }

    /**
     * Whether the failure came out of the code of one of these.
     *
     * @param who a block and its block entity, or null; the game's own classes among theirs do not count
     */
    public static boolean isOf(Throwable failure, Object... who) {
        var classes = Stream.of(who).filter(Objects::nonNull).<Class<?>>mapMulti((one, out) -> {
            for (Class<?> type = one.getClass(); type != null; type = type.getSuperclass()) out.accept(type);
        }).map(Class::getName).filter(name -> !name.startsWith("net.minecraft.") && !name.startsWith("java.")).collect(Collectors.toSet());
        return Stream.iterate(failure, Objects::nonNull, Throwable::getCause).limit(CAUSES).flatMap(one -> Stream.of(one.getStackTrace()))
                .anyMatch(step -> classes.contains(step.getClassName()));
    }

    /**
     * A change into this broke off in play, or what was made went away by itself: nobody is offered it any more. Whoever calls
     * this sees to it that everything is as it was before.
     *
     * @param failure null when nothing was thrown
     */
    public static void brokeOff(MinecraftServer server, ConversionResult form, String reason, @Nullable Throwable failure) {
        Object kind = switch (form.kind()) {
            case CREATURE, OBJECT -> form.entityType().orElse(null);
            case BLOCK -> BuiltInRegistries.BLOCK.getOptional(form.id()).orElse(null);
            case ITEM -> BuiltInRegistries.ITEM.getOptional(form.id()).orElse(null);
        };
        if (kind == null || !of(server).tried.getOrDefault(kind, MADE).isEmpty()) return;
        LOGGER.error("{} cannot be made and is no longer offered: {}", name(kind), reason, failure);
        of(server).tried.put(kind, reason);
        changed.accept(server);
    }

    private void goOn() {
        if (!rest.hasNext()) return;
        long since = System.nanoTime();
        long now = since;
        while (rest.hasNext() && now - since < TICK_BUDGET_NANOS) {
            long before = now;
            rest.next().run();
            now = System.nanoTime();
            longestNanos = Math.max(longestNanos, now - before);
        }
        spentNanos += now - since;
        if (rest.hasNext()) return;
        LOGGER.info("Forms: tried {} kinds in {} ms, the longest {} ms; left out: {}", tried.size(),
                Math.round(spentNanos / NANOS_PER_MILLISECOND), Math.round(longestNanos / NANOS_PER_MILLISECOND),
                leftOut(level.getServer()));
        changed.accept(level.getServer());
    }

    private boolean passes(Object kind) {
        String known = tried.get(kind);
        if (known == null) {
            known = reason(switch (kind) {
                case EntityType<?> type -> () -> body(type);
                case Block block -> () -> block(block);
                case Item item -> () -> item(item);
                default -> throw new IllegalArgumentException("Not a kind of a form: " + kind);
            }, kind);
            tried.put(kind, known);
        }
        return known.isEmpty();
    }

    private static String reason(Supplier<String> trial, Object kind) {
        try {
            return trial.get();
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("{} cannot be made aside, so it is not offered as a form", name(kind), failure);
            return failure.toString();
        }
    }

    private String body(EntityType<?> type) {
        if (!type.canSerialize()) return "never saved, so it would be gone with its chunk";
        Entity sample = sample(type, level);
        if (sample == null) return "its mod makes none";
        if (sample instanceof LivingEntity living && !(living.getMaxHealth() > 0)) return "has no health";
        // Others show and measure the sample, so it is not moved.
        Entity body = type.create(level);
        if (body == null) return "its mod makes none";
        try {
            // Before the copy is taken: the core reads it back once by itself then, at the place that is saved in it.
            body.setPos(body.getX(), level.getMaxBuildHeight() + TRIAL_ABOVE_WORLD_BLOCKS, body.getZ());
            // The game saves it like this, and there a failure would cost the world.
            body.saveWithoutId(new CompoundTag());
            var copy = WorldCopies.takeEntity(body);
            return copy != null && WorldCopies.canMake(level, EntityCopy.of(copy.data(), null)) ? MADE
                    : "does not come back from its own saved data";
        } finally {
            KeptBodies.putAway(body);
        }
    }

    private String block(Block block) {
        var state = block.defaultBlockState();
        BlockEntity made = block instanceof EntityBlock maker ? maker.newBlockEntity(BlockPos.ZERO, state) : null;
        return made == null || comesBack(made, level) ? MADE : "its block entity does not come back from its own saved data";
    }

    /**
     * Saved with its level known, as the game does it, but without {@link BlockEntity#setLevel}: some mods write down there that
     * the block stands in that level, and let go of it only when the block is broken.
     */
    static boolean comesBack(BlockEntity made, ServerLevel level) {
        ((BlockEntityLevelAccessor) made).rotpTwoh$level(level);
        var saved = made.saveWithFullMetadata(level.registryAccess());
        return BlockEntity.loadStatic(made.getBlockPos(), made.getBlockState(), saved, level.registryAccess()) != null;
    }

    private String item(Item item) {
        if (item == Items.AIR) return MADE;
        ItemStack stack = item.getDefaultInstance();
        if (stack.isEmpty()) return "its stack is empty";
        return ItemStack.parse(level.registryAccess(), stack.save(level.registryAccess())).isPresent() ? MADE
                : "does not come back from its own saved data";
    }

    /** The core's body of this kind that is in no world; null when there is none, whatever its mod broke off with. */
    @Nullable
    public static Entity sample(EntityType<?> type, Level level) {
        var asked = Map.<EntityType<?>, Boolean>entry(type, level.isClientSide);
        if (BODILESS.contains(asked)) return null;
        try {
            return EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level);
        } catch (LinkageError failure) {
            // The core catches, tells and remembers everything else.
            BODILESS.add(asked);
            LOGGER.warn("{} has no body on this side", EntityType.getKey(type), failure);
            return null;
        }
    }

    private static String name(Object kind) {
        return switch (kind) {
            case EntityType<?> type -> "entity " + EntityType.getKey(type);
            case Block block -> "block " + BuiltInRegistries.BLOCK.getKey(block);
            case Item item -> "item " + BuiltInRegistries.ITEM.getKey(item);
            default -> Objects.toString(kind);
        };
    }
}
