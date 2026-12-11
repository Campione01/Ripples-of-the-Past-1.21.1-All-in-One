package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.data.CheapTrickData;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class CheapTrickCommand {
    private CheapTrickCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cheaptrick")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("info").executes(context -> {
                    CheapTrickData data = CheapTrickData.get(context.getSource().getServer());
                    context.getSource().sendSuccess(() -> data.hasCarrier()
                            ? Component.translatable("cheaptrickaddon.command.info.carrier", data.getCarrierName(),
                                    String.valueOf(data.getCarrier()), data.getTransfers())
                            : Component.translatable("cheaptrickaddon.command.info.none"), false);
                    return 1;
                }))
                .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> {
                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                            CheapTrickManager.assign(context.getSource().getServer(), target);
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "cheaptrickaddon.command.set", target.getGameProfile().getName()), true);
                            return 1;
                        })))
                .then(Commands.literal("clear").executes(context -> {
                    CheapTrickManager.assign(context.getSource().getServer(), null);
                    context.getSource().sendSuccess(() -> Component.translatable("cheaptrickaddon.command.clear"), true);
                    return 1;
                })));
    }
}
