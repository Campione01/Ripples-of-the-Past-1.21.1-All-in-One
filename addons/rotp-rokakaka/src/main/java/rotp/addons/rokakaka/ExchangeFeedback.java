package rotp.addons.rokakaka;

import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server decisions and client-only notifications. No preview samples the zone lottery. */
public final class ExchangeFeedback {
    private ExchangeFeedback() {}

    public enum Risk { LIGHT, HEAVY, CRITICAL }
    public enum Lock { NONE, OUT_OF_RANGE, LOVE_TRAIN, PVP, TRANSFER, FUSION }
    public enum Kind { RISK, CONTACT, ORIGINAL, TRANSFER, SAP, FUSION, OFFHAND, REFUSED }

    public static Risk risk(LivingEntity eater) {
        var state = RokakakaState.peek(eater);
        int available = 0;
        if (state != null) {
            while (available < 6 && state.zoneSeverities[available] == 2) available++;
            if (available == 6) return Risk.CRITICAL;
        }
        return available == 5 || Exchange.weight(eater) >= 0.60F ? Risk.HEAVY : Risk.LIGHT;
    }

    /** The item's own one-line tooltip, keyed by the item it describes. */
    static Component tooltip(ExchangeItem.Kind kind) {
        return Component.translatable("tooltip.rotp_rokakaka." + switch (kind) {
            case ORIGINAL -> "rokakaka_fruit";
            case NEW -> "new_rokakaka_fruit";
            case SAP -> "mutated_rokakaka_branch";
            case VIAL -> "rokakaka_6251_vial";
        });
    }

    static Component riskText(Risk band) {
        return Component.translatable("message.rotp_rokakaka.risk." + band.name().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * The action bar's line for a contact, as the eater or the one touched gets it: what stops the eater's exchange, who
     * is about to pass a cost on to the one touched, and for both the fusion. Null when there is none to say: the eater's
     * bar under the crosshair names the one touched, or nobody.
     */
    @Nullable
    static Component contactText(Lock lock, String peer, boolean eater) {
        boolean told = switch (lock) {
            case NONE, OUT_OF_RANGE -> false;
            case LOVE_TRAIN, PVP -> eater;
            case TRANSFER -> !eater;
            case FUSION -> true;
        };
        if (!told) return null;
        var text = Component.translatable("message.rotp_rokakaka.lock."
                + lock.name().toLowerCase(java.util.Locale.ROOT), peer);
        return lock == Lock.LOVE_TRAIN || lock == Lock.PVP ? text.withStyle(net.minecraft.ChatFormatting.GRAY) : text;
    }

    public static final class Cue extends Event {
        private final Signal signal;
        Cue(Signal signal) { this.signal = signal; }
        public Signal signal() { return signal; }
    }

    public static final class StageChange extends Event {
        private final LivingEntity entity;
        private final int zone;
        private final int before;
        private final int after;

        StageChange(LivingEntity entity, int zone, int before, int after) {
            this.entity = entity;
            this.zone = zone;
            this.before = before;
            this.after = after;
        }

        public LivingEntity entity() { return entity; }
        public int zone() { return zone; }
        public int before() { return before; }
        public int after() { return after; }
    }

    public record Signal(Kind kind, int sourceId, int targetId, String detail, String name)
            implements CustomPacketPayload {
        static final Type<Signal> TYPE = new Type<>(RokakakaAddon.id("exchange_feedback"));
        static final StreamCodec<RegistryFriendlyByteBuf, Signal> CODEC = StreamCodec.of(
                (buf, signal) -> {
                    buf.writeEnum(signal.kind);
                    buf.writeVarInt(signal.sourceId);
                    buf.writeVarInt(signal.targetId);
                    buf.writeUtf(signal.detail);
                    buf.writeUtf(signal.name);
                }, buf -> new Signal(buf.readEnum(Kind.class), buf.readVarInt(), buf.readVarInt(),
                        buf.readUtf(), buf.readUtf()));

        @Override public Type<Signal> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(Signal.TYPE, Signal.CODEC,
                (signal, context) -> NeoForge.EVENT_BUS.post(new Cue(signal)));
    }

    static void preview(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Signal(Kind.RISK, player.getId(), -1, risk(player).name(), ""));
    }

    static void moment(Kind kind, LivingEntity source, LivingEntity target) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source,
                new Signal(kind, source.getId(), target.getId(), "", target.getName().getString()));
    }

    static void refused(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Signal(Kind.REFUSED, player.getId(), -1, "", ""));
    }

    static void offhand(LivingEntity player) {
        var signal = new Signal(Kind.OFFHAND, player.getId(), -1, "", "");
        if (player.level().isClientSide()) NeoForge.EVENT_BUS.post(new Cue(signal));
        else if (player instanceof ServerPlayer user) PacketDistributor.sendToPlayer(user, signal);
    }

    record Contact(Lock mode, @Nullable LivingEntity target) {
        static final Contact NONE = new Contact(Lock.NONE, null);

        void tell(ServerPlayer eater, ServerPlayer viewer) {
            String peer = target == null ? "" : (eater == viewer ? target : eater).getName().getString();
            var signal = new Signal(Kind.CONTACT, eater.getId(), target == null ? -1 : target.getId(),
                    mode.name(), peer);
            PacketDistributor.sendToPlayer(viewer, signal);
        }
    }

    static void update(ServerPlayer eater, Contact next) {
        var state = RokakakaState.get(eater);
        var old = state.contact;
        if (old.equals(next)) return;
        state.contact = next;
        if (old.target instanceof ServerPlayer previous && previous != next.target) Contact.NONE.tell(eater, previous);
        next.tell(eater, eater);
        if (next.target instanceof ServerPlayer partner) next.tell(eater, partner);
    }

    static void clear(ServerPlayer eater) {
        var state = RokakakaState.peek(eater);
        if (state != null && state.contact != Contact.NONE) update(eater, Contact.NONE);
    }
}
