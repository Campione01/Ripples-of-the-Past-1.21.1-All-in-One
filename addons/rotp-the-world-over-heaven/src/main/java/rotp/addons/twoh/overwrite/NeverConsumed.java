package rotp.addons.twoh.overwrite;

import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record NeverConsumed(UUID id, UUID author, double preserveChance, long created) {
    private static final Codec<NeverConsumed> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(NeverConsumed::id),
            UUIDUtil.CODEC.fieldOf("author").forGetter(NeverConsumed::author),
            Codec.doubleRange(0, 1).optionalFieldOf("preserve_chance", 1.0).forGetter(NeverConsumed::preserveChance),
            Codec.LONG.optionalFieldOf("created", 0L).forGetter(NeverConsumed::created)
    ).apply(instance, NeverConsumed::new));
    private static final StreamCodec<RegistryFriendlyByteBuf, NeverConsumed> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, NeverConsumed::id,
            UUIDUtil.STREAM_CODEC, NeverConsumed::author,
            ByteBufCodecs.DOUBLE, NeverConsumed::preserveChance,
            ByteBufCodecs.VAR_LONG, NeverConsumed::created,
            NeverConsumed::new);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TheWorldOverHeavenAddon.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<NeverConsumed>> TYPE =
            COMPONENTS.registerComponentType("never_consumed", builder -> builder
                    .persistent(CODEC).networkSynchronized(STREAM_CODEC));

    public NeverConsumed {
        if (!(preserveChance >= 0 && preserveChance <= 1)) {
            throw new IllegalArgumentException("Never-consumed preservation chance must be between zero and one");
        }
    }

    public NeverConsumed(UUID id, UUID author, double preserveChance) {
        this(id, author, preserveChance, 0);
    }

    public NeverConsumed(UUID id, UUID author) {
        this(id, author, 1);
    }

    public boolean rollPreserve(RandomSource random) {
        return preserveChance == 1 || preserveChance > 0 && random.nextDouble() < preserveChance;
    }

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    public static boolean isPresent(ItemStack stack) {
        return stack.has(TYPE.get());
    }

    /** For a copy that leaves its stack for good, as a shot arrow does. */
    public static void strip(ItemStack copy) {
        copy.remove(TYPE.get());
        ArenaHold.forget(copy, ArenaHold.Kind.NEVER_CONSUMED);
    }
}
