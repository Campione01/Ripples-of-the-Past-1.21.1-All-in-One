package rotp.addons.tubularbells;

import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The core's ItemTracking owns single items only. A scent travels with any sized stack,
 * including split copies, without taking over another ability's persistent tracker.
 */
record ScentDecoy(UUID id, long until) {
    private static final StreamCodec<RegistryFriendlyByteBuf, ScentDecoy> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ScentDecoy::id, ByteBufCodecs.VAR_LONG, ScentDecoy::until, ScentDecoy::new);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TubularBellsAddon.MOD_ID);
    // A chunk reload keeps the trail. A different server session must clean the component instead.
    private static UUID session = UUID.randomUUID();
    private static final Codec<ScentDecoy> SAVED = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(ScentDecoy::id),
            Codec.LONG.fieldOf("until").forGetter(ScentDecoy::until),
            UUIDUtil.CODEC.fieldOf("session").forGetter((ScentDecoy value) -> session))
            .apply(instance, (id, until, stamp) -> new ScentDecoy(id, session.equals(stamp) ? until : 0)));
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<ScentDecoy>> DECOY =
            COMPONENTS.registerComponentType("decoy", builder -> builder.persistent(SAVED).networkSynchronized(CODEC));

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent event) -> session = UUID.randomUUID());
        NeoForge.EVENT_BUS.addListener(ScentStorage::load);
    }

    static UUID session() {
        return session;
    }

    static UUID mark(ItemEntity drop, long until) {
        ItemStack copy = drop.getItem().copy();
        UUID id = mark(copy, until);
        drop.setItem(copy);
        return id;
    }

    static UUID mark(ItemStack stack, long until) {
        ScentDecoy previous = stack.get(DECOY.get());
        UUID id = previous == null || previous.until <= until - Scent.DURATION ? UUID.randomUUID() : previous.id;
        if (previous == null || previous.until < until) {
            stack.set(DECOY.get(), new ScentDecoy(id, until));
        }
        return id;
    }

    @Nullable
    static ScentDecoy on(ItemStack stack) {
        return stack.isEmpty() ? null : stack.get(DECOY.get());
    }

    static boolean matches(Entity entity, UUID id) {
        long now = entity.level().getGameTime();
        if (entity instanceof ItemEntity drop) {
            return matches(drop.getItem(), id, now);
        }
        return entity instanceof LivingEntity living && visit(living, stack -> matches(stack, id, now));
    }

    private static boolean matches(ItemStack stack, UUID id, long now) {
        ScentDecoy scent = stack.get(DECOY.get());
        return !stack.isEmpty() && scent != null && scent.until > now && scent.id.equals(id);
    }

    static void clean(Entity entity, long now) {
        if (entity instanceof ItemEntity drop && expired(drop.getItem(), now)) {
            ItemStack copy = drop.getItem().copy();
            copy.remove(DECOY.get());
            drop.setItem(copy);
        }
        else if (entity instanceof LivingEntity living) {
            visit(living, stack -> {
                if (expired(stack, now)) {
                    stack.remove(DECOY.get());
                }
                return false;
            });
        }
    }

    static long clean(Container inventory, long now) {
        long next = Long.MAX_VALUE;
        boolean changed = false;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            ScentDecoy scent = on(stack);
            if (scent == null) continue;
            if (scent.until <= now) {
                stack.remove(DECOY.get());
                changed = true;
            } else {
                next = Math.min(next, scent.until);
            }
        }
        if (changed) inventory.setChanged();
        return next;
    }

    private static boolean expired(ItemStack stack, long now) {
        ScentDecoy scent = stack.get(DECOY.get());
        return scent != null && scent.until <= now;
    }

    /** Stop at the first matching slot. Player inventory already covers hands and armor. */
    private static boolean visit(LivingEntity living, Predicate<ItemStack> test) {
        if (living instanceof Player player) {
            return inContainer(player.getInventory(), test) || test.test(player.containerMenu.getCarried());
        }
        for (ItemStack stack : living.getAllSlots()) {
            if (test.test(stack)) {
                return true;
            }
        }
        return living instanceof InventoryCarrier carrier && inContainer(carrier.getInventory(), test);
    }

    private static boolean inContainer(Container inventory, Predicate<ItemStack> test) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (test.test(inventory.getItem(slot))) {
                return true;
            }
        }
        return false;
    }
}
