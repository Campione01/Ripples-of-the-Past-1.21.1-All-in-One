package rotp.addons.twoh;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import rotp.core.api.sinner.SinnerSoulLedger;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.resources.ResourceKey;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohCommands {
    private TwohCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var root = literal("twoh").requires(source -> source.hasPermission(2));

        var soul = literal("soul");
        soul.then(literal("get").then(argument("player", EntityArgument.player()).executes(context -> {
            var player = EntityArgument.getPlayer(context, "player");
            context.getSource().sendSuccess(() -> message("soul.get", player.getName(), TwohSoulEnergy.get(player)), false);
            return 1;
        })));
        soul.then(literal("set").then(argument("player", EntityArgument.player())
                .then(argument("amount", LongArgumentType.longArg(0)).executes(context -> {
                    var player = EntityArgument.getPlayer(context, "player");
                    TwohSoulEnergy.set(player, LongArgumentType.getLong(context, "amount"));
                    context.getSource().sendSuccess(() -> message("soul.set", player.getName(), TwohSoulEnergy.get(player)), true);
                    return 1;
                }))));
        soul.then(literal("add").then(argument("player", EntityArgument.player())
                .then(argument("amount", LongArgumentType.longArg()).executes(context -> {
                    var player = EntityArgument.getPlayer(context, "player");
                    long amount = LongArgumentType.getLong(context, "amount");
                    TwohSoulEnergy.add(player, amount);
                    context.getSource().sendSuccess(() -> message("soul.add", player.getName(), amount,
                            TwohSoulEnergy.get(player)), true);
                    return 1;
                }))));
        root.then(soul);
        root.then(rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesReport.command());
        root.then(literal("scarcity").then(argument("id", ResourceLocationArgument.id())
                .executes(context -> TwohItemScarcity.report(context.getSource(),
                        ResourceLocationArgument.getId(context, "id")))));

        root.then(literal("ascend").then(argument("player", EntityArgument.player()).executes(context -> {
            var player = EntityArgument.getPlayer(context, "player");
            if (!TwohAscension.ascend(player)) {
                context.getSource().sendFailure(message("ascend.failed", player.getName()));
                return 0;
            }
            context.getSource().sendSuccess(() -> message("ascend.success", player.getName()), true);
            return 1;
        })));
        root.then(literal("regress").then(argument("player", EntityArgument.player()).executes(context -> {
            var player = EntityArgument.getPlayer(context, "player");
            if (!TwohAscension.regress(player)) {
                context.getSource().sendFailure(message("regress.failed", player.getName()));
                return 0;
            }
            context.getSource().sendSuccess(() -> message("regress.success", player.getName()), true);
            return 1;
        })));
        root.then(literal("diary").then(argument("player", EntityArgument.player())
                .then(argument("kind", StringArgumentType.word())
                        .then(argument("count", IntegerArgumentType.integer(0)).executes(TwohCommands::setDiary)))));

        root.then(literal("revive")
                .then(literal("list").then(argument("player", EntityArgument.player()).executes(context -> {
                    var source = context.getSource();
                    var player = EntityArgument.getPlayer(context, "player");
                    var rows = ReviveRecords.get(source.getServer()).deadFor(player.getUUID());
                    source.sendSuccess(() -> message("revive.list", player.getName(), rows.size()), false);
                    for (var row : rows) {
                        source.sendSuccess(() -> message("revive.entry", row.id(), row.snapshot().name()), false);
                    }
                    return rows.size();
                })))
                .then(literal("forget").then(argument("record", UuidArgument.uuid()).executes(context -> {
                    var source = context.getSource();
                    var id = UuidArgument.getUuid(context, "record");
                    if (!ReviveRecords.get(source.getServer()).forget(id)) {
                        source.sendFailure(message("revive.no_record", id));
                        return 0;
                    }
                    source.sendSuccess(() -> message("revive.forgotten", id), true);
                    return 1;
                }))));

        var rules = literal("rules");
        rules.then(literal("list").executes(context -> listRules(context.getSource())));
        rules.then(literal("remove").then(argument("id", LongArgumentType.longArg())
                .executes(context -> removeRule(context.getSource(), LongArgumentType.getLong(context, "id")))));
        rules.then(literal("clear")
                .executes(context -> clearRules(context.getSource(), null))
                .then(argument("dimension", DimensionArgument.dimension())
                        .executes(context -> clearRules(context.getSource(),
                                DimensionArgument.getDimension(context, "dimension").dimension()))));
        root.then(rules);

        root.then(literal("overwrites")
                .then(literal("list")
                        .then(literal("here").executes(context -> listStates(context.getSource(), null)))
                        .then(argument("player", EntityArgument.player()).executes(context ->
                                listStates(context.getSource(), EntityArgument.getPlayer(context, "player")))))
                .then(literal("revert").then(argument("id", UuidArgument.uuid()).executes(context -> {
                    var source = context.getSource();
                    var id = UuidArgument.getUuid(context, "id");
                    if (!OverwriteStates.restore(source.getServer(), id)
                            && !ConversionService.restoreAsAdmin(source.getServer(), id).success()
                            && !BlockOverwrites.revoke(source.getServer(), id)) {
                        source.sendFailure(message("overwrites.restore_missing", id.toString()));
                        return 0;
                    }
                    source.sendSuccess(() -> message("overwrites.restored", id.toString()), true);
                    return 1;
                })))
                .then(literal("clear").then(argument("player", EntityArgument.player()).executes(context -> {
                    var source = context.getSource();
                    var player = EntityArgument.getPlayer(context, "player");
                    int cleared = 0;
                    for (var record : OverwriteStates.authored(player)) {
                        if (OverwriteStates.restore(source.getServer(), record.id())) {
                            cleared++;
                        }
                    }
                    int count = cleared;
                    source.sendSuccess(() -> message("overwrites.cleared", player.getName(), count), true);
                    return count;
                }))));

        root.then(literal("overwrite").then(literal("reload").executes(context -> {
            var source = context.getSource();
            var server = source.getServer();
            server.reloadResources(server.getPackRepository().getSelectedIds()).whenComplete((result, error) -> {
                if (error != null) {
                    source.sendFailure(message("overwrite.reload_failed"));
                }
                else {
                    source.sendSuccess(() -> message("overwrite.reloaded"), true);
                }
            });
            return 1;
        })));

        var owned = literal("owned");
        owned.then(literal("list").then(argument("player", EntityArgument.player()).executes(context -> {
            var player = EntityArgument.getPlayer(context, "player");
            var ids = TwohOwnedItems.ownedIds(player).stream().sorted().map(Object::toString).toList();
            context.getSource().sendSuccess(() -> message("owned.list", player.getDisplayName(), String.join(", ", ids)), false);
            return ids.size();
        })));
        owned.then(literal("add").then(argument("player", EntityArgument.player())
                .then(argument("item", ItemArgument.item(event.getBuildContext()))
                        .executes(context -> updateOwnedItem(context, true)))));
        owned.then(literal("remove").then(argument("player", EntityArgument.player())
                .then(argument("item", ItemArgument.item(event.getBuildContext()))
                        .executes(context -> updateOwnedItem(context, false)))));
        owned.then(literal("clear").then(argument("player", EntityArgument.player()).executes(context -> {
            var player = EntityArgument.getPlayer(context, "player");
            int count = TwohOwnedItems.ownedIds(player).size();
            TwohOwnedItems.clear(player);
            context.getSource().sendSuccess(() -> message("owned.clear", player.getDisplayName(), count), true);
            return count;
        })));
        root.then(owned);

        event.getDispatcher().register(root);
    }

    private static int updateOwnedItem(CommandContext<CommandSourceStack> context, boolean add)
            throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "player");
        var item = ItemArgument.getItem(context, "item").getItem();
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        boolean changed = add ? TwohOwnedItems.add(player, item) : TwohOwnedItems.remove(player, item);
        if (!changed) {
            context.getSource().sendFailure(message(add ? "owned.already_known" : "owned.missing", player.getDisplayName(), id));
            return 0;
        }
        context.getSource().sendSuccess(() -> message(add ? "owned.add" : "owned.remove", player.getDisplayName(), id), true);
        return 1;
    }

    private static int listRules(CommandSourceStack source) {
        var zones = TwohWorldRules.allZones(source.getServer()).stream()
                .sorted(Comparator.comparingLong(WorldRuleZone::id)).toList();
        if (zones.isEmpty()) {
            source.sendSuccess(() -> ruleMessage("none", "No matching world rules"), false);
        }
        for (var zone : zones) {
            String rule = zone.option().isEmpty() ? zone.rule().toString() : zone.rule() + "=" + zone.option();
            Scope scope = zone.scope() == Scope.SERVER ? Scope.UNIVERSE : zone.scope();
            Component location = spansDimensions(zone)
                    ? ruleMessage("all_dimensions", "All dimensions") : Component.literal(zone.dimension().location().toString());
            source.sendSuccess(() -> ruleMessage("entry", "#%1$s %2$s [%3$s / %4$s] %5$s (%6$s)", Long.toString(zone.id()), rule,
                    scope.name().toLowerCase(Locale.ROOT), zone.form().name().toLowerCase(Locale.ROOT),
                    location, zone.ownerName()), false);
        }
        return zones.size();
    }

    private static int removeRule(CommandSourceStack source, long id) {
        if (!TwohWorldRules.remove(source.getServer(), id)) {
            source.sendFailure(ruleMessage("missing", "No world rule #%s", Long.toString(id)));
            return 0;
        }
        source.sendSuccess(() -> ruleMessage("removed", "Removed world rule #%s", Long.toString(id)), true);
        return 1;
    }

    private static int clearRules(CommandSourceStack source, @Nullable ResourceKey<Level> dimension) {
        int removed = 0;
        for (var zone : TwohWorldRules.allZones(source.getServer())) {
            if (dimension != null && (spansDimensions(zone) || !dimension.equals(zone.dimension()))) continue;
            if (TwohWorldRules.remove(source.getServer(), zone.id())) {
                removed++;
            }
        }
        int count = removed;
        source.sendSuccess(() -> ruleMessage("cleared", "Removed %s world rules", count), true);
        return count;
    }

    private static boolean spansDimensions(WorldRuleZone zone) {
        return zone.scope() == Scope.UNIVERSE || zone.scope() == Scope.SERVER;
    }

    private static Component ruleMessage(String key, String fallback, Object... values) {
        return Component.translatableWithFallback("commands.rotp_twoh.rules." + key, fallback, values);
    }

    private static int listStates(CommandSourceStack source, ServerPlayer author) {
        int count = 0;
        if (author != null) {
            for (var record : OverwriteStates.authored(author)) {
                source.sendSuccess(() -> message("overwrites.entry", record.id().toString(), record.operation().toString(),
                        record.description()), false);
                count++;
            }
            for (var record : ConversionService.recordsFor(author)) {
                source.sendSuccess(() -> message("overwrites.entry", record.id().toString(),
                        TheWorldOverHeavenAddon.id("form").toString(), TwohOverwriteView.conversionName(record)), false);
                count++;
            }
            for (var level : source.getServer().getAllLevels()) {
                count += listBlocks(source, BlockOverwrites.list(level, author.getUUID(), null));
            }
        }
        else {
            var area = new AABB(source.getPosition(), source.getPosition()).inflate(16);
            for (var entity : source.getLevel().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area)) {
                for (var record : OverwriteStates.records(entity)) {
                    source.sendSuccess(() -> message("overwrites.entry", record.id().toString(), record.operation().toString(),
                            entity.getDisplayName()), false);
                    count++;
                }
            }
            count += listBlocks(source, BlockOverwrites.list(source.getLevel(), null, area));
        }
        return count;
    }

    private static int listBlocks(CommandSourceStack source, List<BlockOverwrites.ListedWrite> rows) {
        for (var row : rows) {
            source.sendSuccess(() -> message("overwrites.entry", row.id().toString(), row.operation().toString(),
                    row.dimension() + " " + row.position().toShortString()), false);
        }
        return rows.size();
    }

    private static int setDiary(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "player");
        ItemStack diary = player.getMainHandItem().is(TwohItems.DIO_DIARY.get())
                ? player.getMainHandItem() : player.getOffhandItem();
        if (!diary.is(TwohItems.DIO_DIARY.get())) {
            context.getSource().sendFailure(message("diary.no_diary", player.getName()));
            return 0;
        }
        String kind = StringArgumentType.getString(context, "kind");
        int count = IntegerArgumentType.getInteger(context, "count");
        if (!SinnerSoulLedger.setKind(diary, kind, count)) {
            context.getSource().sendFailure(message("diary.unknown_kind", kind));
            return 0;
        }
        context.getSource().sendSuccess(() -> message("diary.set", player.getName(), kind, count), true);
        return 1;
    }

    private static Component message(String key, Object... values) {
        return Component.translatable("commands.rotp_twoh." + key, values);
    }
}
