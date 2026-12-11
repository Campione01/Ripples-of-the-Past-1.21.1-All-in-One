package rotp.addons.scarymonsters.network;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;

/**
 * The Choose Dinosaur screen's Done: what sources of one list, size class and body family become - a kind, or Random
 * (kind null: a kind of the source's own family).
 */
public record ChooseDinosaurPayload(KindList list, ScaryDinosaurType size, Body family, @Nullable ResourceLocation kind)
        implements CustomPacketPayload {
    public static final Type<ChooseDinosaurPayload> TYPE = new Type<>(ScaryMonstersAddon.id("choose_dinosaur"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChooseDinosaurPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ChooseDinosaurPayload decode(RegistryFriendlyByteBuf buffer) {
            return new ChooseDinosaurPayload(buffer.readEnum(KindList.class), buffer.readEnum(ScaryDinosaurType.class),
                    buffer.readEnum(Body.class), buffer.readBoolean() ? buffer.readResourceLocation() : null);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, ChooseDinosaurPayload payload) {
            buffer.writeEnum(payload.list());
            buffer.writeEnum(payload.size());
            buffer.writeEnum(payload.family());
            buffer.writeBoolean(payload.kind() != null);
            if (payload.kind() != null) buffer.writeResourceLocation(payload.kind());
        }
    };

    /** The server keeps a choice only if the kind exists and belongs to that list and size class; any family may. */
    public static void handle(ChooseDinosaurPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        apply(player, payload);
    }

    public static boolean apply(ServerPlayer player, ChooseDinosaurPayload payload) {
        if (payload.list() == KindList.ATTACK) {
            DinosaurChoicesPayload.send(player);
            return false;
        }
        if (payload.kind() != null) {
            DinosaurKind kind = DinosaurKinds.get(false, payload.kind());
            if (kind == null || kind.list() != payload.list() || !kind.fits(payload.size())) {
                DinosaurChoicesPayload.send(player);
                return false;
            }
        }
        player.getData(ScaryMonstersAddon.CHOICES).set(payload.list(), payload.size(), payload.family(), payload.kind());
        DinosaurChoicesPayload.send(player);
        return true;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
