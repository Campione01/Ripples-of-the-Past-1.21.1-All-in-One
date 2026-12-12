package rotp.addons.spin.command;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Locale;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinPage;
import rotp.addons.spin.power.SpinSkill;
import rotp.addons.spin.power.SpinTeachers;
import rotp.core.command.commands.JojoCommandsCommand;

public final class SpinCommands {
    private static final String ENERGY = "commands.rotp_spin.spinenergy";
    private static final String LESSON = "commands.rotp_spin.spinlesson";
    private static final String SKILLS = "commands.rotp_spin.spinskills";
    public static final String LEARN_ALL_COMMAND = "/spinskills learn_all";
    private static final SimpleCommandExceptionType INVALID_RATIO =
            new SimpleCommandExceptionType(Component.translatable(ENERGY + ".set.ratio.invalid"));
    private static final DynamicCommandExceptionType NO_SPIN =
            new DynamicCommandExceptionType(name -> Component.translatable(ENERGY + ".failed.single.no_spin", name));
    private static final DynamicCommandExceptionType NO_GROUP_SPIN =
            new DynamicCommandExceptionType(count -> Component.translatable(ENERGY + ".failed.multiple.no_spin", count));
    private static final DynamicCommandExceptionType UNKNOWN_SKILL =
            new DynamicCommandExceptionType(name -> Component.translatable(SKILLS + ".unknown", name));

    private SpinCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("spinenergy").requires(source -> source.hasPermission(2))
                .then(Commands.literal("set").then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.argument("amount", FloatArgumentType.floatArg(0.0F))
                                .executes(ctx -> setEnergy(ctx, false))
                                .then(Commands.literal("points").executes(ctx -> setEnergy(ctx, false)))
                                .then(Commands.literal("ratio").executes(ctx -> setEnergy(ctx, true))))))
                .then(Commands.literal("get").then(Commands.argument("target", EntityArgument.player())
                        .executes(SpinCommands::getEnergy))));
        dispatcher.register(Commands.literal("spinlesson").requires(source -> source.hasPermission(2))
                .then(Commands.literal("set").then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.argument("lesson", IntegerArgumentType.integer(1, 5))
                                .executes(SpinCommands::setLesson))))
                .then(Commands.literal("get").then(Commands.argument("target", EntityArgument.player())
                        .executes(SpinCommands::getLesson))));
        dispatcher.register(Commands.literal("spinskills").executes(ctx -> listSkills(ctx, 0))
                .then(Commands.literal("list").executes(ctx -> listSkills(ctx, 0))
                        .then(Commands.argument("lesson", IntegerArgumentType.integer(1, 5))
                                .executes(ctx -> listSkills(ctx, IntegerArgumentType.getInteger(ctx, "lesson")))))
                .then(Commands.literal("learn").then(Commands.argument("skill", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(SpinSkill.ordered().stream()
                                .filter(skill -> skill.source() == SpinSkill.Source.TEACHER).map(SpinSkill::id), builder))
                        .executes(SpinCommands::learnSkill)))
                .then(Commands.literal("learn_all").executes(SpinCommands::learnAll)));
        JojoCommandsCommand.addCommand("spinenergy");
        JojoCommandsCommand.addCommand("spinlesson");
        JojoCommandsCommand.addCommand("spinskills");
    }

    private static int getEnergy(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var target = EntityArgument.getPlayer(context, "target");
        var data = required(target);
        float energy = SpinData.energy(target);
        float max = data.getCommandMaxEnergy(target);
        context.getSource().sendSuccess(() -> Component.translatable(ENERGY + ".get.success", target.getDisplayName(),
                String.format(Locale.ROOT, "%.1f", energy), String.format(Locale.ROOT, "%.1f", max),
                percent(max > 0 ? energy / (double) max : 0)), false);
        return (int) energy;
    }

    private static int setEnergy(CommandContext<CommandSourceStack> context, boolean ratio) throws CommandSyntaxException {
        var targets = EntityArgument.getPlayers(context, "targets");
        float amount = FloatArgumentType.getFloat(context, "amount");
        if (ratio && amount > 1.0F) throw INVALID_RATIO.create();
        var affected = new ArrayList<ServerPlayer>();
        for (ServerPlayer player : targets) {
            var data = SpinData.of(player).orElse(null);
            if (data == null) continue;
            data.setCommandEnergy(player, ratio ? amount * data.getCommandMaxEnergy(player) : amount);
            affected.add(player);
        }
        requireAny(targets, affected.size());
        String unit = ratio ? "ratio" : "points";
        Object displayAmount = ratio ? percent(amount) : amount;
        context.getSource().sendSuccess(() -> affected.size() == 1
                ? Component.translatable(ENERGY + ".set.success.single." + unit, displayAmount, affected.getFirst().getDisplayName())
                : Component.translatable(ENERGY + ".set.success.multiple." + unit, displayAmount, affected.size()), true);
        return affected.size();
    }

    private static int getLesson(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var target = EntityArgument.getPlayer(context, "target");
        var data = required(target);
        context.getSource().sendSuccess(() -> Component.translatable(LESSON + ".get.success", target.getDisplayName(),
                data.lesson(), Component.translatable("rotp_spin.lesson." + data.lesson()), data.ballHits(),
                SpinConfig.LESSON2_BALL_HITS.get(), data.hijacks(), SpinConfig.LESSON3_HIJACKS.get(), data.goldenHits()), false);
        return data.lesson();
    }

    private static int setLesson(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var targets = EntityArgument.getPlayers(context, "targets");
        int lesson = IntegerArgumentType.getInteger(context, "lesson");
        var affected = new ArrayList<ServerPlayer>();
        for (ServerPlayer player : targets) {
            var data = SpinData.of(player).orElse(null);
            if (data == null) continue;
            data.setLesson(player, lesson, true);
            affected.add(player);
        }
        requireAny(targets, affected.size());
        context.getSource().sendSuccess(() -> affected.size() == 1
                ? Component.translatable(LESSON + ".set.success.single", affected.getFirst().getDisplayName(), lesson)
                : Component.translatable(LESSON + ".set.success.multiple", affected.size(), lesson), true);
        return affected.size();
    }

    private static int listSkills(CommandContext<CommandSourceStack> context, int lesson) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        var page = required(player).page(player);
        var current = page.lessons().get(page.lesson() - 1);
        source.sendSuccess(() -> Component.translatable(SKILLS + ".progress",
                page.lesson(), current.title(), page.mastery(), SpinData.MAX_MASTERY), false);
        source.sendSuccess(() -> Component.translatable(SKILLS + ".practice",
                current.practice().title(), current.progress(), current.target()), false);
        source.sendSuccess(() -> page.teacher().<Component>map(teacher -> Component.translatable(SKILLS + ".teacher",
                teacher.name(), String.format(Locale.ROOT, "%.1f", teacher.distance())))
                .orElseGet(() -> Component.translatable(SpinPage.SkillStatus.TEACHER_REQUIRED.translationKey())), false);
        var rows = page.skills().stream().filter(row -> lesson == 0 || row.skill().lesson() == lesson).toList();
        for (var row : rows) {
            source.sendSuccess(() -> Component.translatable(SKILLS + ".row", row.skill().title(), row.statusText()), false);
        }
        return rows.size();
    }

    private static int learnSkill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        var data = required(player);
        String id = StringArgumentType.getString(context, "skill");
        var skill = SpinSkill.byId(id);
        if (skill == null) throw UNKNOWN_SKILL.create(id);
        boolean known = data.hasSkill(player, skill);
        var result = data.learnSkill(player, skill);
        if (result == SpinPage.SkillStatus.LEARNED) {
            source.sendSuccess(() -> Component.translatable(SKILLS + (known ? ".already_learned" : ".learned"), skill.title()), false);
            return known ? 0 : 1;
        }
        for (var row : data.page(player).skills()) {
            if (row.skill() == skill) source.sendFailure(Component.translatable(SKILLS + ".row", skill.title(), row.statusText()));
        }
        return 0;
    }

    private static int learnAll(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        int count = required(player).learnAll(player);
        if (count > 0) {
            source.sendSuccess(() -> Component.translatable(SKILLS + ".learned_all", count), false);
        } else if (SpinTeachers.nearest(player).isEmpty()) {
            source.sendFailure(Component.translatable(SpinPage.SkillStatus.TEACHER_REQUIRED.translationKey()));
        } else {
            source.sendFailure(Component.translatable(SKILLS + ".nothing_to_learn"));
        }
        return count;
    }

    private static SpinData required(ServerPlayer player) throws CommandSyntaxException {
        return SpinData.of(player).orElseThrow(() -> NO_SPIN.create(player.getDisplayName()));
    }

    private static String percent(double ratio) {
        var format = NumberFormat.getPercentInstance(Locale.ROOT);
        format.setMaximumFractionDigits(2);
        return format.format(ratio);
    }

    private static void requireAny(Collection<ServerPlayer> targets, int count) throws CommandSyntaxException {
        if (count > 0) return;
        if (targets.size() == 1) throw NO_SPIN.create(targets.iterator().next().getDisplayName());
        throw NO_GROUP_SPIN.create(targets.size());
    }
}
