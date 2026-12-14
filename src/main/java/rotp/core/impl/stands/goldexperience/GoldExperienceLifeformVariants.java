package rotp.core.impl.stands.goldexperience;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.google.common.reflect.TypeToken;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.VariantHolder;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.npc.VillagerDataHolder;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

/** The picker and Create enumerate the same values. Only the id crosses the wire. */
public record GoldExperienceLifeformVariants(boolean supportsBaby, List<Appearance> appearances) {
    public record Appearance(String id, Component displayName) {}

    public record Selection(@Nullable String appearanceId, boolean baby) {
        public static final Selection DEFAULT = new Selection(null, false);
        public static final StreamCodec<FriendlyByteBuf, Selection> STREAM_CODEC = StreamCodec.of(
                (buf, selection) -> {
                    buf.writeBoolean(selection.appearanceId != null);
                    if (selection.appearanceId != null) buf.writeUtf(selection.appearanceId, 256);
                    buf.writeBoolean(selection.baby);
                },
                buf -> new Selection(buf.readBoolean() ? buf.readUtf(256) : null, buf.readBoolean()));
    }

    static GoldExperienceLifeformVariants of(EntitySubtype<?> kind, Level level) {
        // Never change the shared instance used to measure life points or draw the creature.
        if (!(kind.create(level) instanceof Mob probe)) return new GoldExperienceLifeformVariants(false, List.of());
        var appearances = choices(probe).map(choice -> new Appearance(choice.id(), choice.name())).toList();
        probe.setBaby(true);
        return new GoldExperienceLifeformVariants(probe.isBaby(), appearances);
    }

    static boolean apply(Mob mob, Selection selection) {
        if (selection.appearanceId() != null) {
            var choice = choices(mob).filter(option -> option.id().equals(selection.appearanceId())).findFirst();
            if (choice.isEmpty()) return false;
            choice.get().apply(mob);
        }
        if (selection.baby() || mob.isBaby()) mob.setBaby(selection.baby());
        return !selection.baby() || mob.isBaby();
    }

    private static Stream<Choice> choices(Mob mob) {
        if (mob instanceof Sheep) return enumChoices(DyeColor.values(), false);
        if (mob instanceof VillagerDataHolder) {
            return BuiltInRegistries.VILLAGER_TYPE.holders()
                    .map(holder -> new Choice(holder.key().location().toString(), holder.value()));
        }
        if (!(mob instanceof VariantHolder<?> variants)) return Stream.empty();
        Object current = variants.getVariant();
        if (current instanceof Enum<?> value) return enumChoices(value.getDeclaringClass().getEnumConstants(), false);
        if (current instanceof Holder<?> holder) {
            return holder.unwrapKey().stream().flatMap(key -> mob.registryAccess().registryOrThrow(key.registryKey()).holders())
                    .map(entry -> new Choice(entry.key().location().toString(), entry));
        }
        // Optional enum variants (e.g. an undyed shulker) may have no current value to inspect.
        if (current instanceof Optional<?>) {
            Class<?> type = TypeToken.of(mob.getClass()).resolveType(VariantHolder.class.getTypeParameters()[0])
                    .resolveType(Optional.class.getTypeParameters()[0]).getRawType();
            if (type.isEnum()) {
                return Stream.concat(Stream.of(new Choice("none", Optional.empty())),
                        enumChoices((Enum<?>[]) type.getEnumConstants(), true));
            }
        }
        return Stream.empty();
    }

    private static Stream<Choice> enumChoices(Enum<?>[] values, boolean optional) {
        return Arrays.stream(values).map(value -> {
            String id = value instanceof StringRepresentable named ? named.getSerializedName() : value.name().toLowerCase(Locale.ROOT);
            return new Choice(id, optional ? Optional.of(value) : value);
        });
    }

    private record Choice(String id, Object value) {
        @SuppressWarnings("unchecked") // The value comes from this mob's own enum or registry, never from the packet.
        void apply(Mob mob) {
            if (mob instanceof Sheep sheep) sheep.setColor((DyeColor) value);
            else if (mob instanceof VillagerDataHolder villager) {
                villager.setVillagerData(villager.getVillagerData().setType((VillagerType) value));
            }
            else ((VariantHolder<Object>) mob).setVariant(value);
        }

        Component name() {
            if (value instanceof TropicalFish.Pattern pattern) return pattern.displayName();
            if (value instanceof Optional<?> optional && optional.isEmpty()) return Component.translatable("gui.none");
            if (value == Rabbit.Variant.EVIL) return Component.translatable("entity.minecraft.killer_bunny");
            String key = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
            if (key.equals("snow")) return Component.translatable("block.minecraft.snow");
            if (value instanceof VillagerType && id.startsWith("minecraft:")) return Component.translatable("biome.minecraft." + key);
            if (DyeColor.byName(key, null) != null) return Component.translatable("color.minecraft." + key);
            String label = key.substring(key.indexOf(':') + 1).replace('_', ' ');
            return Component.translatableWithFallback("jojo_ripples.lifeform.variant." + key.replace(':', '.'),
                    org.apache.commons.lang3.StringUtils.capitalize(label));
        }
    }
}
