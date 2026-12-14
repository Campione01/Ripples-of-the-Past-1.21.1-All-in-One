package rotp.core.network.s2c;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformBudgets.Held;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.client.ClientProxy;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants.Selection;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.util.functions_network.NetworkUtil;

public record TrGELifeformStatePacket(int entityId, String selectedLifeformId, List<String> metLifeformIds,
        List<String> favoriteLifeformIds, List<String> newUnseenLifeformIds,
        RosterKind rosterKind, List<KindCost> kindCosts, LifeformBudget budget, List<Held> held,
        boolean createsHumanoids, boolean rosterIncluded, @Nullable UUID selectedGeneId,
        boolean lifeformAllowUndead, Selection variant) implements CustomPacketPayload {

    public static final int MAX_LIFEFORM_IDS = 4096;
    public static final int MAX_LIFEFORM_ID_LENGTH = 256;
    private static Type<TrGELifeformStatePacket> type;

    public enum RosterKind { SURVIVAL, CREATIVE }

    public record KindCost(int points, boolean humanoid) {
        public KindCost {
            if (points < 1 || points > LifeformPoints.MAX_POINTS) {
                throw new IllegalArgumentException("Invalid lifeform cost");
            }
        }
    }

    public TrGELifeformStatePacket {
        selectedLifeformId = NetworkPayloadValidation.requireUtfLength(selectedLifeformId, MAX_LIFEFORM_ID_LENGTH, "selected lifeform id");
        metLifeformIds = boundedIds(metLifeformIds, "met lifeform");
        favoriteLifeformIds = boundedIds(favoriteLifeformIds, "favorite lifeform");
        newUnseenLifeformIds = boundedIds(newUnseenLifeformIds, "new lifeform");
        kindCosts = List.copyOf(kindCosts);
        if (metLifeformIds.size() != kindCosts.size()
                || !rosterIncluded && (!metLifeformIds.isEmpty() || !favoriteLifeformIds.isEmpty() || !newUnseenLifeformIds.isEmpty())) {
            throw new IllegalArgumentException("Lifeform roster metadata does not match its ids");
        }
        held = List.copyOf(held);
        NetworkPayloadValidation.requireOutboundCollectionSize(held.size(), LifeformBudgets.MAX_HELD, "held lifeforms");
        for (Held row : held) {
            int maxTicks = row.geneCopy() ? GECreatedLifeformEffect.MAX_COPY_TICKS : GECreatedLifeformEffect.COUNTED_TICKS;
            if (row.points() < 1 || row.points() > LifeformTier.MAX_POINT_CAP || row.ticksLeft() < 0 || row.ticksLeft() > maxTicks) {
                throw new IllegalArgumentException("Invalid held lifeform metadata");
            }
        }
    }

    public TrGELifeformStatePacket(int entityId, String selectedLifeformId, List<String> metLifeformIds,
            List<String> favoriteLifeformIds, List<String> newUnseenLifeformIds) {
        this(entityId, selectedLifeformId, metLifeformIds, favoriteLifeformIds, newUnseenLifeformIds, RosterKind.SURVIVAL,
                Collections.nCopies(metLifeformIds.size(), new KindCost(1, false)), new LifeformBudget(0, 4), List.of(), false, true, null);
    }

    public TrGELifeformStatePacket(int entityId, String selectedLifeformId, List<String> metLifeformIds,
            List<String> favoriteLifeformIds, List<String> newUnseenLifeformIds, RosterKind rosterKind, List<KindCost> kindCosts,
            LifeformBudget budget, List<Held> held, boolean createsHumanoids, boolean rosterIncluded, @Nullable UUID selectedGeneId) {
        this(entityId, selectedLifeformId, metLifeformIds, favoriteLifeformIds, newUnseenLifeformIds, rosterKind, kindCosts,
                budget, held, createsHumanoids, rosterIncluded, selectedGeneId, false);
    }

    public TrGELifeformStatePacket(int entityId, String selectedLifeformId, List<String> metLifeformIds,
            List<String> favoriteLifeformIds, List<String> newUnseenLifeformIds, RosterKind rosterKind, List<KindCost> kindCosts,
            LifeformBudget budget, List<Held> held, boolean createsHumanoids, boolean rosterIncluded, @Nullable UUID selectedGeneId,
            boolean lifeformAllowUndead) {
        this(entityId, selectedLifeformId, metLifeformIds, favoriteLifeformIds, newUnseenLifeformIds, rosterKind, kindCosts,
                budget, held, createsHumanoids, rosterIncluded, selectedGeneId, lifeformAllowUndead, Selection.DEFAULT);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrGELifeformStatePacket> {
        public Handler(ResourceLocation packetId) {
            type = new Type<>(packetId);
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrGELifeformStatePacket> STREAM_CODEC = StreamCodec.ofMember(
                TrGELifeformStatePacket::write, TrGELifeformStatePacket::new);

        @Override public Type<TrGELifeformStatePacket> type() { return type; }
        @Override public StreamCodec<? super RegistryFriendlyByteBuf, TrGELifeformStatePacket> reader() { return STREAM_CODEC; }

        @Override
        public void handle(TrGELifeformStatePacket payload, IPayloadContext context) {
            if (ClientProxy.getEntityById(payload.entityId) instanceof LivingEntity living) {
                GoldExperienceLifeformState.get(living).applySync(payload);
            }
        }
    }

    public TrGELifeformStatePacket(RegistryFriendlyByteBuf buf) {
        this(buf.readInt(), buf.readUtf(MAX_LIFEFORM_ID_LENGTH), readIds(buf), readIds(buf), readIds(buf),
                buf.readEnum(RosterKind.class), NetworkUtil.readCollection(buf, in -> new KindCost(in.readVarInt(), in.readBoolean()), MAX_LIFEFORM_IDS),
                new LifeformBudget(buf.readVarInt(), buf.readVarInt()), NetworkUtil.readCollection(buf, TrGELifeformStatePacket::readHeld, LifeformBudgets.MAX_HELD),
                buf.readBoolean(), buf.readBoolean(), NetworkUtil.readOptional(buf, in -> in.readUUID()).orElse(null), buf.readBoolean(),
                Selection.STREAM_CODEC.decode(buf));
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeUtf(selectedLifeformId, MAX_LIFEFORM_ID_LENGTH);
        writeIds(buf, metLifeformIds);
        writeIds(buf, favoriteLifeformIds);
        writeIds(buf, newUnseenLifeformIds);
        buf.writeEnum(rosterKind);
        NetworkUtil.writeCollection(buf, kindCosts, (out, cost) -> {
            out.writeVarInt(cost.points());
            out.writeBoolean(cost.humanoid());
        }, MAX_LIFEFORM_IDS);
        buf.writeVarInt(budget.used());
        buf.writeVarInt(budget.cap());
        NetworkUtil.writeCollection(buf, held, TrGELifeformStatePacket::writeHeld, LifeformBudgets.MAX_HELD);
        buf.writeBoolean(createsHumanoids);
        buf.writeBoolean(rosterIncluded);
        NetworkUtil.writeOptionally(selectedGeneId, buf, (out, id) -> out.writeUUID(id));
        buf.writeBoolean(lifeformAllowUndead);
        Selection.STREAM_CODEC.encode(buf, variant);
    }

    public static Held readHeld(RegistryFriendlyByteBuf buf) {
        return new Held(buf.readUUID(), NetworkUtil.readOptional(buf, in -> in.readResourceLocation()).orElse(null),
                ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.decode(buf).orElse(null),
                buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static void writeHeld(RegistryFriendlyByteBuf buf, Held row) {
        buf.writeUUID(row.id());
        NetworkUtil.writeOptionally(row.type(), buf, (out, id) -> out.writeResourceLocation(id));
        ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.encode(buf, Optional.ofNullable(row.name()));
        buf.writeVarInt(row.points());
        buf.writeVarInt(row.ticksLeft());
        buf.writeBoolean(row.geneCopy());
    }

    private static List<String> boundedIds(List<String> ids, String description) {
        NetworkPayloadValidation.requireOutboundCollectionSize(ids.size(), MAX_LIFEFORM_IDS, description);
        ids.forEach(id -> NetworkPayloadValidation.requireUtfLength(id, MAX_LIFEFORM_ID_LENGTH, description + " id"));
        return List.copyOf(ids);
    }

    private static List<String> readIds(FriendlyByteBuf buf) {
        return NetworkUtil.readCollection(buf, in -> in.readUtf(MAX_LIFEFORM_ID_LENGTH), MAX_LIFEFORM_IDS);
    }

    private static void writeIds(FriendlyByteBuf buf, List<String> ids) {
        NetworkUtil.writeCollection(buf, ids, (out, id) -> out.writeUtf(id, MAX_LIFEFORM_ID_LENGTH), MAX_LIFEFORM_IDS);
    }

    @Override public Type<TrGELifeformStatePacket> type() { return type; }
}
