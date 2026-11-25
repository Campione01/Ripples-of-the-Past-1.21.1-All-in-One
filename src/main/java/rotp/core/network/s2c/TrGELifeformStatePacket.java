package rotp.core.network.s2c;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.LifeformCaps;
import rotp.core.client.ClientProxy;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.util.functions_network.NetworkUtil;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TrGELifeformStatePacket(int entityId, String selectedLifeformId, List<String> metLifeformIds,
        List<String> favoriteLifeformIds, List<String> newUnseenLifeformIds,
        Map<String, LifeformCaps.Excess> lockedLifeforms) implements CustomPacketPayload {
    private static final int MAX_LIFEFORM_IDS = 4096;
    private static final int MAX_LIFEFORM_ID_LENGTH = 256;
    private static CustomPacketPayload.Type<TrGELifeformStatePacket> type;

    public TrGELifeformStatePacket {
        selectedLifeformId = NetworkPayloadValidation.requireUtfLength(
                selectedLifeformId, MAX_LIFEFORM_ID_LENGTH, "selected lifeform id");
        metLifeformIds = boundedLifeformIds(metLifeformIds, "met lifeform");
        favoriteLifeformIds = boundedLifeformIds(favoriteLifeformIds, "favorite lifeform");
        newUnseenLifeformIds = boundedLifeformIds(newUnseenLifeformIds, "new lifeform");
        boundedLifeformIds(List.copyOf(lockedLifeforms.keySet()), "locked lifeform");
        lockedLifeforms = Collections.unmodifiableMap(new LinkedHashMap<>(lockedLifeforms));
    }

    /** Without locked kinds: a user whose Stand creates every kind he recorded. */
    public TrGELifeformStatePacket(int entityId, String selectedLifeformId, List<String> metLifeformIds,
            List<String> favoriteLifeformIds, List<String> newUnseenLifeformIds) {
        this(entityId, selectedLifeformId, metLifeformIds, favoriteLifeformIds, newUnseenLifeformIds, Map.of());
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrGELifeformStatePacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<TrGELifeformStatePacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, TrGELifeformStatePacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrGELifeformStatePacket> STREAM_CODEC = StreamCodec.ofMember(
                TrGELifeformStatePacket::write,
                TrGELifeformStatePacket::new);

        @Override
        public void handle(TrGELifeformStatePacket payload, IPayloadContext context) {
            Entity entity = ClientProxy.getEntityById(payload.entityId);
            if (entity instanceof LivingEntity living) {
                GoldExperienceLifeformState state = GoldExperienceLifeformState.get(living);
                state.setMetLifeformsFromSync(payload.metLifeformIds);
                state.setFavoriteLifeformsFromSync(payload.favoriteLifeformIds);
                state.setNewUnseenLifeformsFromSync(payload.newUnseenLifeformIds);
                state.setLockedFromSync(payload.lockedLifeforms);
                state.setSelectedFromSync(payload.selectedLifeformId);
            }
        }
    }

    public TrGELifeformStatePacket(RegistryFriendlyByteBuf buf) {
        this(buf.readInt(), buf.readUtf(MAX_LIFEFORM_ID_LENGTH),
                readLifeformIds(buf), readLifeformIds(buf), readLifeformIds(buf), readLocked(buf));
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeUtf(selectedLifeformId, MAX_LIFEFORM_ID_LENGTH);
        writeLifeformIds(buf, metLifeformIds);
        writeLifeformIds(buf, favoriteLifeformIds);
        writeLifeformIds(buf, newUnseenLifeformIds);
        writeLocked(buf, lockedLifeforms);
    }

    private static List<String> boundedLifeformIds(List<String> ids, String description) {
        NetworkPayloadValidation.requireOutboundCollectionSize(
                ids.size(), MAX_LIFEFORM_IDS, description);
        ids.forEach(id -> NetworkPayloadValidation.requireUtfLength(
                id, MAX_LIFEFORM_ID_LENGTH, description + " id"));
        return List.copyOf(ids);
    }

    private static List<String> readLifeformIds(FriendlyByteBuf buf) {
        return NetworkUtil.readCollection(
                buf, in -> in.readUtf(MAX_LIFEFORM_ID_LENGTH), MAX_LIFEFORM_IDS);
    }

    private static void writeLifeformIds(
            FriendlyByteBuf buf, List<String> lifeformIds) {
        NetworkUtil.writeCollection(buf, lifeformIds,
                (out, id) -> out.writeUtf(id, MAX_LIFEFORM_ID_LENGTH),
                MAX_LIFEFORM_IDS);
    }

    private record Locked(String id, LifeformCaps.Excess excess) {}

    private static Map<String, LifeformCaps.Excess> readLocked(FriendlyByteBuf buf) {
        List<Locked> entries = NetworkUtil.readCollection(buf, in -> new Locked(in.readUtf(MAX_LIFEFORM_ID_LENGTH),
                new LifeformCaps.Excess(in.readEnum(LifeformCaps.Cap.class),
                        NetworkPayloadValidation.requireFinite(in.readDouble(), "locked lifeform value"),
                        NetworkPayloadValidation.requireFinite(in.readDouble(), "locked lifeform cap"))),
                MAX_LIFEFORM_IDS);
        Map<String, LifeformCaps.Excess> locked = new LinkedHashMap<>();
        entries.forEach(entry -> locked.put(entry.id(), entry.excess()));
        return locked;
    }

    private static void writeLocked(FriendlyByteBuf buf, Map<String, LifeformCaps.Excess> locked) {
        List<Locked> entries = new ArrayList<>();
        locked.forEach((id, excess) -> entries.add(new Locked(id, excess)));
        NetworkUtil.writeCollection(buf, entries, (out, entry) -> {
            out.writeUtf(entry.id(), MAX_LIFEFORM_ID_LENGTH);
            out.writeEnum(entry.excess().cap());
            out.writeDouble(entry.excess().value());
            out.writeDouble(entry.excess().limit());
        }, MAX_LIFEFORM_IDS);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
