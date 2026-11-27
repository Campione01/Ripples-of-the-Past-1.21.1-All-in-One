package rotp.core.network.s2c;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.api.creature.LifeformCopies.Weakening;
import rotp.core.api.creature.LifeformGene;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.api.creature.LifeformTier;
import rotp.core.client.ClientProxy;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.util.functions_network.NetworkUtil;

public record TrGELifeformGenesPacket(int entityId, boolean enabled, int cap, @Nullable UUID selectedGeneId,
        List<GeneRow> genes, int hiddenCount)
        implements CustomPacketPayload {
    // A full hidden library can reappear alongside a full visible library.
    public static final int MAX_ROWS = LifeformGenes.MAX_GENES * 2;
    private static Type<TrGELifeformGenesPacket> type;

    public record GeneRow(LifeformGene gene, int points, int timeLimitTicks, boolean humanoid, boolean boss, Weakening weakening) {
        public GeneRow {
            if (points < 0 || points > LifeformTier.MAX_POINT_CAP || timeLimitTicks < 0 || timeLimitTicks > GECreatedLifeformEffect.MAX_COPY_TICKS
                    || !(weakening.health() > 0 && weakening.health() <= 1) || !(weakening.attack() >= 0 && weakening.attack() <= 1)
                    || !(weakening.standStats() > 0 && weakening.standStats() <= 1)) {
                throw new IllegalArgumentException("Invalid lifeform gene preview");
            }
        }
    }

    public TrGELifeformGenesPacket {
        if (cap < 1 || cap > LifeformGenes.MAX_GENES) throw new IllegalArgumentException("Invalid gene library limit");
        if (hiddenCount < 0) throw new IllegalArgumentException("Invalid hidden gene count");
        genes = List.copyOf(genes);
        NetworkPayloadValidation.requireOutboundCollectionSize(genes.size(), MAX_ROWS, "lifeform genes");
    }

    public TrGELifeformGenesPacket(int entityId, boolean enabled, int cap, @Nullable UUID selectedGeneId, List<GeneRow> genes) {
        this(entityId, enabled, cap, selectedGeneId, genes, 0);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrGELifeformGenesPacket> {
        public Handler(ResourceLocation id) { type = new Type<>(id); }
        public static final StreamCodec<RegistryFriendlyByteBuf, TrGELifeformGenesPacket> STREAM_CODEC = StreamCodec.ofMember(
                TrGELifeformGenesPacket::write, TrGELifeformGenesPacket::new);
        @Override public Type<TrGELifeformGenesPacket> type() { return type; }
        @Override public StreamCodec<? super RegistryFriendlyByteBuf, TrGELifeformGenesPacket> reader() { return STREAM_CODEC; }
        @Override public void handle(TrGELifeformGenesPacket packet, IPayloadContext context) {
            if (ClientProxy.getEntityById(packet.entityId()) instanceof LivingEntity living) {
                GoldExperienceLifeformState.get(living).applyGeneSync(packet);
            }
        }
    }

    public TrGELifeformGenesPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), NetworkUtil.readOptional(buf, in -> in.readUUID()).orElse(null),
                NetworkUtil.readCollection(buf, TrGELifeformGenesPacket::readRow, MAX_ROWS), buf.readVarInt());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeBoolean(enabled);
        buf.writeVarInt(cap);
        NetworkUtil.writeOptionally(selectedGeneId, buf, (out, id) -> out.writeUUID(id));
        NetworkUtil.writeCollection(buf, genes, TrGELifeformGenesPacket::writeRow, MAX_ROWS);
        buf.writeVarInt(hiddenCount);
    }

    private static GeneRow readRow(RegistryFriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        String kind = buf.readUtf(LifeformGene.MAX_SUBTYPE_ID_LENGTH);
        var name = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        ResourceLocation stand = NetworkUtil.readOptional(buf, in -> in.readResourceLocation()).orElse(null);
        int resolve = buf.readVarInt();
        var encodedAppearance = buf.readNbt(NbtAccounter.create(2L * LifeformGene.MAX_APPEARANCE_BYTES));
        if (!(encodedAppearance instanceof CompoundTag appearance)) throw new IllegalArgumentException("Invalid gene appearance tag");
        LifeformGene gene = new LifeformGene(id, kind, name, stand, resolve, appearance, buf.readVarLong());
        return new GeneRow(gene, buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                new Weakening(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean()));
    }

    private static void writeRow(RegistryFriendlyByteBuf buf, GeneRow row) {
        LifeformGene gene = row.gene();
        buf.writeUUID(gene.id());
        buf.writeUtf(gene.subtypeId(), LifeformGene.MAX_SUBTYPE_ID_LENGTH);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, gene.name());
        NetworkUtil.writeOptionally(gene.standId(), buf, (out, id) -> out.writeResourceLocation(id));
        buf.writeVarInt(gene.standResolveLevel());
        buf.writeNbt(gene.appearance());
        buf.writeVarLong(gene.extractedAt());
        buf.writeVarInt(row.points());
        buf.writeVarInt(row.timeLimitTicks());
        buf.writeBoolean(row.humanoid());
        buf.writeBoolean(row.boss());
        buf.writeDouble(row.weakening().health());
        buf.writeDouble(row.weakening().attack());
        buf.writeDouble(row.weakening().standStats());
        buf.writeBoolean(row.weakening().weakened());
    }

    @Override public Type<? extends CustomPacketPayload> type() { return type; }
}
