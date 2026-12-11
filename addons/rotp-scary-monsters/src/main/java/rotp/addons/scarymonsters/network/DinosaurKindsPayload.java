package rotp.addons.scarymonsters.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKinds;

/** The server's dinosaur kinds for its clients (models, boxes, the choose screen), sent with every datapack sync. */
public record DinosaurKindsPayload(List<DinosaurKind> kinds) implements CustomPacketPayload {
    public static final int MAX_KINDS = 1024;
    public static final Type<DinosaurKindsPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_kinds"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurKindsPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DinosaurKindsPayload decode(RegistryFriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > MAX_KINDS) throw new IllegalArgumentException("Too many dinosaur kinds: " + count);
            List<DinosaurKind> kinds = new ArrayList<>(count);
            for (int index = 0; index < count; index++) kinds.add(DinosaurKind.read(buffer));
            return new DinosaurKindsPayload(List.copyOf(kinds));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, DinosaurKindsPayload payload) {
            List<DinosaurKind> kinds = payload.kinds().size() > MAX_KINDS
                    ? payload.kinds().subList(0, MAX_KINDS) : payload.kinds();
            buffer.writeVarInt(kinds.size());
            for (DinosaurKind kind : kinds) kind.write(buffer);
        }
    };

    public static DinosaurKindsPayload current() {
        return new DinosaurKindsPayload(DinosaurKinds.all(false));
    }

    public static void handle(DinosaurKindsPayload payload, IPayloadContext context) {
        DinosaurKinds.replaceClient(payload.kinds());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
