package rotp.addons.twoh.overwrite.conversion;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.KindNames;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.core.api.entity.LifeClassifier;

/** The persistent result of a living-source form change. */
public record ConversionResult(Kind kind, ResourceLocation id) {
    public enum Kind { CREATURE, OBJECT, ITEM, BLOCK }

    public static final StreamCodec<ByteBuf, ConversionResult> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal),
            ConversionResult::kind,
            ResourceLocation.STREAM_CODEC, ConversionResult::id, ConversionResult::new);

    public ConversionResult {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(id);
    }

    public static Optional<ConversionResult> fromWire(ServerLevel level, OverwriteWire.ResultRef result) {
        int index = result.registryIndex();
        if (result.count() != 1) return Optional.empty();
        return switch (result.kind()) {
            case BLOCK -> index < BuiltInRegistries.BLOCK.size()
                    && FormTrials.makes(level.getServer(), BuiltInRegistries.BLOCK.byId(index))
                    ? Optional.of(new ConversionResult(Kind.BLOCK, BuiltInRegistries.BLOCK.getKey(BuiltInRegistries.BLOCK.byId(index))))
                    : Optional.empty();
            case ITEM -> index < BuiltInRegistries.ITEM.size()
                    && FormTrials.makes(level.getServer(), BuiltInRegistries.ITEM.byId(index))
                    ? Optional.of(new ConversionResult(Kind.ITEM, BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(index))))
                    : Optional.empty();
            case ENTITY -> index < BuiltInRegistries.ENTITY_TYPE.size()
                    ? entity(level, BuiltInRegistries.ENTITY_TYPE.byId(index)) : Optional.empty();
        };
    }

    public static ConversionResult block(BlockState state) {
        return new ConversionResult(Kind.BLOCK, BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static Optional<ConversionResult> entity(ServerLevel level, EntityType<?> type) {
        if (type == null || !OverwriteEntityCatalogue.formResult(type, level)) return Optional.empty();
        return switch (LifeClassifier.of(type, level)) {
            case LIFE -> Optional.of(new ConversionResult(Kind.CREATURE, EntityType.getKey(type)));
            case NOT_LIVING, CONSTRUCT -> Optional.of(new ConversionResult(Kind.OBJECT, EntityType.getKey(type)));
            case PLAYER, STAND -> Optional.empty();
        };
    }

    public Optional<EntityType<?>> entityType() {
        return kind == Kind.CREATURE || kind == Kind.OBJECT ? BuiltInRegistries.ENTITY_TYPE.getOptional(id) : Optional.empty();
    }

    public Optional<BlockState> blockState() {
        return kind == Kind.BLOCK ? BuiltInRegistries.BLOCK.getOptional(id).map(block -> block.defaultBlockState()) : Optional.empty();
    }

    public Optional<ItemStack> itemStack() {
        return switch (kind) {
            case ITEM -> BuiltInRegistries.ITEM.getOptional(id).map(Item::getDefaultInstance).filter(stack -> !stack.isEmpty());
            case BLOCK -> blockState().map(state -> state.getBlock().asItem().getDefaultInstance()).filter(stack -> !stack.isEmpty());
            default -> Optional.empty();
        };
    }

    /** All of it in one word, "block:minecraft:stone". {@link #read} makes the result of it again. */
    public String word() {
        return kind.name().toLowerCase(Locale.ROOT) + ":" + id;
    }

    /** Empty for a text that is no such word. */
    public static Optional<ConversionResult> read(String word) {
        String[] parts = word.split(":", 2);
        ResourceLocation id = parts.length < 2 ? null : ResourceLocation.tryParse(parts[1]);
        return id == null ? Optional.empty() : Arrays.stream(Kind.values()).filter(kind -> kind.name().equalsIgnoreCase(parts[0]))
                .findFirst().map(kind -> new ConversionResult(kind, id));
    }

    /** As the game calls it; its id when the mod it comes from is missing. */
    public Component name() {
        Optional<Component> name = switch (kind) {
            case CREATURE, OBJECT -> entityType().map(KindNames::of);
            case BLOCK -> blockState().map(state -> KindNames.of(state.getBlock()));
            case ITEM -> itemStack().map(KindNames::of);
        };
        return name.orElseGet(() -> Component.literal(id.toString()));
    }
}
