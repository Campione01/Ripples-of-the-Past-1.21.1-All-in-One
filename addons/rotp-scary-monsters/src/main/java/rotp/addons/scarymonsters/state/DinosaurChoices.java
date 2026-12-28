package rotp.addons.scarymonsters.state;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.util.INBTSerializable;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;

/**
 * What Make Dinosaur turns a source into (owner: 轉化種類可在同體型中選擇): one choice per list (living, object), size
 * class and the source's body family, so a kind chosen for walking creatures does not turn flyers into it. Any kind of
 * the size class may be chosen, of any family (coordinator, 2026-11-25); none chosen is Random, a kind of the source's
 * own family (flyers become pterosaurs, swimmers swimmers), so the default follows the owner's instinct rule. Kept
 * through death.
 */
public final class DinosaurChoices implements INBTSerializable<CompoundTag> {
    private final Map<KindList, Map<ScaryDinosaurType, Map<Body, ResourceLocation>>> chosen = new EnumMap<>(KindList.class);

    @Nullable
    public ResourceLocation get(KindList list, ScaryDinosaurType size, Body family) {
        Map<ScaryDinosaurType, Map<Body, ResourceLocation>> bySize = chosen.get(list);
        Map<Body, ResourceLocation> byFamily = bySize != null ? bySize.get(size) : null;
        return byFamily != null ? byFamily.get(family) : null;
    }

    public void set(KindList list, ScaryDinosaurType size, Body family, @Nullable ResourceLocation kind) {
        Map<Body, ResourceLocation> byFamily = chosen.computeIfAbsent(list, ignored -> new EnumMap<>(ScaryDinosaurType.class))
                .computeIfAbsent(size, ignored -> new EnumMap<>(Body.class));
        if (kind == null) byFamily.remove(family);
        else byFamily.put(family, kind);
    }

    // The server replies to each click in order, including rejected choices. Only the last snapshot is current.
    private int pending;

    public void predict(KindList list, ScaryDinosaurType size, Body family, @Nullable ResourceLocation kind) {
        pending++;
        set(list, size, family, kind);
    }

    public void accept(HolderLookup.Provider provider, CompoundTag snapshot) {
        if (pending > 0 && --pending > 0) return;
        deserializeNBT(provider, snapshot);
    }

    public void copyFrom(DinosaurChoices other) {
        chosen.clear();
        other.chosen.forEach((list, bySize) -> bySize.forEach((size, byFamily) ->
                byFamily.forEach((family, kind) -> set(list, size, family, kind))));
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        chosen.forEach((list, bySize) -> {
            CompoundTag sizes = new CompoundTag();
            bySize.forEach((size, byFamily) -> {
                CompoundTag families = new CompoundTag();
                byFamily.forEach((family, kind) -> families.putString(name(family), kind.toString()));
                if (!families.isEmpty()) sizes.put(size.id(), families);
            });
            if (!sizes.isEmpty()) tag.put(name(list), sizes);
        });
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        chosen.clear();
        for (KindList list : KindList.values()) {
            CompoundTag sizes = tag.getCompound(name(list));
            for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
                if (sizes.contains(size.id(), Tag.TAG_STRING)) {
                    // the first part-2 build kept one choice per size class: it was meant for walking sources
                    ResourceLocation kind = ResourceLocation.tryParse(sizes.getString(size.id()));
                    if (kind != null) set(list, size, Body.GROUND, kind);
                    continue;
                }
                CompoundTag families = sizes.getCompound(size.id());
                for (Body family : Body.values()) {
                    ResourceLocation kind = ResourceLocation.tryParse(families.getString(name(family)));
                    if (families.contains(name(family)) && kind != null) set(list, size, family, kind);
                }
            }
        }
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
