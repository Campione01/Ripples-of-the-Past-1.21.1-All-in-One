package rotp.addons.scarymonsters;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.DinosaurParts.Part;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.core.api.timestop.TimeStopRestrictions;

/** The picker names a form. A shortcut cycles on the server so consecutive presses compose before the next sync. */
public record ChoosePartPayload(Part part, @Nullable Body form) implements CustomPacketPayload {
    public static final Type<ChoosePartPayload> TYPE = new Type<>(ScaryMonstersAddon.id("choose_part"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChoosePartPayload> STREAM_CODEC = StreamCodec.of(
            (buf, choice) -> {
                buf.writeEnum(choice.part);
                buf.writeBoolean(choice.form != null);
                if (choice.form != null) buf.writeEnum(choice.form);
            }, buf -> new ChoosePartPayload(buf.readEnum(Part.class), buf.readBoolean() ? buf.readEnum(Body.class) : null));

    public static void handle(ChoosePartPayload choice, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) choice.apply(player);
    }

    public boolean apply(ServerPlayer player) {
        if (!ScaryMonstersAddon.isUser(player) || ScaryPossessions.occupied(player)
                || TimeStopRestrictions.blocksStandInput(player)) return false;
        var current = player.getData(ScaryMonstersAddon.PARTS);
        Body selected = form != null ? form : switch (current.form(part)) {
            case GROUND -> Body.AQUATIC;
            case AQUATIC -> Body.FLYING;
            case FLYING -> Body.GROUND;
        };
        player.setData(ScaryMonstersAddon.PARTS, current.with(part, selected));
        if (ScaryMonstersAddon.state(player).dinosaurForm()) DinosaurParts.refresh(player);
        return true;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
