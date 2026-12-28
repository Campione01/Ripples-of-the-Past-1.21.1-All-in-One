package rotp.addons.sbrextras.wardrobe;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountSync;
import rotp.addons.sbrextras.mount.MountWardrobe;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.hamon.entity.HamonMasterEntity;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

/** Ordered cosmetic writes. Neither the saved layers nor the tracked view is an inventory. */
public final class AppearanceLayers {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ExtrasAddon.MOD_ID);
    private static final Supplier<AttachmentType<List<Layer>>> LAYERS = TYPES.register("appearance_layers",
            () -> AttachmentType.<List<Layer>>builder(() -> List.of()).serialize(Layer.CODEC.listOf()).build());
    private static final Supplier<AttachmentType<View>> VIEW = TYPES.register("appearance_view",
            () -> AttachmentType.builder(() -> View.EMPTY).sync(View.STREAM).build());

    public record Layer(UUID recordId, String slot, ResourceLocation appearance, long expiresAt) {
        private static final Codec<Layer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("source").forGetter(Layer::recordId),
                Codec.STRING.fieldOf("slot").forGetter(Layer::slot),
                ResourceLocation.CODEC.fieldOf("appearance").forGetter(Layer::appearance),
                Codec.LONG.fieldOf("expires_at").forGetter(Layer::expiresAt)
        ).apply(instance, Layer::new));
    }

    /** Only the four rendered pieces reach the wearer and trackers, including on initial pairing. */
    private record View(Map<ClothesSlotType, ItemStack> pieces) {
        private static final View EMPTY = new View(Map.of());
        private static final StreamCodec<RegistryFriendlyByteBuf, View> STREAM =
                StreamCodec.ofMember(View::encode, View::decode);

        private void encode(RegistryFriendlyByteBuf buf) {
            for (var part : ClothesSlotType.values()) {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, pieces.getOrDefault(part, ItemStack.EMPTY));
            }
        }

        private static View decode(RegistryFriendlyByteBuf buf) {
            var pieces = new EnumMap<ClothesSlotType, ItemStack>(ClothesSlotType.class);
            for (var part : ClothesSlotType.values()) {
                ItemStack piece = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
                if (!piece.isEmpty()) pieces.put(part, piece);
            }
            return new View(Map.copyOf(pieces));
        }
    }

    private AppearanceLayers() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        NeoForge.EVENT_BUS.addListener(AppearanceLayers::onJoin);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity wearer
                && wearer.hasData(LAYERS) && humanoid(wearer)) {
            refresh(wearer);
        }
    }

    // The core adds its clothing layer to HumanoidModel renderers. Keep renderer classes off the server.
    public static boolean humanoid(LivingEntity wearer) {
        return wearer instanceof Player || wearer instanceof Zombie || wearer instanceof AbstractSkeleton
                || wearer instanceof AbstractPiglin || wearer instanceof Giant || wearer instanceof EnderMan
                || wearer instanceof HamonMasterEntity;
    }

    public static List<Layer> layers(LivingEntity wearer) {
        return wearer.getExistingData(LAYERS).orElse(List.of());
    }

    public static void replace(LivingEntity wearer, List<Layer> layers) {
        if (layers.isEmpty()) wearer.removeData(LAYERS);
        else wearer.setData(LAYERS, List.copyOf(layers));
        refresh(wearer);
    }

    public static Map<ClothesSlotType, ItemStack> humanView(LivingEntity wearer) {
        View view = wearer.getExistingDataOrNull(VIEW);
        return view == null ? Map.of() : view.pieces();
    }

    public static void refresh(LivingEntity wearer) {
        if (wearer instanceof Mob mount && MountWardrobe.supports(mount)) {
            MountSync.refresh(mount);
            return;
        }
        var pieces = new EnumMap<ClothesSlotType, ItemStack>(ClothesSlotType.class);
        for (var part : ClothesSlotType.values()) {
            ItemStack piece = projectedPiece(wearer, part);
            if (!piece.isEmpty()) pieces.put(part, piece);
        }
        if (!pieces.isEmpty()) wearer.setData(VIEW, new View(Map.copyOf(pieces)));
        else if (wearer.hasData(VIEW)) wearer.removeData(VIEW);
    }

    public static boolean accepts(LivingEntity wearer, String slot, ResourceLocation id) {
        if (slot.equals("coat")) {
            return (wearer instanceof Horse && id.equals(StorySets.VALKYRIE)
                    || wearer instanceof Camel && id.equals(StorySets.CAMEL))
                    && wearer.level().holderLookup(JojoRegistries.CLOTHES_SETS_REG_KEY)
                            .get(ResourceKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, id)).isPresent();
        }
        for (var part : ClothesSlotType.values()) {
            if (slot.equals(part.getSerializedName())) return !piece(wearer, part, id).isEmpty();
        }
        return false;
    }

    private static ItemStack piece(LivingEntity wearer, ClothesSlotType part, ResourceLocation id) {
        var key = ResourceKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, id);
        var set = wearer.level().holderLookup(JojoRegistries.CLOTHES_SETS_REG_KEY).get(key).orElse(null);
        if (set == null || set.value().getPiece(part) == null) return ItemStack.EMPTY;
        var result = ModItems.CLOTHES_BASE_ITEM.get().makeClothesPieceStack(set, part);
        if (wearer instanceof Mob mount && MountWardrobe.supports(mount)) {
            return part != ClothesSlotType.FEET && MountWardrobe.accepts(mount, MountSlot.valueOf(part.name()), result)
                    ? result : ItemStack.EMPTY;
        }
        return humanoid(wearer) && ClothesSlotType.canEquip(result, part) ? result : ItemStack.EMPTY;
    }

    public static ItemStack projectedPiece(LivingEntity wearer, ClothesSlotType part) {
        for (var layer : layers(wearer).reversed()) {
            if (layer.slot().equals(part.getSerializedName()) && layer.expiresAt() > wearer.level().getGameTime()) {
                ItemStack piece = piece(wearer, part, layer.appearance());
                if (!piece.isEmpty()) return piece;
            }
        }
        return ItemStack.EMPTY;
    }

    public static Optional<ResourceLocation> coat(Mob mount) {
        for (var layer : layers(mount).reversed()) {
            if (layer.slot().equals("coat") && layer.expiresAt() > mount.level().getGameTime()
                    && accepts(mount, "coat", layer.appearance())) {
                return Optional.of(layer.appearance());
            }
        }
        return Optional.empty();
    }
}
