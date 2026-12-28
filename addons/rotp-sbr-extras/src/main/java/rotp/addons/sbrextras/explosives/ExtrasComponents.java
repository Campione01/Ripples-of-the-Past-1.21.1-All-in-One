package rotp.addons.sbrextras.explosives;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;

public final class ExtrasComponents {
    static final DeferredRegister.DataComponents TYPES =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ExtrasAddon.MOD_ID);

    public record Detonator(int delay, int countDown, Optional<UUID> uuid) {
        public static final Detonator IDLE = new Detonator(10, -1, Optional.empty());
        public boolean active() { return countDown >= 0; }
    }

    public record Detonative(Optional<UUID> uuid, float explosionPower) {
        // Belts carry 3. A creative client may send any component, and a huge or non-finite power stalls the server.
        public static final float MAX_POWER = 16.0F;

        public Detonative {
            explosionPower = Float.isFinite(explosionPower) ? Math.clamp(explosionPower, 0.0F, MAX_POWER) : 0.0F;
        }
    }

    // An identical replacement in the owner's inventory must never be taken by snapshot undo.
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> BELT_TRANSFER =
            TYPES.<UUID>registerComponentType("belt_transfer", builder -> builder.persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Detonator>> ITEM_DETONATOR =
            TYPES.<Detonator>registerComponentType("item_detonator", builder -> builder.persistent(
                    RecordCodecBuilder.create(i -> i.group(
                            Codec.INT.fieldOf("delay").forGetter(Detonator::delay),
                            Codec.INT.fieldOf("countDown").forGetter(Detonator::countDown),
                            UUIDUtil.CODEC.optionalFieldOf("uuid").forGetter(Detonator::uuid)
                    ).apply(i, Detonator::new))).networkSynchronized(StreamCodec.composite(
                            ByteBufCodecs.INT, Detonator::delay, ByteBufCodecs.INT, Detonator::countDown,
                            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Detonator::uuid, Detonator::new)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Detonative>> ITEM_DETONATIVE =
            TYPES.<Detonative>registerComponentType("item_detonative", builder -> builder.persistent(
                    RecordCodecBuilder.create(i -> i.group(
                            UUIDUtil.CODEC.optionalFieldOf("uuid").forGetter(Detonative::uuid),
                            Codec.FLOAT.fieldOf("explosionPower").forGetter(Detonative::explosionPower)
                    ).apply(i, Detonative::new))).networkSynchronized(StreamCodec.composite(
                            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Detonative::uuid,
                            ByteBufCodecs.FLOAT, Detonative::explosionPower, Detonative::new)));

    private ExtrasComponents() {}
}
