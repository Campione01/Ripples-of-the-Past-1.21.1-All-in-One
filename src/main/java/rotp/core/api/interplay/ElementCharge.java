package rotp.core.api.interplay;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

/** Absolute level time avoids per-tick writes and preserves the deadline when tracking starts late. */
public record ElementCharge(Element element, int strength, long expiresAt, UUID source) {
    public ElementCharge {
        if (strength < 1 || strength > 3) throw new IllegalArgumentException("Charge strength must be 1 to 3");
    }

    public static final AttachmentSyncHandler<Map<Element, ElementCharge>> SYNC = new AttachmentSyncHandler<>() {
        @Override public void write(RegistryFriendlyByteBuf buf, Map<Element, ElementCharge> charges, boolean initial) {
            buf.writeVarInt(charges.size());
            for (ElementCharge charge : charges.values()) {
                buf.writeEnum(charge.element);
                buf.writeByte(charge.strength);
                buf.writeVarLong(charge.expiresAt);
                buf.writeUUID(charge.source);
            }
        }

        @Override public Map<Element, ElementCharge> read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf,
                Map<Element, ElementCharge> previous) {
            var result = new EnumMap<Element, ElementCharge>(Element.class);
            int count = buf.readVarInt();
            for (int i = 0; i < count; i++) {
                Element element = buf.readEnum(Element.class);
                result.put(element, new ElementCharge(element, buf.readByte(), buf.readVarLong(), buf.readUUID()));
            }
            return result;
        }
    };
}
