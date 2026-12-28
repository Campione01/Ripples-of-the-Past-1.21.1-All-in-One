package rotp.addons.heyya;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/** One private, transient result per player. Only the gesture timestamp is public. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record ForesightPayload(UUID owner, ResourceLocation dimension, Timing timing, Optional<BlockPos> block,
        Optional<Contact> contact, boolean fromCompanion) implements CustomPacketPayload {
    // The restored marker can be older than the one it replaces. Order by publication, animate by origin.
    public record Timing(long published, long start, long until, boolean written) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Timing> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Timing::published, ByteBufCodecs.VAR_LONG, Timing::start,
                ByteBufCodecs.VAR_LONG, Timing::until, ByteBufCodecs.BOOL, Timing::written, Timing::new);
    }

    public long pingAt() { return timing.start(); }

    private static final Type<ForesightPayload> TYPE = new Type<>(HeyYaMod.id("foresight_ping"));
    private static final AttachmentType<ForesightPayload> MARK = AttachmentType.builder(() ->
            new ForesightPayload(Util.NIL_UUID, Level.OVERWORLD.location(), new Timing(-1, -1, -1, false),
                    Optional.empty(), Optional.empty(), false)).build();
    private static final StreamCodec<RegistryFriendlyByteBuf, ForesightPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ForesightPayload::owner,
            ResourceLocation.STREAM_CODEC, ForesightPayload::dimension,
            Timing.CODEC, ForesightPayload::timing,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), ForesightPayload::block,
            ByteBufCodecs.optional(Contact.CODEC), ForesightPayload::contact,
            ByteBufCodecs.BOOL, ForesightPayload::fromCompanion,
            ForesightPayload::new);

    public record Contact(int id, UUID uuid) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Contact> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Contact::id, UUIDUtil.STREAM_CODEC, Contact::uuid, Contact::new);
    }

    @Override
    public Type<ForesightPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void registerMark(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TYPE.id(), () -> MARK);
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, WhisperPayload.TYPE.id(), () -> WhisperPayload.LAST);
    }

    @SubscribeEvent
    public static void registerPayload(RegisterPayloadHandlersEvent event) {
        event.registrar("3").playToClient(TYPE, CODEC, (payload, context) -> payload.apply(context.player()))
                .playToClient(WhisperPayload.TYPE, WhisperPayload.CODEC,
                        (payload, context) -> WhisperPayload.Client.apply(context.player(), payload));
    }

    static void send(ServerPlayer user, @Nullable BlockPos block, @Nullable Entity entity, @Nullable LivingEntity source) {
        AdviceState.marked(user, block, entity, source);
    }

    static void publish(ServerPlayer user, @Nullable BlockPos block, @Nullable Entity entity, boolean fromCompanion,
            long start, long until, boolean written) {
        ForesightPayload payload = new ForesightPayload(user.getUUID(), user.level().dimension().location(),
                new Timing(user.level().getGameTime(), start, until, written), Optional.ofNullable(block),
                entity == null ? Optional.empty() : Optional.of(new Contact(entity.getId(), entity.getUUID())), fromCompanion);
        payload.apply(user);
        if (user.connection != null) PacketDistributor.sendToPlayer(user, payload);
    }

    private boolean belongsTo(Player user) {
        return owner.equals(user.getUUID()) && dimension.equals(user.level().dimension().location());
    }

    private void apply(Player user) {
        if (!belongsTo(user)) return;
        ForesightPayload previous = user.getExistingDataOrNull(MARK);
        if (previous != null && previous.belongsTo(user) && previous.timing.published > timing.published) return;
        if (block.isEmpty() && contact.isEmpty()) user.removeData(MARK);
        else user.setData(MARK, this);
    }

    @Nullable
    public static ForesightPayload current(Player user) {
        ForesightPayload mark = user.getExistingDataOrNull(MARK);
        if (mark == null || !mark.belongsTo(user) || !user.isAlive()) return null;
        HeyYaState state = HeyYaState.view(user);
        long now = user.level().getGameTime();
        boolean visible = mark.timing.written || mark.fromCompanion || state.active() && state.pingAt() == mark.pingAt();
        if (!visible || now < mark.pingAt() || now >= mark.timing.until) return null;
        if (mark.contact.isPresent()) {
            Contact contact = mark.contact.get();
            Entity target = user.level().getEntity(contact.id());
            if (target == null || !target.isAlive() || !contact.uuid.equals(target.getUUID())
                    || user.distanceToSqr(target) > Foresight.radius(user) * Foresight.radius(user)) return null;
        }
        else if (mark.block.isEmpty()
                || user.blockPosition().distSqr(mark.block.get()) > Foresight.radius(user) * Foresight.radius(user)) return null;
        return mark;
    }

    static void expire(Player user) {
        ForesightPayload mark = user.getExistingDataOrNull(MARK);
        // The owner packet can reach a client before the matching public pose snapshot.
        if (mark != null && (!mark.belongsTo(user) || !user.isAlive()
                || user.level().getGameTime() >= mark.timing.until
                || (!mark.timing.written && !mark.fromCompanion && !user.level().isClientSide()
                    && !HeyYaState.view(user).active()))) {
            user.removeData(MARK);
        }
        if (user.level().isClientSide()) WhisperPayload.Client.expire(user);
    }
}
