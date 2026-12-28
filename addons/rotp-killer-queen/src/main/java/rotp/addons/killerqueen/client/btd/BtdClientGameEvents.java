package rotp.addons.killerqueen.client.btd;

import java.util.List;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import rotp.core.customobjects.PhantomCarrierEntity;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import rotp.addons.killerqueen.btd.BitesTheDustService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/**
 * The client side of Bites the Dust's look on the game bus: its clock, the press's aura each frame, its reset on
 * leaving a world, and the preview command (off unless the client setting allows it) that plays each look on this
 * client alone, for filming. The preview goes through the same sink the server's payloads reach.
 */
@EventBusSubscriber(modid = KillerQueenAddon.MOD_ID, value = Dist.CLIENT)
public final class BtdClientGameEvents {
    private static final List<String> PREVIEWS = List.of("activation", "detonation", "death", "target", "hud",
            "lodge", "trigger", "detonate", "crack", "return", "blast", "press", "guard", "clear");

    private BtdClientGameEvents() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        BtdLook.tick();
    }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            BtdWorldFx.beforeFrame(level);
        }
    }

    // A shown phantom moment puts a carrier into the level on the core's client tick, before the frame that draws it
    @SubscribeEvent
    public static void phantomJoined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof PhantomCarrierEntity) {
            BtdLook.phantomAppeared();
        }
    }

    @SubscribeEvent
    public static void clearCracksOnEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            BtdCracks.start(event.getEntity().getId(), 0);
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        BtdLook.reset();
    }

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        if (!BtdClientConfig.previewCommand()) {
            return;
        }
        event.getDispatcher().register(Commands.literal("rotp_zkq_btd")
                .then(Commands.literal("preview")
                        .then(Commands.argument("look", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(PREVIEWS, builder))
                                .executes(BtdClientGameEvents::preview))));
    }

    private static int preview(CommandContext<CommandSourceStack> context) {
        if (!BtdClientConfig.previewCommand()) {
            context.getSource().sendFailure(Component.literal(
                    "Bites the Dust preview is off (client setting bitesTheDustLook.previewCommand)."));
            return 0;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return 0;
        }
        BitesTheDustClientSink sink = BitesTheDustClientSink.get();
        long now = level.getDayTime();
        Entity looked = minecraft.crosshairPickEntity;
        String look = StringArgumentType.getString(context, "look");
        switch (look) {
            case "activation" -> sink.sequence(0, 40, now, now - 1000L);
            case "detonation" -> sink.sequence(1, 30, now, now - 1000L);
            case "death" -> sink.sequence(2, 20, now, now);
            case "target" -> sink.targetCue(BitesTheDustService.TRIGGER_DELAY_TICKS);
            case "hud" -> sink.hostHud(true, 0.6F, 0.0F, player.getGameProfile().getName());
            case "lodge", "press" -> {
                StandPower power = StandPower.get(player);
                Entity stand = power != null ? power.getSummonedStandEntity() : null;
                if (stand == null) {
                    return fail(context, "Summon the Stand first.");
                }
                if (look.equals("lodge")) {
                    sink.flight(0, stand.getId(), looked != null ? looked.getId() : player.getId(), 30, "");
                }
                else {
                    // G7: a looked-at creature cracks and bursts at the press, in place of the fist's fireball
                    BtdWorldFx.press(stand.getId(), player.getId(), BitesTheDustService.PRESS_TICKS, looked == null);
                    if (looked != null) {
                        BtdWorldFx.after(BitesTheDustService.PRESS_TICKS, () -> burst(sink, looked));
                    }
                }
            }
            case "trigger", "detonate", "return" -> {
                StandPower power = StandPower.get(player);
                String skin = power != null ? power.getSelectedSkin().map(Object::toString).orElse("") : "";
                if (looked == null) {
                    return fail(context, "Look at a creature first.");
                }
                switch (look) {
                    // the lodge's detonation (G7): the looked-at creature the host and you the trigger, or the reverse
                    case "trigger" -> detonation(sink, looked, player, skin);
                    case "detonate" -> detonation(sink, player, looked, skin);
                    default -> sink.flight(2, looked.getId(), player.getId(), 15, skin);
                }
            }
            case "crack" -> burst(sink, looked != null ? looked : player);
            case "blast" -> sink.blast(List.of(player.getEyePosition().add(player.getLookAngle().scale(5.0D))),
                    1.0F, false);
            case "guard" -> {
                if (!BtdWorldFx.previewGuard(level, player)) {
                    return fail(context, "The guard could not be made.");
                }
            }
            case "clear" -> BtdLook.reset();
            default -> {
                return fail(context, "Unknown look: " + look + " " + PREVIEWS);
            }
        }
        return 1;
    }

    // as the server sends it: the flight out of the host and into the trigger's eye, then his cracks and burst
    private static void detonation(BitesTheDustClientSink sink, Entity host, Entity trigger, String skin) {
        int flight = BitesTheDustService.EMERGE_TICKS + BitesTheDustService.LEAP_TICKS;
        sink.triggerCue(host.getId(), trigger.getId(), flight, skin);
        BtdWorldFx.after(flight, () -> burst(sink, trigger));
    }

    private static void burst(BitesTheDustClientSink sink, Entity body) {
        sink.cracks(body.getId(), BitesTheDustService.CRACK_TICKS);
        BtdWorldFx.after(BitesTheDustService.CRACK_TICKS, () -> {
            sink.cracks(body.getId(), 0);
            sink.blast(List.of(body.position().add(0.0D, body.getBbHeight() * 0.5D, 0.0D)), 1.0F, false);
        });
    }

    private static int fail(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendFailure(Component.literal(message));
        return 0;
    }
}
