package rotp.addons.anubis.api;

import java.util.Objects;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;

/**
 * What a stack says about the spirit. It has one home at a time (or one in each half of its broken antique sword), and that lies in
 * ordinary storage; what a Stand shows in its hand is a copy to be thrown away. Reading works on both sides, writing is for
 * {@code Dwellings} and {@code Grips} alone, on the server.
 */
public final class SwordStacks {
    // Made here and only entered by the register: every stack is asked for them, also those made before the registers are filled.
    static final DataComponentType<Dwelling> DWELLING = type(Dwelling.CODEC, Dwelling.STREAM_CODEC);
    private static final DataComponentType<Unit> DISPLAY = type(Unit.CODEC, StreamCodec.unit(Unit.INSTANCE));

    private SwordStacks() {}

    private static <T> DataComponentType<T> type(Codec<T> codec, StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec) {
        return DataComponentType.<T>builder().persistent(codec).networkSynchronized(streamCodec).build();
    }

    public static void register(IEventBus modBus) {
        DeferredRegister.DataComponents components =
                DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, AnubisAddon.MOD_ID);
        components.register("dwelling", () -> DWELLING);
        components.register("display", () -> DISPLAY);
        components.register(modBus);
    }

    /** Null for plain steel, and for a home the world has not seen yet. */
    @Nullable
    public static SwordIdentity identity(ItemStack stack) {
        Dwelling dwelling = Dwelling.of(stack);
        return dwelling == null ? null : dwelling.spirit().orElse(null);
    }

    /** Whether the holder's Stand has the blade of this stack. */
    public static boolean isLent(ItemStack stack) {
        Dwelling dwelling = Dwelling.of(stack);
        return dwelling != null && dwelling.lent();
    }

    /** What a Stand shows in its hand. It must never get into anybody's storage. */
    public static boolean isDisplay(ItemStack stack) {
        return stack.has(DISPLAY);
    }

    /** Only for {@code Dwellings}: whether the spirit lives in the stack. Null leaves nothing of it there; the sword itself stays as it is. */
    public static void write(ItemStack stack, @Nullable Dwelling dwelling) {
        if (!Objects.equals(dwelling, Dwelling.of(stack))) {
            stack.set(DWELLING, dwelling);
        }
    }

    /** Only for {@code Grips}, and for whoever settles things after time was turned back: nothing for plain steel. */
    public static void setLent(ItemStack stack, boolean lent) {
        Dwelling dwelling = Dwelling.of(stack);
        if (dwelling != null) {
            write(stack, new Dwelling(dwelling.spirit(), lent));
        }
    }

    /** Only for {@code Dwellings}: a copy becomes something to look at. */
    public static void makeDisplay(ItemStack copy) {
        copy.remove(DWELLING);
        copy.set(DISPLAY, Unit.INSTANCE);
    }
}
