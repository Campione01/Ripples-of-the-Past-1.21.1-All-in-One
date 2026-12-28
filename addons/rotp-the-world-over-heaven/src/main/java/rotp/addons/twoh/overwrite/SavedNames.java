package rotp.addons.twoh.overwrite;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/** How names of beings and things are saved. Another mod's can hold what no save takes, and the whole world's would stop at it. */
public final class SavedNames {
    /** A name that cannot be saved as it is, is saved as its plain text. */
    public static final Codec<Component> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<T> encode(Component name, DynamicOps<T> ops, T prefix) {
            var whole = ComponentSerialization.CODEC.encode(name, ops, prefix);
            return whole.isSuccess() ? whole : ComponentSerialization.CODEC.encode(Component.literal(name.getString()), ops, prefix);
        }

        @Override
        public <T> DataResult<Pair<Component, T>> decode(DynamicOps<T> ops, T input) {
            return ComponentSerialization.CODEC.decode(ops, input);
        }
    };

    private SavedNames() {}
}
