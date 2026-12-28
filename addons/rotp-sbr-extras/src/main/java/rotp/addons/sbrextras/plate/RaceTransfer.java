package rotp.addons.sbrextras.plate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.plate.RaceRoster.Result;

/** The client specifies an action. The connection supplies the rider and the server reads their hand. */
public final class RaceTransfer {
    // Each answer lists the whole roster, so a connection gets at most one per server tick; a person clicks slower.
    private static final Map<ServerPlayer, Long> ANSWERED = new WeakHashMap<>();

    private RaceTransfer() {}

    public enum Action { VIEW, ENTER, OFFER, CONFIRM, RECLAIM }

    public record Request(Action action, InteractionHand hand, String number, Optional<UUID> receiver)
            implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ExtrasAddon.id("race_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC =
                StreamCodec.ofMember(Request::write, Request::read);

        private void write(FriendlyByteBuf buf) {
            buf.writeEnum(action);
            buf.writeEnum(hand);
            buf.writeUtf(number, 3);
            buf.writeOptional(receiver, (output, id) -> output.writeUUID(id));
        }

        private static Request read(FriendlyByteBuf buf) {
            return new Request(buf.readEnum(Action.class), buf.readEnum(InteractionHand.class),
                    buf.readUtf(3), buf.readOptional(input -> input.readUUID()));
        }

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Row(String number, UUID holder, Optional<UUID> receiver) {}

    public record View(Result result, InteractionHand hand, String number, boolean owner, List<Row> rows) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(ExtrasAddon.id("race_view"));
        public static final StreamCodec<FriendlyByteBuf, View> CODEC = StreamCodec.ofMember(View::write, View::read);

        private void write(FriendlyByteBuf buf) {
            buf.writeEnum(result);
            buf.writeEnum(hand);
            buf.writeUtf(number, 3);
            buf.writeBoolean(owner);
            buf.writeCollection(rows, (out, row) -> {
                out.writeUtf(row.number(), 3);
                out.writeUUID(row.holder());
                out.writeOptional(row.receiver(), (output, id) -> output.writeUUID(id));
            });
        }

        private static View read(FriendlyByteBuf buf) {
            return new View(buf.readEnum(Result.class), buf.readEnum(InteractionHand.class), buf.readUtf(3), buf.readBoolean(),
                    buf.readList(in -> new Row(in.readUtf(3), in.readUUID(), in.readOptional(input -> input.readUUID()))));
        }

        @Override
        public Type<View> type() {
            return TYPE;
        }
    }

    public static final class Received extends Event {
        public final View view;

        private Received(View view) {
            this.view = view;
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            receive(player, request).ifPresent(view -> PacketDistributor.sendToPlayer(player, view));
        });
        registrar.playToClient(View.TYPE, View.CODEC, (view, context) -> NeoForge.EVENT_BUS.post(new Received(view)));
    }

    /** A request from the network: empty when the connection already had its answer this tick. */
    public static Optional<View> receive(ServerPlayer player, Request request) {
        long tick = player.server.getTickCount();
        Long last = ANSWERED.put(player, tick);
        if (last != null && last == tick) return Optional.empty();
        return Optional.of(handle(player, request));
    }

    public static View handle(ServerPlayer player, Request request) {
        var roster = RaceRoster.get(player.server);
        UUID rider = player.getUUID();
        boolean owner = player.server.isSingleplayerOwner(player.getGameProfile());
        var held = player.getItemInHand(request.hand());
        String number = request.action() == Action.ENTER && held.is(PlateFeature.ITEM.get())
                ? NumberPlate.get(held).number() : request.number();
        Result result = switch (request.action()) {
            case VIEW -> Result.VIEW;
            case ENTER -> roster.enter(FeatureState.get(player.server), rider, held);
            case OFFER -> request.receiver().map(target -> roster.offer(rider, number, target)).orElse(Result.MISSING);
            case CONFIRM -> roster.confirm(rider, number, held);
            case RECLAIM -> roster.reclaim(rider, number, owner);
        };
        var rows = roster.entries().entrySet().stream().map(row -> {
            var value = row.getValue();
            return new Row(row.getKey(), value.holder(), value.receiver()
                    .filter(target -> rider.equals(value.holder()) || rider.equals(target)));
        }).toList();
        return new View(result, request.hand(), number, owner, rows);
    }

    // A dedicated server has no owner UUID. Its console can recover lost plates without impersonating a rider.
    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sbrrace")
                .requires(source -> source.source == source.getServer())
                .then(Commands.literal("reclaim").then(Commands.argument("number", StringArgumentType.word())
                        .executes(context -> {
                            var source = context.getSource();
                            String number = StringArgumentType.getString(context, "number");
                            Result result = RaceRoster.get(source.getServer()).reclaim(null, number, true);
                            if (result == Result.RECLAIMED) {
                                source.sendSuccess(() -> Component.translatable("commands.rotp_sbr_extras.race.reclaimed", number), false);
                                return 1;
                            }
                            source.sendFailure(Component.translatable("commands.rotp_sbr_extras.race.missing", number));
                            return 0;
                        }))));
    }
}
