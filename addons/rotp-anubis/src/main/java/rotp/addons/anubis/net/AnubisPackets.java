package rotp.addons.anubis.net;

import java.util.Objects;
import java.util.Optional;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.grip.SwordFacts;

/**
 * The module's packets. To the server: what the holder asks for. To the client: cues for everybody near, and what the sword knows for
 * its holder alone. The hold itself travels as an attachment ({@code GripView}), a stroke as the core's own action of a body, the
 * steering of a player with the core's own packets.
 */
public final class AnubisPackets {
    private static final String VERSION = "1";

    /** What the client does with them. Set once by the client's own entry class, so that a server never loads it. */
    public interface Receiver {
        /** @param at where it happened, or empty for the body itself */
        void cue(int bodyId, Cue cue, Optional<Vec3> at);

        void facts(SwordFacts facts);
    }

    private static volatile Receiver receiver;

    private AnubisPackets() {}

    public static void setReceiver(Receiver client) {
        receiver = Objects.requireNonNull(client, "client");
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(VERSION);
        registrar.playToServer(Act.TYPE, Act.STREAM_CODEC, (act, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                if (act.pressed()) {
                    AnubisActs.press(player, act.act()).tell(player);
                } else {
                    AnubisActs.release(player, act.act());
                }
            }
        });
        registrar.playToClient(CueAt.TYPE, CueAt.STREAM_CODEC,
                (cue, context) -> receiver.cue(cue.bodyId(), cue.cue(), cue.at()));
        registrar.playToClient(Facts.TYPE, Facts.STREAM_CODEC, (facts, context) -> receiver.facts(facts.facts()));
    }

    /** Client: the holder's button for this act went down or up. */
    public static void sendAct(HolderAct act, boolean pressed) {
        PacketDistributor.sendToServer(new Act(act, pressed));
    }

    /** Server: to everybody who sees the body, and to the body itself when it is a player. */
    public static void send(LivingEntity body, Cue cue, Optional<Vec3> at) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(body, new CueAt(body.getId(), cue, at));
    }

    /** Server. */
    public static void send(ServerPlayer holder, SwordFacts facts) {
        PacketDistributor.sendToPlayer(holder, new Facts(facts));
    }

    public record Act(HolderAct act, boolean pressed) implements CustomPacketPayload {
        static final Type<Act> TYPE = new Type<>(AnubisAddon.id("act"));
        static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(
                HolderAct.STREAM_CODEC, Act::act,
                ByteBufCodecs.BOOL, Act::pressed,
                Act::new);

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    public record CueAt(int bodyId, Cue cue, Optional<Vec3> at) implements CustomPacketPayload {
        static final Type<CueAt> TYPE = new Type<>(AnubisAddon.id("cue"));
        private static final StreamCodec<ByteBuf, Vec3> PLACE = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
        static final StreamCodec<ByteBuf, CueAt> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CueAt::bodyId,
                Cue.STREAM_CODEC, CueAt::cue,
                ByteBufCodecs.optional(PLACE), CueAt::at,
                CueAt::new);

        @Override
        public Type<CueAt> type() {
            return TYPE;
        }
    }

    public record Facts(SwordFacts facts) implements CustomPacketPayload {
        static final Type<Facts> TYPE = new Type<>(AnubisAddon.id("facts"));
        static final StreamCodec<RegistryFriendlyByteBuf, Facts> STREAM_CODEC =
                SwordFacts.STREAM_CODEC.map(Facts::new, Facts::facts);

        @Override
        public Type<Facts> type() {
            return TYPE;
        }
    }
}
