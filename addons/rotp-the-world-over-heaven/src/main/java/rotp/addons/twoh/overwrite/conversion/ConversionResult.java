package rotp.addons.twoh.overwrite.conversion;

import java.util.Objects;
import java.util.Optional;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.core.api.entity.LifeClassifier;

/** The persistent result of a living-source form change. */
public record ConversionResult(Kind kind, ResourceLocation id) {
    public enum Kind { CREATURE, OBJECT, ITEM, BLOCK }

    public ConversionResult {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(id);
    }

    public static Optional<ConversionResult> fromWire(ServerLevel level, OverwriteWire.ResultRef result) {
        int index = result.registryIndex();
        if (result.count() != 1) return Optional.empty();
        return switch (result.kind()) {
            case BLOCK -> index < BuiltInRegistries.BLOCK.size()
                    ? Optional.of(new ConversionResult(Kind.BLOCK, BuiltInRegistries.BLOCK.getKey(BuiltInRegistries.BLOCK.byId(index))))
                    : Optional.empty();
            case ITEM -> index < BuiltInRegistries.ITEM.size()
                    ? Optional.of(new ConversionResult(Kind.ITEM, BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(index))))
                    : Optional.empty();
            case ENTITY -> index < BuiltInRegistries.ENTITY_TYPE.size()
                    ? entity(level, BuiltInRegistries.ENTITY_TYPE.byId(index)) : Optional.empty();
        };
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
            case ITEM -> BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).filter(stack -> !stack.isEmpty());
            case BLOCK -> blockState().map(BlockState::getBlock).map(ItemStack::new).filter(stack -> !stack.isEmpty());
            default -> Optional.empty();
        };
    }
}
