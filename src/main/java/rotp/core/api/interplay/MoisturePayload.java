package rotp.core.api.interplay;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;

/** Local rain geometry for the receiving player's ability checks. */
public record MoisturePayload(ResourceKey<Level> dimension, List<ElementField> fields) implements CustomPacketPayload {
    public static final Type<MoisturePayload> TYPE = new Type<>(JojoMod.resLoc("local_moisture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MoisturePayload> STREAM_CODEC =
            StreamCodec.ofMember(MoisturePayload::write, MoisturePayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeResourceKey(dimension);
        buf.writeCollection(fields, (b, field) -> {
            b.writeVec3(field.center());
            b.writeDouble(field.radius());
            b.writeDouble(field.height());
        });
    }

    private static MoisturePayload read(RegistryFriendlyByteBuf buf) {
        return new MoisturePayload(buf.readResourceKey(Registries.DIMENSION),
                buf.readList(b -> new ElementField(b.readVec3(), b.readDouble(), b.readDouble(), Element.WATER)));
    }

    @Override public Type<MoisturePayload> type() { return TYPE; }
    public void handle(IPayloadContext context) {
        Level level = context.player().level();
        if (level.dimension().equals(dimension)) level.getData(ModDataAttachmentTypes.ELEMENT_FIELDS.get()).moisture = fields;
    }
}
