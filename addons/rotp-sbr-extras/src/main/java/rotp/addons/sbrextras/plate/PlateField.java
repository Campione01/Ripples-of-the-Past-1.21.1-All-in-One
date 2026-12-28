package rotp.addons.sbrextras.plate;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** A write belongs to one detail on the physical plate, including plates without a race registration. */
public enum PlateField {
    NUMBER, CLOTH, BASE, TEXT;

    public final String key = name().toLowerCase(Locale.ROOT);
    private final String marker = "rotp_sbr_extras:plate_write_" + key;

    public Tag read(NumberPlate face) {
        return switch (this) {
            case NUMBER -> StringTag.valueOf(face.number());
            case CLOTH -> IntTag.valueOf(face.cloth());
            case BASE -> IntTag.valueOf(face.base());
            case TEXT -> IntTag.valueOf(face.text());
        };
    }

    public boolean accepts(Tag value) {
        return this == NUMBER ? value instanceof StringTag && NumberPlate.valid(value.getAsString())
                : value instanceof IntTag;
    }

    public Optional<UUID> owner(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return data.hasUUID(marker) ? Optional.of(data.getUUID(marker)) : Optional.empty();
    }

    public ItemStack changed(ItemStack stack, Tag value, Optional<UUID> owner) {
        var face = NumberPlate.get(stack);
        var changed = switch (this) {
            case NUMBER -> face.renumber(value.getAsString());
            case CLOTH -> face.colors(((IntTag) value).getAsInt(), face.base(), face.text());
            case BASE -> face.colors(face.cloth(), ((IntTag) value).getAsInt(), face.text());
            case TEXT -> face.colors(face.cloth(), face.base(), ((IntTag) value).getAsInt());
        };
        ItemStack copy = stack.copy();
        NumberPlate.set(copy, changed);
        owner.ifPresent(id -> CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> tag.putUUID(marker, id)));
        return copy;
    }

    /** An anvil edit or dye supersedes just that detail, even if the original value returns later. */
    static void clearChanged(ItemStack stack, NumberPlate before, NumberPlate after) {
        if (stack.has(DataComponents.CUSTOM_DATA)) {
            for (var field : values()) {
                if (!field.read(before).equals(field.read(after)) && field.owner(stack).isPresent()) {
                    CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(field.marker));
                }
            }
        }
    }
}
