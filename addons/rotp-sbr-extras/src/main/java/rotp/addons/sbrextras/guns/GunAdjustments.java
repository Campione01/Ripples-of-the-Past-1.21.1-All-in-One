package rotp.addons.sbrextras.guns;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/** Each field keeps its own current write. Only a completed refill supersedes an amount write. */
public record GunAdjustments(Optional<UUID> enchantment, Optional<UUID> quantity, long reloadGeneration) {
    private static final GunAdjustments EMPTY = new GunAdjustments(Optional.empty(), Optional.empty(), 0);
    static final Codec<GunAdjustments> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.optionalFieldOf("enchantment").forGetter(GunAdjustments::enchantment),
            UUIDUtil.CODEC.optionalFieldOf("quantity").forGetter(GunAdjustments::quantity),
            Codec.LONG.fieldOf("reload_generation").forGetter(GunAdjustments::reloadGeneration)
    ).apply(i, GunAdjustments::new));
    static final StreamCodec<ByteBuf, GunAdjustments> STREAM = StreamCodec.composite(
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), GunAdjustments::enchantment,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), GunAdjustments::quantity,
            ByteBufCodecs.VAR_LONG, GunAdjustments::reloadGeneration, GunAdjustments::new);

    public static GunAdjustments of(ItemStack stack) {
        return stack.getOrDefault(GunItems.ADJUSTMENTS.get(), EMPTY);
    }

    public Optional<UUID> owner(boolean amount) {
        return amount ? quantity : enchantment;
    }

    public void bind(ItemStack stack, boolean amount, Optional<UUID> owner) {
        var next = amount ? new GunAdjustments(enchantment, owner, reloadGeneration)
                : new GunAdjustments(owner, quantity, reloadGeneration);
        if (next.enchantment.isEmpty() && next.quantity.isEmpty()) {
            stack.remove(GunItems.ADJUSTMENTS.get());
        } else {
            stack.set(GunItems.ADJUSTMENTS.get(), next);
        }
    }

    static void reloaded(ItemStack stack) {
        var current = of(stack);
        if (current.quantity.isPresent()) {
            stack.set(GunItems.ADJUSTMENTS.get(), new GunAdjustments(
                    current.enchantment, current.quantity, current.reloadGeneration + 1));
        }
    }

    /** A different deficit cancels the unpaid action. A timing change keeps the elapsed ticks. */
    public static void reconcileReload(ItemStack stack, boolean amount, int oldDuration, int newDuration) {
        var state = GunState.of(stack);
        if (!state.reloading()) return;
        if (amount) {
            stack.set(GunItems.GUN_STATE.get(), state.reload(-1, 0));
        } else if (newDuration != oldDuration) {
            int elapsed = Math.max(0, oldDuration - state.reloadTicks());
            stack.set(GunItems.GUN_STATE.get(), state.reload(state.reloadStartTick(), Math.max(1, newDuration - elapsed)));
        }
    }
}
