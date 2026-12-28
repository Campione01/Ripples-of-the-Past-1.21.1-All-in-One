package rotp.addons.twoh.net;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.mojang.logging.LogUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.net.OverwriteWire.ItemSnapshot;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.core.util.mod.LogOnce;

/**
 * What a client needs of a stack to draw it as every inventory does. It is written out once, on the server thread: the packet
 * that carries it is encoded on another thread, and more than once.
 *
 * @param components a {@link DataComponentPatch} as the game sends it, without what is heavy and on no picture; empty where there
 *                   was no room for it, and the stack is drawn by what else its {@link ItemSnapshot} says
 */
public record ItemPicture(byte[] components) {
    /** The most that one stack takes. A head with the signed skin of a player needs about a third of it. */
    public static final int STACK_BYTES = 4 * 1024;
    public static final ItemPicture PLAIN = new ItemPicture(new byte[0]);
    static final StreamCodec<FriendlyByteBuf, ItemPicture> STREAM_CODEC = StreamCodec.of(
            (buffer, picture) -> buffer.writeByteArray(picture.components), buffer -> new ItemPicture(buffer.readByteArray(STACK_BYTES)));

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<DataComponentType<?>> HEAVY = Set.of(DataComponents.CONTAINER, DataComponents.WRITTEN_BOOK_CONTENT,
            DataComponents.WRITABLE_BOOK_CONTENT, DataComponents.BLOCK_ENTITY_DATA, DataComponents.BEES);
    /** What the game itself draws an item by. */
    private static final Set<DataComponentType<?>> DRAWN = Set.of(DataComponents.DAMAGE, DataComponents.MAX_DAMAGE,
            DataComponents.UNBREAKABLE, DataComponents.CUSTOM_NAME, DataComponents.CUSTOM_MODEL_DATA, DataComponents.POTION_CONTENTS,
            DataComponents.DYED_COLOR, DataComponents.MAP_COLOR, DataComponents.FIREWORK_EXPLOSION, DataComponents.FIREWORKS,
            DataComponents.PROFILE, DataComponents.BANNER_PATTERNS, DataComponents.BASE_COLOR, DataComponents.POT_DECORATIONS,
            DataComponents.TRIM, DataComponents.LODESTONE_TRACKER, DataComponents.BLOCK_STATE);

    /**
     * The whole stack but for its heavy components; of one that is still too large only what the game itself looks at, and
     * {@link #PLAIN} when that does not fit either. Server thread.
     */
    public static ItemPicture of(ItemStack stack, RegistryAccess registries, int mostBytes) {
        int room = Math.min(mostBytes, STACK_BYTES);
        var whole = written(stack, stack.getComponentsPatch().forget(HEAVY::contains), registries, room);
        return whole != null ? whole : Objects.requireNonNullElse(written(stack, drawn(stack), registries, room), PLAIN);
    }

    private static @Nullable ItemPicture written(ItemStack stack, DataComponentPatch patch, RegistryAccess registries, int mostBytes) {
        var buffer = buffer(Unpooled.buffer(), registries);
        try {
            DataComponentPatch.STREAM_CODEC.encode(buffer, patch);
            return buffer.readableBytes() > mostBytes ? null : new ItemPicture(ByteBufUtil.getBytes(buffer));
        } catch (RuntimeException failure) {
            LogOnce.warn(LOGGER, stack.getItem(), "Not every component of {} can be sent; it is drawn without them",
                    stack.getItemHolder().getRegisteredName(), failure);
            return null;
        } finally {
            buffer.release();
        }
    }

    private static DataComponentPatch drawn(ItemStack stack) {
        var drawn = new ItemStack(stack.getItemHolder(), stack.getCount(), stack.getComponentsPatch()
                .forget(type -> !DRAWN.contains(type) && type != ItemGrantComponents.LOOK.get()));
        drawn.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, stack.hasFoil());
        drawn.set(DataComponents.RARITY, stack.getRarity());
        var loaded = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).getItems();
        if (!loaded.isEmpty()) {
            drawn.set(DataComponents.CHARGED_PROJECTILES,
                    ChargedProjectiles.of(loaded.stream().map(shot -> new ItemStack(shot.getItem())).toList()));
        }
        // a bundle is drawn by how full it is, not by what with
        int sixtyFourths = Math.round(BundleItem.getFullnessDisplay(stack) * Item.DEFAULT_MAX_STACK_SIZE);
        if (sixtyFourths > 0) {
            drawn.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.STICK, sixtyFourths))));
        }
        return drawn.getComponentsPatch();
    }

    /**
     * The stack to draw, and good for nothing else. The caller keeps it for as long as it draws it: the game looks for the skin of
     * a head once for each stack, and puts it on that one. Client thread.
     */
    public static ItemStack stack(ItemSnapshot item, RegistryAccess registries) {
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(item.type()), item.count());
        byte[] components = item.picture().components;
        if (components.length > 0) {
            try {
                stack.applyComponents(DataComponentPatch.STREAM_CODEC.decode(buffer(Unpooled.wrappedBuffer(components), registries)));
                return stack;
            } catch (RuntimeException failure) {
                LogOnce.warn(LOGGER, item.type(), "The components of {} cannot be read; it is drawn plain", item.type(), failure);
            }
        }
        if (item.damage() > 0 && (item.props() == null || !item.props().unbreakable())) {
            stack.set(DataComponents.MAX_DAMAGE, item.maxDamage());
            stack.setDamageValue(item.damage());
        }
        if (!item.enchantments().isEmpty()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    private static RegistryFriendlyByteBuf buffer(ByteBuf bytes, RegistryAccess registries) {
        return new RegistryFriendlyByteBuf(bytes, registries, ConnectionType.NEOFORGE);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ItemPicture picture && Arrays.equals(components, picture.components);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(components);
    }

    @Override
    public String toString() {
        return "ItemPicture[" + components.length + " bytes]";
    }
}
