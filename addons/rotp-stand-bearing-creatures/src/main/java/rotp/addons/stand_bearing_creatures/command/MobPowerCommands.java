package rotp.addons.stand_bearing_creatures.command;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.command.argument.StandArgument;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import rotp.addons.stand_bearing_creatures.entity.goal.ManualHeldInput;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

public final class MobPowerCommands {
    private static final String MESSAGE_PREFIX = "rotp_mwp.command.";

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher =
                event.getDispatcher();
        dispatcher.register(
                Commands.literal("rotp_mwp")
                        .requires(source -> source.hasPermission(2))
                        .then(targetCommand(
                                "random_stand",
                                MobPowerCommands::randomStand))
                        .then(targetCommand(
                                "remove_stand",
                                MobPowerCommands::removeStand))
                        .then(targetCommand(
                                "random_power",
                                MobPowerCommands::randomPower))
                        .then(targetCommand(
                                "remove_power",
                                MobPowerCommands::removePower))
                        .then(targetCommand(
                                "summon",
                                MobPowerCommands::toggleSummon))
                        .then(targetCommand(
                                "use_random",
                                MobPowerCommands::useRandomAbility))
                        .then(targetCommand(
                                "no_ai",
                                MobPowerCommands::toggleNoAi))
                        .then(targetCommand(
                                "query",
                                mob -> true))
                        .then(Commands.literal("natural_stands")
                                .then(Commands.literal("list")
                                        .executes(MobPowerCommands::listAppeared))
                                .then(Commands.literal("add")
                                        .then(Commands.argument("stand", StandArgument.stand(event.getBuildContext()))
                                                .executes(MobPowerCommands::addAppeared)))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("stand", StandArgument.stand(event.getBuildContext()))
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                                                        AppearedStands.listed(context.getSource().getServer()), builder))
                                                .executes(MobPowerCommands::removeAppeared))))
                        .then(Commands.literal("aggro")
                                .then(Commands.argument(
                                                "source",
                                                EntityArgument.entity())
                                        .then(Commands.argument(
                                                        "target",
                                                        EntityArgument.entity())
                                                .executes(
                                                        MobPowerCommands
                                                                ::aggro)))));
    }

    private static com.mojang.brigadier.builder
            .LiteralArgumentBuilder<CommandSourceStack> targetCommand(
                    String name,
                    Predicate<Mob> action) {
        return Commands.literal(name)
                .then(Commands.argument(
                                "targets",
                                EntityArgument.entities())
                        .executes(context ->
                                runOnTargets(
                                        context,
                                        action,
                                        name)));
    }

    private static int runOnTargets(
            CommandContext<CommandSourceStack> context,
            Predicate<Mob> action,
            String operation)
            throws com.mojang.brigadier.exceptions
                    .CommandSyntaxException {
        Collection<? extends Entity> entities =
                EntityArgument.getEntities(context, "targets");
        int changed = 0;
        for (Entity entity : entities) {
            if (entity instanceof Mob mob
                    && MobPowerUtil.isEligibleMob(mob)
                    && action.test(mob)) {
                changed++;
                if (operation.equals("query")) {
                    context.getSource().sendSuccess(
                            () -> describe(mob),
                            false);
                }
            }
        }
        int result = changed;
        context.getSource().sendSuccess(
                () -> Component.translatable(
                        MESSAGE_PREFIX + "result." + operation, result),
                true);
        return changed;
    }

    private static boolean randomStand(Mob mob) {
        MobPowerUtil.attachPowers(mob);
        StandType stand = MobPowerUtil.randomStand(mob, MobStandSource.RANDOM_COMMAND);
        return MobPowerUtil.grantStand(mob, stand, true);
    }

    private static boolean removeStand(Mob mob) {
        return MobPowerUtil.removeStand(mob);
    }

    private static boolean randomPower(Mob mob) {
        MobPowerUtil.attachPowers(mob);
        PlayerPowerType<?> selected =
                MobPowerUtil.randomPlayerPower(mob);
        if (selected == null) {
            return false;
        }
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(mob);
        power.setPowerType(null);
        power.setPowerType(selected);
        return power.getPowerType() == selected;
    }

    private static boolean removePower(Mob mob) {
        PlayerPower power = PlayerPower.get(mob);
        if (power == null || !power.hasPower()) {
            return false;
        }
        // The mob's Stand is not this power's; it stays out.
        MobPowerUtil.releaseInputsAndGrabs(mob);
        power.setPowerType(null);
        return !power.hasPower();
    }

    private static boolean toggleSummon(Mob mob) {
        StandPower power = StandPower.get(mob);
        if (power == null || !power.hasPower()) {
            return false;
        }
        // The Debug Stand's Toggle Summon (1.16 IStandPower.toggleSummon):
        // arms become the full Stand, a full Stand retracts and unsummons
        // once its current action is over instead of vanishing at once.
        boolean wasSummoned = power.isSummoned();
        power.getPowerType().onUserSummonCommand(mob, power);
        return wasSummoned || power.isSummoned();
    }

    private static boolean useRandomAbility(Mob mob) {
        Power<?> power = preferredPower(mob);
        if (power == null) {
            return false;
        }
        if (power instanceof StandPower stand) {
            MobPowerUtil.randomizeTimeStopTraining(
                    stand, mob.getRandom());
        }
        // The whole pool, as 1.16 UseRandomAction drew from: a held pick
        // stays down until the goal's release rule lets it go.
        List<Ability> abilities =
                MobPowerUtil.availableMobAbilities(power)
                        .stream()
                        .filter(ability ->
                                MobPowerUtil.grabStateMatches(
                                        mob,
                                        ability))
                        .toList();
        if (abilities.isEmpty()) {
            return false;
        }
        Ability chosen = abilities.get(
                mob.getRandom().nextInt(abilities.size()));
        // Held like the Debug Stand's Use Random Action (1.16
        // setHeldAction); a click let go at once dropped every charge.
        // The press aims where the mob looks, as 1.16 UseRandomAction did.
        return ManualHeldInput.press(chosen, mob);
    }

    private static Power<?> preferredPower(Mob mob) {
        StandPower stand = StandPower.get(mob);
        if (stand != null && stand.hasPower()) {
            if (!stand.isSummoned()) {
                stand.getPowerType().summon(mob, stand);
            }
            return stand;
        }
        PlayerPower playerPower = PlayerPower.get(mob);
        return playerPower != null && playerPower.hasPower()
                ? playerPower
                : null;
    }

    private static boolean toggleNoAi(Mob mob) {
        mob.setNoAi(!mob.isNoAi());
        return true;
    }

    private static int aggro(
            CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions
                    .CommandSyntaxException {
        Entity source = EntityArgument.getEntity(context, "source");
        Entity target = EntityArgument.getEntity(context, "target");
        CommandSourceStack sender = context.getSource();
        if (!(source instanceof Mob mob) || !MobPowerUtil.isEligibleMob(mob) || !(target instanceof LivingEntity living)) {
            sender.sendFailure(Component.translatable(MESSAGE_PREFIX + "aggro.failed"));
            return 0;
        }
        mob.setTarget(living);
        if (mob.getTarget() != living) {
            sender.sendFailure(Component.translatable(MESSAGE_PREFIX + "aggro.rejected",
                    mob.getName(), living.getName()));
            return 0;
        }
        sender.sendSuccess(() -> Component.translatable(MESSAGE_PREFIX + "aggro",
                mob.getName(), living.getName()), false);
        return 1;
    }

    private static int listAppeared(CommandContext<CommandSourceStack> context) {
        Set<ResourceLocation> stands = AppearedStands.listed(context.getSource().getServer());
        Component names = stands.isEmpty() ? Component.translatable(MESSAGE_PREFIX + "none")
                : ComponentUtils.formatList(stands, MobPowerCommands::nameOf);
        context.getSource().sendSuccess(() -> Component.translatable(MESSAGE_PREFIX + "natural_stands.list", names), false);
        return stands.size();
    }

    private static int addAppeared(CommandContext<CommandSourceStack> context) {
        ResourceLocation stand = StandArgument.getStand(context, "stand").getId();
        return answer(context, stand, AppearedStands.add(context.getSource().getServer(), stand),
                "natural_stands.added", "natural_stands.listed");
    }

    private static int removeAppeared(CommandContext<CommandSourceStack> context) {
        ResourceLocation stand = StandArgument.getStand(context, "stand").getId();
        return answer(context, stand, AppearedStands.takeOff(context.getSource().getServer(), stand),
                "natural_stands.removed", "natural_stands.not_listed");
    }

    private static int answer(CommandContext<CommandSourceStack> context, ResourceLocation stand, boolean changed, String done,
            String asItWas) {
        if (!changed) {
            context.getSource().sendFailure(Component.translatable(MESSAGE_PREFIX + asItWas, nameOf(stand)));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable(MESSAGE_PREFIX + done, nameOf(stand)), true);
        return 1;
    }

    private static Component nameOf(ResourceLocation stand) {
        return Component.translatableWithFallback(Util.makeDescriptionId("stand", stand), stand.toString());
    }

    private static Component describe(Mob mob) {
        StandPower stand = StandPower.get(mob);
        PlayerPower playerPower = PlayerPower.get(mob);
        Component none = Component.translatable(MESSAGE_PREFIX + "none");
        Object standId = stand != null && stand.hasPower()
                ? stand.getPowerType().getId().toString()
                : none;
        Object playerPowerId =
                playerPower != null && playerPower.hasPower()
                        ? playerPower.heldTypes().stream()
                                .map(type -> type.getId().toString())
                                .collect(Collectors.joining(", "))
                        : none;
        return Component.translatable(MESSAGE_PREFIX + "query.line", mob.getName(), standId, playerPowerId);
    }

    private MobPowerCommands() {}
}
