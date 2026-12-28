package rotp.addons.sbrextras.mount;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.wardrobe.AppearanceLayers;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

public final class MountSync {
    private static Function<Mob, Optional<ResourceLocation>> coatResolver = mount -> Optional.empty();

    private MountSync() {}

    /** Register the server's named-coat lookup. An empty result restores the vanilla coat. */
    public static void registerCoat(Function<Mob, Optional<ResourceLocation>> resolver) {
        coatResolver = resolver;
    }

    public static ItemStack visible(Mob mount, MountSlot slot) {
        if (!mount.level().isClientSide() && slot != MountSlot.PLATE) {
            ItemStack overlay = AppearanceLayers.projectedPiece(mount, ClothesSlotType.valueOf(slot.name()));
            if (!overlay.isEmpty()) return overlay;
        }
        ItemStack copy = MountWardrobe.equipped(mount, slot);
        return mount.level().isClientSide() ? copy : MountWardrobe.display(mount, slot, copy);
    }

    public static Optional<ResourceLocation> coat(Mob mount) {
        return mount.level().isClientSide() ? mount.getData(MountFeature.VIEW).coat()
                : AppearanceLayers.coat(mount).or(() -> coatResolver.apply(mount));
    }

    /** Server hook for changes outside a slot transaction, such as a renamed mount. */
    public static void refresh(Mob mount) {
        if (!mount.level().isClientSide() && MountWardrobe.supports(mount)) {
            PacketDistributor.sendToPlayersTrackingEntity(mount, snapshot(mount));
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Snapshot.TYPE, Snapshot.CODEC,
                (packet, context) -> packet.apply(context.player().level()));
    }

    static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof Mob mount
                && MountWardrobe.supports(mount)) {
            PacketDistributor.sendToPlayer(player, snapshot(mount));
        }
    }

    private static Snapshot snapshot(Mob mount) {
        List<ItemStack> items = MountSlot.ORDER.stream().map(slot -> visible(mount, slot)).toList();
        return new Snapshot(mount.level().dimension().location(), mount.getId(), mount.getUUID(),
                new View(items, coat(mount)));
    }

    /** This transient attachment belongs to the tracked entity, so untracking discards its view. */
    public record View(List<ItemStack> items, Optional<ResourceLocation> coat) {
        static View empty() {
            return new View(Collections.nCopies(MountSlot.ORDER.size(), ItemStack.EMPTY), Optional.empty());
        }
    }

    public record Snapshot(ResourceLocation dimension, int id, UUID uuid, View view) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(ExtrasAddon.id("mount_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
                StreamCodec.ofMember(Snapshot::encode, Snapshot::decode);

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }

        private void encode(RegistryFriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeVarInt(id);
            buf.writeUUID(uuid);
            for (MountSlot slot : MountSlot.ORDER) {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, view.items().get(slot.index()));
            }
            buf.writeOptional(view.coat(), (out, coat) -> out.writeResourceLocation(coat));
        }

        private static Snapshot decode(RegistryFriendlyByteBuf buf) {
            ResourceLocation dimension = buf.readResourceLocation();
            int id = buf.readVarInt();
            UUID uuid = buf.readUUID();
            List<ItemStack> items = new ArrayList<>();
            for (MountSlot slot : MountSlot.ORDER) {
                items.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
            }
            return new Snapshot(dimension, id, uuid, new View(List.copyOf(items),
                    buf.readOptional(in -> in.readResourceLocation())));
        }

        void apply(Level level) {
            if (level.dimension().location().equals(dimension) && level.getEntity(id) instanceof Mob mount
                    && mount.getUUID().equals(uuid)) {
                mount.setData(MountFeature.VIEW, view);
            }
        }
    }
}
