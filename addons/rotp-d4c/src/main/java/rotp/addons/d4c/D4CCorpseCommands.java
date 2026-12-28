package rotp.addons.d4c;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import rotp.addons.d4c.D4CCorpseAdminPayloads.Result;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Row;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Snapshot;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Summary;
import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.State;

/**
 * Operator commands for Corpse Finder and the world registry. World cap edits require permission level 4.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseCommands {
    static final String KEY = "command.rotp_d4c.corpseadmin.";
    private static final Logger LOGGER = LogUtils.getLogger();
    static final List<String> PART_NAMES = List.of("ears", "left_eye", "right_eye", "head", "heart", "left_arm",
            "right_arm", "legs", "thorax", "spine", "complete");
    private static final List<String> ORDINARY_PART_NAMES = PART_NAMES.subList(0, PART_NAMES.size() - 1);
    private static final List<String> RELEASE_PART_NAMES = java.util.stream.Stream.concat(
            PART_NAMES.stream(), java.util.stream.Stream.of("eye_bundle")).toList();

    private D4CCorpseCommands() {}

    static boolean hasPermission(ServerPlayer player, int level) {
        return player.hasPermissions(level) || player.server.isSingleplayerOwner(player.getGameProfile());
    }

    private static boolean hasPermission(CommandSourceStack source, int level) {
        return source.hasPermission(level)
                || source.getEntity() instanceof ServerPlayer player && hasPermission(player, level);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("corpseadmin")
                .requires(source -> hasPermission(source, 2))
                .then(Commands.literal("teleport")
                        .executes(context -> teleport(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> teleport(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("info")
                        .executes(context -> info(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> info(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("reset")
                        .executes(context -> reset(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> reset(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("registry")
                        .executes(context -> registry(context.getSource(), null, 1))
                        .then(Commands.literal("all")
                                .executes(context -> registry(context.getSource(), null, 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(context -> registry(context.getSource(), null,
                                                IntegerArgumentType.getInteger(context, "page")))))
                        .then(Commands.argument("part", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(PART_NAMES, builder))
                                .executes(context -> registry(context.getSource(),
                                        StringArgumentType.getString(context, "part"), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(context -> registry(context.getSource(),
                                                StringArgumentType.getString(context, "part"),
                                                IntegerArgumentType.getInteger(context, "page"))))))
                .then(Commands.literal("limit")
                        .then(Commands.argument("part", StringArgumentType.word())
                                .suggests((context, builder) ->
                                        SharedSuggestionProvider.suggest(ORDINARY_PART_NAMES, builder))
                                .executes(context -> limit(context.getSource(),
                                        StringArgumentType.getString(context, "part"), null))
                                .then(Commands.argument("count", IntegerArgumentType.integer(0,
                                                D4CCorpseAdminPayloads.MAX_LIMIT))
                                        .requires(source -> hasPermission(source, 4))
                                        .executes(context -> limit(context.getSource(),
                                                StringArgumentType.getString(context, "part"),
                                                IntegerArgumentType.getInteger(context, "count"))))))
                .then(Commands.literal("release")
                        .then(Commands.argument("part", StringArgumentType.word())
                                .suggests((context, builder) ->
                                        SharedSuggestionProvider.suggest(RELEASE_PART_NAMES, builder))
                                .executes(context -> release(context.getSource(),
                                        StringArgumentType.getString(context, "part"), null))
                                .then(Commands.argument("instance", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            Item part = releasePartNamed(StringArgumentType.getString(context, "part"));
                                            List<String> tokens = part == null ? List.of()
                                                    : D4CCorpseRegistry.get(context.getSource().getServer())
                                                    .instances(part).stream().filter(D4CCorpseCommands::releasable)
                                                    .map(entry -> entry.token().toString()).toList();
                                            return SharedSuggestionProvider.suggest(tokens, builder);
                                        })
                                        .executes(context -> release(context.getSource(),
                                                StringArgumentType.getString(context, "part"),
                                                StringArgumentType.getString(context, "instance"))))))
                .then(Commands.literal("extract")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("part", StringArgumentType.word())
                                        .suggests((context, builder) ->
                                                SharedSuggestionProvider.suggest(PART_NAMES, builder))
                                        .executes(context -> extract(context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                StringArgumentType.getString(context, "part")))))));
    }

    @Nullable
    static Item partNamed(String name) {
        if (!PART_NAMES.contains(name)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(D4CAddon.id(
                name.equals("complete") ? "complete_saint_corpse" : "saint_corpse_" + name));
        return D4CSaintCorpse.isPart(item) || D4CSaintCorpse.isComplete(item) ? item : null;
    }

    private static int registry(CommandSourceStack source, @Nullable String name, int page) {
        Item selected = name == null ? null : partNamed(name);
        if (name != null && selected == null) {
            source.sendFailure(Component.translatable(KEY + "unknown_part", name));
            return 0;
        }
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(source.getServer());
        Snapshot snapshot = D4CCorpseAdminPayloads.snapshot(source.getServer(), registry, selected, page,
                D4CCorpseAdminPayloads.DEFAULT_PAGE_SIZE, hasPermission(source, 4));
        source.sendSuccess(() -> Component.translatable(KEY + "registry.header",
                Component.translatable(snapshot.enforced() ? KEY + "registry.enforced" : KEY + "registry.not_enforced"),
                snapshot.revision()), false);
        for (Summary summary : snapshot.summaries()) {
            if (selected == null || snapshot.selectedPart().equals(summary.partId())) {
                source.sendSuccess(() -> summarize(summary), false);
            }
        }
        source.sendSuccess(() -> Component.translatable(KEY + "registry.page", snapshot.page(), snapshot.totalPages(),
                snapshot.totalRows()), false);
        for (Row row : snapshot.rows()) {
            source.sendSuccess(() -> describeRow(row), false);
        }
        return 1;
    }

    private static Component summarize(Summary summary) {
        Component part = BuiltInRegistries.ITEM.get(summary.partId()).getDescription();
        if (summary.limit() == D4CCorpseAdminPayloads.NO_LIMIT) {
            return Component.translatable(KEY + "registry.complete_summary", part,
                    summary.issued(), summary.reserved(), summary.temporary());
        }
        return Component.translatable(KEY + "registry.summary", part, summary.ordinaryUsed(), summary.limit(),
                summary.issued(), summary.reserved(), summary.temporary());
    }

    private static Component describeRow(Row row) {
        String screenKey = D4CCorpseAdminPayloads.SCREEN_KEY;
        Component unknown = Component.translatable(screenKey + "unknown");
        Component place = row.position() != null && row.dimension() != null
                ? Component.literal(row.dimension() + " " + row.position().toShortString()) : unknown;
        return Component.translatable(KEY + "registry.row",
                BuiltInRegistries.ITEM.get(row.partId()).getDescription(),
                row.instanceId() != null ? Component.literal(row.instanceId().toString()) : unknown,
                Component.translatable(KEY + "state." + row.state()),
                Component.translatable(screenKey + "holder." + row.holderKind()),
                row.holderId() != null ? Component.literal(row.holderId().toString()) : unknown,
                row.storageId() != null ? Component.literal(row.storageId().toString()) : unknown,
                place, row.lastVerified() >= 0 ? Component.literal(Long.toString(row.lastVerified() / 20L)) : unknown,
                Component.translatable(row.evidence().messageKey()), yesNo(row.forgottenEligible()),
                yesNo(row.temporary()), yesNo(row.pendingConfirmation()));
    }

    private static Component yesNo(boolean value) {
        return Component.translatable(D4CCorpseAdminPayloads.SCREEN_KEY + (value ? "yes" : "no"));
    }

    private static int limit(CommandSourceStack source, String name, @Nullable Integer requested) {
        Item part = partNamed(name);
        if (part == null || !D4CSaintCorpse.isPart(part)) {
            source.sendFailure(Component.translatable(KEY + "limit.unknown_part", name));
            return 0;
        }
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(source.getServer());
        if (requested == null) {
            Summary summary = D4CCorpseAdminPayloads.summarize(registry, part, registry.instances(part));
            source.sendSuccess(() -> summarize(summary), false);
            return 1;
        }
        int previous = registry.limit(part);
        Result result = changeLimit(registry, part, requested, actor(source));
        switch (result) {
            case APPLIED -> source.sendSuccess(() -> Component.translatable(KEY + "limit.changed", part.getDescription(),
                    previous, requested), true);
            case UNCHANGED -> source.sendSuccess(() -> Component.translatable(KEY + "limit.unchanged",
                    part.getDescription(), requested), false);
            case LIMIT_OCCUPIED -> {
                source.sendFailure(Component.translatable(KEY + "limit.occupied", part.getDescription(), requested,
                        registry.ordinaryUsed(part)));
                return 0;
            }
            default -> {
                source.sendFailure(Component.translatable(result.messageKey()));
                return 0;
            }
        }
        return 1;
    }

    static Result changeLimit(D4CCorpseRegistry registry, Item part, int requested, String actor) {
        if (requested < 0 || requested > D4CCorpseAdminPayloads.MAX_LIMIT) {
            return Result.INVALID_LIMIT;
        }
        int previous = registry.limit(part);
        if (requested == previous) {
            return Result.UNCHANGED;
        }
        if (!registry.setLimit(part, requested, actor)) {
            return Result.LIMIT_OCCUPIED;
        }
        LOGGER.info("D4C corpse limit transaction={} world={} actor={} part={} previous={} new={} revision={}",
                UUID.randomUUID(), registry.worldId(), actor, D4CSaintCorpse.id(part), previous, requested,
                registry.revision());
        return Result.APPLIED;
    }

    private static String actor(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player ? actor(player) : source.getTextName();
    }

    static String actor(ServerPlayer player) {
        return player.getGameProfile().getName() + " (" + player.getUUID() + ")";
    }

    private static boolean releasable(Entry entry) {
        return entry.token() != null && entry.state() != State.IN_COMPLETE && entry.state() != State.IN_EYE_BUNDLE;
    }

    @Nullable
    private static Item releasePartNamed(String name) {
        return "eye_bundle".equals(name) ? D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get() : partNamed(name);
    }

    private static void explainGroupedRelease(CommandSourceStack source, Item part, Entry entry) {
        String key = entry.state() == State.IN_EYE_BUNDLE ? "release_in_eye_bundle" : "release_in_complete";
        source.sendFailure(Component.translatable(KEY + key, part.getDescription(),
                entry.group == null ? "?" : entry.group.toString()));
    }

    private static int release(CommandSourceStack source, String name, @Nullable String instance) {
        Item part = releasePartNamed(name);
        if (part == null) {
            source.sendFailure(Component.translatable(KEY + "unknown_part", name));
            return 0;
        }
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(source.getServer());
        List<Entry> entries = registry.instances(part);
        Entry selected;
        if (instance == null) {
            List<Entry> releasable = entries.stream().filter(D4CCorpseCommands::releasable).toList();
            if (releasable.size() > 1) {
                source.sendFailure(Component.translatable(KEY + "release_ambiguous", part.getDescription(),
                        releasable.size(), name));
                return 0;
            }
            if (releasable.isEmpty()) {
                if (entries.size() == 1) {
                    explainGroupedRelease(source, part, entries.getFirst());
                }
                else if (entries.isEmpty()) {
                    source.sendFailure(Component.translatable(KEY + "release_nothing", part.getDescription()));
                }
                else {
                    source.sendFailure(Component.translatable(KEY + "release_ambiguous", part.getDescription(),
                            entries.size(), name));
                }
                return 0;
            }
            selected = releasable.getFirst();
        }
        else {
            UUID token = parseInstance(instance);
            if (token == null) {
                source.sendFailure(Component.translatable(KEY + "release_invalid_instance", instance));
                return 0;
            }
            selected = entries.stream().filter(entry -> token.equals(entry.token())).findFirst().orElse(null);
            if (selected == null) {
                source.sendFailure(Component.translatable(KEY + "release_missing_instance", part.getDescription(),
                        instance));
                return 0;
            }
            if (!releasable(selected)) {
                explainGroupedRelease(source, part, selected);
                return 0;
            }
        }
        UUID token = selected.token();
        State previous = selected.state();
        int previousCount = entries.size();
        if (token == null || !registry.release(part, token)) {
            source.sendFailure(Component.translatable(KEY + "release_missing_instance", part.getDescription(),
                    String.valueOf(token)));
            return 0;
        }
        LOGGER.info("D4C corpse release transaction={} world={} actor={} part={} instance={} previous={} new={} "
                        + "previousCount={} newCount={} revision={}",
                UUID.randomUUID(), registry.worldId(), actor(source), D4CSaintCorpse.id(part), token, previous,
                State.UNASSIGNED, previousCount, registry.instances(part).size(), registry.revision());
        source.sendSuccess(() -> Component.translatable(KEY + "released", part.getDescription(), token.toString()), true);
        return 1;
    }

    @Nullable
    private static UUID parseInstance(String value) {
        try {
            UUID token = UUID.fromString(value);
            return token.toString().equalsIgnoreCase(value) ? token : null;
        }
        catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static int extract(CommandSourceStack source, ServerPlayer player, String name) {
        Item part = partNamed(name);
        if (part == null || !D4CSaintCorpse.isPart(part)) {
            source.sendFailure(Component.translatable(KEY + "unknown_part", name));
            return 0;
        }
        if (!D4CSaintCorpse.absorbed(player).contains(D4CSaintCorpse.id(part))) {
            source.sendFailure(Component.translatable(KEY + "not_absorbed", player.getDisplayName(),
                    part.getDescription()));
            return 0;
        }
        ServerPlayer receiver = source.getEntity() instanceof ServerPlayer self ? self : player;
        ItemStack stack = D4CCorpseEvents.takeOut(player.serverLevel(), player.getUUID(), player, part, receiver,
                receiver.blockPosition());
        if (stack.isEmpty()) {
            return 0;
        }
        D4CCorpseEvents.give(receiver, stack);
        source.sendSuccess(() -> Component.translatable(KEY + "extracted", part.getDescription(),
                player.getDisplayName()), true);
        return 1;
    }

    private static int teleport(CommandSourceStack source, ServerPlayer player) throws CommandSyntaxException {
        BlockPos target = D4CCorpseFinderService.targetPos(player);
        if (target == null) {
            source.sendFailure(Component.translatable(KEY + "no_target", player.getDisplayName()));
            return 0;
        }
        ServerLevel overworld = player.server.getLevel(Level.OVERWORLD);
        if (overworld == null) {
            return 0;
        }
        player.teleportTo(overworld, target.getX() + 0.5D, target.getY() + 1, target.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        source.sendSuccess(() -> Component.translatable(KEY + "teleported", player.getDisplayName(),
                target.getX(), target.getY(), target.getZ()), true);
        return 1;
    }

    private static int info(CommandSourceStack source, ServerPlayer player) {
        BlockPos target = D4CCorpseFinderService.targetPos(player);
        Item part = D4CCorpseFinderService.currentTarget(player);
        if (target == null || part == null) {
            source.sendFailure(Component.translatable(KEY + "no_target", player.getDisplayName()));
            return 0;
        }
        double distance = player.level().dimension().equals(Level.OVERWORLD)
                ? Math.sqrt(player.blockPosition().distSqr(target)) : -1.0D;
        source.sendSuccess(() -> Component.translatable(KEY + "info", player.getDisplayName(),
                part.getDescription(), target.getX(), target.getY(), target.getZ(),
                distance < 0.0D ? Component.translatable(KEY + "other_dimension")
                        : Component.literal(String.format("%.1f", distance)),
                Component.translatable(D4CCorpseFinderService.palmPlaced(player)
                        ? KEY + "palm_standing" : KEY + "palm_waiting")), false);
        return 1;
    }

    private static int reset(CommandSourceStack source, ServerPlayer player) {
        if (!D4CCorpseFinderService.resetFinder(player)) {
            source.sendFailure(Component.translatable(KEY + "nothing_to_reset", player.getDisplayName()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(KEY + "reset", player.getDisplayName()), true);
        return 1;
    }
}
