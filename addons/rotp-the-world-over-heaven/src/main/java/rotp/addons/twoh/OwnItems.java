package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemWrites;
import rotp.addons.twoh.overwrite.ItemWrites.Origin;
import rotp.addons.twoh.overwrite.ItemWrites.Write;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;

/** His own writes on items. Each is kept on its stack, so only stacks he carries are on his list; one on the ground has its own page. */
final class OwnItems {
    static final ResourceLocation ENCHANT = TheWorldOverHeavenAddon.id("item_enchant");
    static final ResourceLocation DURABILITY = TheWorldOverHeavenAddon.id("item_durability");
    static final ResourceLocation UNBREAKABLE = TheWorldOverHeavenAddon.id("item_unbreakable");
    private static final ResourceLocation AURA = TheWorldOverHeavenAddon.id("item_aura");
    private static final ResourceLocation MEAL = TheWorldOverHeavenAddon.id("item_meal");
    private static final ResourceLocation NEVER_CONSUMED = TheWorldOverHeavenAddon.id("item_never_consumed");
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");
    /** Maximum durability as the item itself has it, without a value on the stack. */
    private static final int ITEMS_OWN = -1;

    record Row(UUID id, ResourceLocation operation, Component name, int count, long created) {}

    /**
     * One write on one stack.
     *
     * @param option what the operation wrote of its kind: the enchantment, or {@link ConversionResult#word} of a look; else empty
     * @param end    the game time in ticks at which it is over by itself; 0 for one that is not
     * @param bound  whether it ends with an arena of the Dark Dimension
     */
    record Found(UUID id, ResourceLocation operation, String option, @Nullable Component detail, long created, long end, boolean bound,
            Runnable undo) {}

    private OwnItems() {}

    static List<Row> rows(ServerPlayer author) {
        var rows = new LinkedHashMap<UUID, Row>();
        for (var stack : carried(author)) {
            for (var found : on(stack, author.getUUID(), author.registryAccess())) {
                var name = found.detail() == null ? stack.getHoverName()
                        : Component.translatable("gui.rotp_twoh.page.ledger.at", stack.getHoverName(), found.detail());
                // A stack he has split is still one write.
                rows.merge(found.id(), new Row(found.id(), found.operation(), name, stack.getCount(), found.created()),
                        (row, part) -> new Row(row.id(), row.operation(), row.name(), row.count() + part.count(), row.created()));
            }
        }
        return List.copyOf(rows.values());
    }

    /** Whether he wears a stack that has this write: as armour, or in a Curios slot. */
    static boolean wears(ServerPlayer author, UUID id) {
        return Stream.concat(author.getInventory().armor.stream(), CuriosSlotOverwrites.worn(author).stream())
                .anyMatch(stack -> writes(stack, author).contains(id));
    }

    /** Where he carries a stack that has this write, as its picture names it: a hand first, then his armour. Null when he carries none. */
    static @Nullable TargetRef place(ServerPlayer author, UUID id) {
        if (writes(author.getMainHandItem(), author).contains(id)) return TwohWriteFx.MAIN_HAND;
        if (writes(author.getOffhandItem(), author).contains(id)) return TwohWriteFx.OFF_HAND;
        for (var slot : EquipmentSlot.values()) {
            if (slot.isArmor() && writes(author.getItemBySlot(slot), author).contains(id)) return OverwriteFxPayload.itemIn(slot);
        }
        return carried(author).stream().anyMatch(stack -> writes(stack, author).contains(id)) ? TwohWriteFx.CELL : null;
    }

    /** Takes one write off every stack of his that has it. */
    static boolean undo(ServerPlayer author, UUID id) {
        boolean undone = false;
        for (var stack : carried(author)) {
            undone |= takeOff(stack, author.getUUID(), Set.of(id), author.registryAccess());
        }
        return undone;
    }

    /** Takes one write off a stack that lies on the ground. */
    static boolean undo(ServerPlayer author, ItemEntity drop, UUID id) {
        // Only another stack is sent to those who see the drop.
        var stack = drop.getItem().copy();
        if (!takeOff(stack, author.getUUID(), Set.of(id), author.registryAccess())) return false;
        drop.setItem(stack);
        return true;
    }

    /**
     * Takes off what lies there and off what players there carry whatever was written on it after a moment. Nobody who has
     * The World Over Heaven loses anything.
     *
     * @param momentGameTime in ticks
     * @param writers        whose writes may be taken back
     * @return the writes that were taken off, by their author
     */
    static Map<UUID, Set<UUID>> takeBackSince(ServerLevel level, AABB region, long momentGameTime, Predicate<UUID> writers) {
        var taken = new LinkedHashMap<UUID, Set<UUID>>();
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, region)) {
            // Only another stack is sent to those who see the drop.
            var stack = drop.getItem().copy();
            if (takeOffSince(stack, momentGameTime, writers, level.registryAccess(), taken)) drop.setItem(stack);
        }
        for (var player : level.players()) {
            if (TheWorldOverHeavenAddon.isTwoh(player) || !region.intersects(player.getBoundingBox())) continue;
            for (var stack : carried(player)) takeOffSince(stack, momentGameTime, writers, level.registryAccess(), taken);
        }
        return taken;
    }

    /**
     * Whether something was written on after a moment that lies there or that somebody there carries, or that one of these beings
     * is or carries. It only asks.
     *
     * @param momentGameTime in ticks
     * @param writers        whose writes are asked for
     */
    static boolean isWrittenSince(ServerLevel level, AABB region, Set<UUID> beings, long momentGameTime, Predicate<UUID> writers) {
        var stacks = new ArrayList<ItemStack>();
        level.getEntitiesOfClass(ItemEntity.class, region).forEach(drop -> stacks.add(drop.getItem()));
        for (UUID being : beings) {
            if (TwohOperatorOverwrites.loaded(level.getServer(), being) instanceof ItemEntity drop) stacks.add(drop.getItem());
        }
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (beings.contains(player.getUUID()) || player.level() == level && region.intersects(player.getBoundingBox())) {
                stacks.addAll(carried(player));
            }
        }
        return stacks.stream().anyMatch(stack -> authors(stack).stream().filter(writers).anyMatch(author ->
                on(stack, author, level.registryAccess()).stream().anyMatch(found -> found.created() > momentGameTime)));
    }

    private static boolean takeOffSince(ItemStack stack, long momentGameTime, Predicate<UUID> writers, RegistryAccess registries,
            Map<UUID, Set<UUID>> taken) {
        boolean had = false;
        // What lasts lies under what ends with an arena and is only seen once that one is off.
        boolean more = true;
        while (more) {
            more = false;
            for (UUID author : authors(stack)) {
                if (!writers.test(author)) continue;
                for (var found : on(stack, author, registries)) {
                    if (found.created() <= momentGameTime) continue;
                    found.undo().run();
                    taken.computeIfAbsent(author, ignored -> new HashSet<>()).add(found.id());
                    more = true;
                }
            }
            had |= more;
        }
        return had;
    }

    /** Whose writes a stack carries. */
    private static Set<UUID> authors(ItemStack stack) {
        var authors = new HashSet<UUID>();
        var aura = stack.get(ItemGrantComponents.AURA.get());
        if (aura != null) authors.add(aura.author());
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        if (meal != null) meal.origin().map(Origin::author).ifPresent(authors::add);
        var never = stack.get(NeverConsumed.TYPE.get());
        if (never != null) authors.add(never.author());
        var look = stack.get(ItemGrantComponents.LOOK.get());
        if (look != null) authors.add(look.origin().author());
        ItemWrites.on(stack).forEach(write -> authors.add(write.origin().author()));
        return authors;
    }

    /** The writes of this author that a stack carries. */
    static Set<UUID> writes(ItemStack stack, ServerPlayer author) {
        return on(stack, author.getUUID(), author.registryAccess()).stream().map(Found::id).collect(Collectors.toSet());
    }

    /**
     * Takes these writes of the author off a stack, which is changed in place.
     *
     * @return whether it had one of them
     */
    static boolean takeOff(ItemStack stack, UUID author, Set<UUID> writes, RegistryAccess registries) {
        boolean had = false;
        for (var found : on(stack, author, registries)) {
            if (!writes.contains(found.id())) continue;
            found.undo().run();
            had = true;
        }
        return had;
    }

    static List<Found> on(ItemStack stack, UUID author, RegistryAccess registries) {
        var found = new ArrayList<Found>();
        var aura = stack.get(ItemGrantComponents.AURA.get());
        boolean effectsBound = ArenaHold.covers(stack, ArenaHold.Kind.EFFECTS);
        if (aura != null && aura.author().equals(author)) {
            found.add(new Found(aura.id(), AURA, "", null, aura.created(), 0, effectsBound,
                    off(stack, ArenaHold.Kind.EFFECTS, () -> stack.remove(ItemGrantComponents.AURA.get()))));
        }
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        var origin = meal == null ? null : meal.origin().orElse(null);
        if (origin != null && origin.author().equals(author)) {
            found.add(new Found(origin.id(), MEAL, "", null, origin.created(), 0, effectsBound,
                    off(stack, ArenaHold.Kind.EFFECTS, () -> ItemGrantService.removeMeal(stack))));
        }
        var never = stack.get(NeverConsumed.TYPE.get());
        if (never != null && never.author().equals(author)) {
            found.add(new Found(never.id(), NEVER_CONSUMED, "", null, never.created(), 0,
                    ArenaHold.covers(stack, ArenaHold.Kind.NEVER_CONSUMED),
                    off(stack, ArenaHold.Kind.NEVER_CONSUMED, () -> stack.remove(NeverConsumed.TYPE.get()))));
        }
        var look = stack.get(ItemGrantComponents.LOOK.get());
        if (look != null && look.origin().author().equals(author)) {
            var shown = new ConversionResult(ConversionResult.Kind.ITEM, look.item());
            found.add(new Found(look.origin().id(), FORM, shown.word(), Looks.label(shown), look.origin().created(), look.end(),
                    ArenaHold.covers(stack, ArenaHold.Kind.LOOK),
                    off(stack, ArenaHold.Kind.LOOK, () -> stack.remove(ItemGrantComponents.LOOK.get()))));
        }
        for (var write : ItemWrites.on(stack)) {
            if (write.origin().author().equals(author) && stands(stack, write)) {
                var enchantment = write.operation().equals(ENCHANT) ? enchantment(registries, write.option()) : null;
                found.add(new Found(write.origin().id(), write.operation(), write.option(),
                        enchantment == null ? null : enchantment.value().description(), write.origin().created(), 0,
                        write.arena().isPresent(), () -> takeBack(stack, write, registries)));
            }
        }
        return found;
    }

    /** What ends with an arena has kept what it covered; {@code lasting} takes any other off. */
    private static Runnable off(ItemStack stack, ArenaHold.Kind kind, Runnable lasting) {
        return () -> {
            if (!ArenaHold.takeOff(stack, kind)) lasting.run();
        };
    }

    /**
     * Takes off a stack all that ends with an arena which is over for it, whoever wrote it.
     *
     * @return whether there was anything
     */
    static boolean takeOffWhenOver(ItemStack stack, Predicate<UUID> over, RegistryAccess registries) {
        boolean had = ArenaHold.takeOffWhenOver(stack, over);
        for (var write : ItemWrites.on(stack).reversed()) {
            if (write.arena().filter(over).isEmpty()) continue;
            takeOff(stack, write, registries);
            had = true;
        }
        return had;
    }

    /**
     * Takes one kind of number off a stack that ends with an arena.
     *
     * @return whether there was one
     */
    static boolean takeOffBound(ItemStack stack, ResourceLocation operation, String option, RegistryAccess registries) {
        var write = ItemWrites.find(stack, operation, option);
        if (write == null || write.arena().isEmpty()) return false;
        takeOff(stack, write, registries);
        return true;
    }

    /** What somebody has changed since stays as it is. */
    private static void takeOff(ItemStack stack, Write write, RegistryAccess registries) {
        if (stands(stack, write)) takeBack(stack, write, registries);
        else ItemWrites.drop(stack, write);
    }

    private static List<ItemStack> carried(ServerPlayer player) {
        var stacks = new ArrayList<ItemStack>();
        for (Container container : List.of(player.getInventory(), player.getEnderChestInventory())) {
            for (int slot = 0; slot < container.getContainerSize(); slot++) stacks.add(container.getItem(slot));
        }
        stacks.addAll(CuriosSlotOverwrites.worn(player));
        stacks.add(player.containerMenu.getCarried());
        stacks.removeIf(ItemStack::isEmpty);
        return stacks;
    }

    /** Whether writing this value only takes the author's own earlier write back. */
    static boolean takesBack(ItemStack stack, ResourceLocation operation, String option, int value, ServerPlayer author) {
        var write = ItemWrites.find(stack, operation, option);
        return write != null && write.before() == value && write.origin().author().equals(author.getUUID()) && stands(stack, write);
    }

    /**
     * Remembers what a write just changed on a stack.
     *
     * @param was   the stack before it
     * @param arena the arena that it ends with; null for one that lasts
     */
    static void note(ItemStack was, ItemStack stack, ResourceLocation operation, String option, ServerPlayer author,
            @Nullable UUID arena) {
        var earlier = ItemWrites.find(was, operation, option);
        var bound = Optional.ofNullable(arena);
        boolean again = earlier != null && earlier.origin().author().equals(author.getUUID()) && earlier.arena().equals(bound)
                && stands(was, earlier);
        ItemWrites.put(stack, new Write(operation, option, again ? earlier.before() : value(was, operation, option),
                value(stack, operation, option), new Origin(again ? earlier.origin().id() : UUID.randomUUID(),
                        author.getUUID(), author.server.overworld().getGameTime()), bound));
    }

    /** The write still stands: nobody changed the same thing since. */
    private static boolean stands(ItemStack stack, Write write) {
        return value(stack, write.operation(), write.option()) == write.written();
    }

    private static int value(ItemStack stack, ResourceLocation operation, String option) {
        if (operation.equals(ENCHANT)) {
            var id = ResourceLocation.tryParse(option);
            for (var entry : stack.getOrDefault(storage(stack), ItemEnchantments.EMPTY).entrySet()) {
                if (id != null && entry.getKey().is(id)) return entry.getIntValue();
            }
            return 0;
        }
        if (operation.equals(UNBREAKABLE)) return stack.has(DataComponents.UNBREAKABLE) ? 1 : 0;
        var maximum = stack.getComponentsPatch().get(DataComponents.MAX_DAMAGE);
        return maximum == null || maximum.isEmpty() ? ITEMS_OWN : maximum.get();
    }

    private static void takeBack(ItemStack stack, Write write, RegistryAccess registries) {
        int before = write.before();
        if (write.operation().equals(ENCHANT)) {
            var enchantment = enchantment(registries, write.option());
            if (enchantment != null) enchant(stack, enchantment, before);
        } else if (write.operation().equals(UNBREAKABLE)) {
            stack.set(DataComponents.UNBREAKABLE, before == 0 ? null : new Unbreakable(true));
        } else {
            // Setting the prototype's value clears the patch rather than masking the item's default.
            stack.set(DataComponents.MAX_DAMAGE, before == ITEMS_OWN ? stack.getPrototype().get(DataComponents.MAX_DAMAGE)
                    : Integer.valueOf(before));
        }
        ItemWrites.drop(stack, write);
    }

    static void enchant(ItemStack stack, Holder<Enchantment> enchantment, int level) {
        var written = new ItemEnchantments.Mutable(stack.getOrDefault(storage(stack), ItemEnchantments.EMPTY));
        written.set(enchantment, level);
        stack.set(storage(stack), written.toImmutable());
    }

    static DataComponentType<ItemEnchantments> storage(ItemStack stack) {
        return stack.is(Items.ENCHANTED_BOOK) ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS;
    }

    private static @Nullable Holder<Enchantment> enchantment(RegistryAccess registries, String option) {
        var id = ResourceLocation.tryParse(option);
        return id == null ? null : registries.registryOrThrow(Registries.ENCHANTMENT).getHolder(id).orElse(null);
    }
}
