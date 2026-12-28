package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** The enchantment he writes on a stack: he names it before anything can be written, and its levels follow from it. */
public final class EnchantmentChoice {
    /** The option while he has named none. */
    public static final int NONE = -1;

    private EnchantmentChoice() {}

    /**
     * One enchantment for one stack. {@code raw} is its number in the registry, which a request names it by;
     * {@code fits}: the game lets this item have it; {@code level}: what the stack has of it, -1 when it had none as
     * the page opened and nothing newer is known (a dropped stack).
     */
    public record Entry(int raw, ResourceLocation id, Component name, int maxLevel, boolean fits, int level) {}

    public static boolean is(OpDef op) {
        return op.source() != null && op.source().handler() == Handler.ITEM_ENCHANT;
    }

    /** The enchantments of the world he is in; null outside one. */
    @Nullable
    public static Registry<Enchantment> registry() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.registryAccess().registry(Registries.ENCHANTMENT).orElse(null);
    }

    /** All of them for this stack, by their numbers; {@code current}: the page is told of every change of the stack. */
    public static List<Entry> of(@Nullable Registry<Enchantment> registry, @Nullable OwItems.Held stack, boolean current) {
        return registry == null || stack == null ? List.of()
                : IntStream.range(0, registry.size()).mapToObj(raw -> entry(registry, stack, current, raw))
                        .filter(Objects::nonNull).toList();
    }

    /** One of them; null for none, or without a stack. */
    @Nullable
    public static Entry entry(@Nullable Registry<Enchantment> registry, @Nullable OwItems.Held stack, boolean current,
            int raw) {
        Enchantment enchantment = registry == null || stack == null ? null : registry.byId(raw);
        if (enchantment == null) {
            return null;
        }
        ResourceLocation id = registry.getKey(enchantment);
        return new Entry(raw, id, name(enchantment, id), enchantment.getMaxLevel(),
                enchantment.canEnchant(new ItemStack(BuiltInRegistries.ITEM.get(stack.item()))),
                stack.enchantments().stream().filter(has -> has.effect().equals(id)).findFirst()
                        .map(OwModel.EffectView::amplifier).orElse(current ? 0 : -1));
    }

    private static Component name(Enchantment enchantment, ResourceLocation id) {
        Component own = enchantment.description();
        return own.getContents() instanceof TranslatableContents key && key.getFallback() == null
                ? Component.translatableWithFallback(key.getKey(), OwText.words(id.toString()), key.getArgs()) : own;
    }

    /** Whether he may write some level of it now; taking off what the stack has needs no part of the Saint's Corpse. */
    public static boolean open(OpDef op, Entry entry) {
        return entry.fits() || entry.level() > 0 || compatible(CorpseLimitText.values(op.id()));
    }

    private static boolean compatible(Map<String, Double> corpse) {
        return corpse.getOrDefault("compatible_only", 0.0) == 0;
    }

    /** What opens it; null when it is open. */
    @Nullable
    public static Component lock(OpDef op, Entry entry) {
        return open(op, entry) ? null : CorpseLimitText.unlock(op.id(), EnchantmentChoice::compatible).reason();
    }

    /** The levels he may write of it, 0 to take it off; it starts with the next one up. */
    public static OwModel.Magnitude levels(OpDef op, Entry entry) {
        Map<String, Double> corpse = CorpseLimitText.values(op.id());
        double most = corpse.getOrDefault("vanilla_max_only", 0.0) != 0 ? entry.maxLevel()
                : corpse.getOrDefault("server_max", 0.0) != 0 ? op.magnitude().max()
                : corpse.getOrDefault("max_level", op.magnitude().max());
        int server = OwRows.enchantmentCap();
        most = Math.max(1, server > 0 ? Math.min(most, server) : most);
        return new OwModel.Magnitude(entry.level() == 0 ? 1 : 0, most, 1, Math.clamp(entry.level() + 1, 1, most),
                op.magnitude().unit());
    }

    /** What to ask the server to learn whether this stack takes an enchantment at all; null without a stack. */
    @Nullable
    public static OwQuotes.Key probe(OpDef op, TargetKind kind, int row, @Nullable Registry<Enchantment> registry,
            @Nullable OwItems.Held stack) {
        List<Entry> all = of(registry, stack, true);
        Entry likely = all.stream().filter(entry -> entry.level() > 0).findFirst()
                .or(() -> all.stream().filter(Entry::fits).findFirst()).or(() -> all.stream().findFirst()).orElse(null);
        return likely == null ? null : OwQuotes.Key.of(new OwPricing.Query(op, kind, row, likely.level() > 0 ? 0 : 1,
                likely.raw(), false, -1));
    }

    /** A level as the game writes it, "V"; 0 takes the enchantment off. */
    public static MutableComponent level(int level) {
        return level == 0 ? Component.translatable("gui.rotp_twoh.item_edit.remove")
                : Component.translatableWithFallback("enchantment.level." + level, Integer.toString(level));
    }

    /** What a quick slot writes, "Sharpness V"; null when this world has no such enchantment. */
    @Nullable
    public static Component pinned(@Nullable Registry<Enchantment> registry, int raw, int level) {
        Enchantment enchantment = registry == null ? null : registry.byId(raw);
        if (enchantment == null) {
            return null;
        }
        Component name = name(enchantment, registry.getKey(enchantment));
        return level == 0 ? level(0).append(" ").append(name)
                : Component.empty().append(name).append(" ").append(level(level));
    }
}
