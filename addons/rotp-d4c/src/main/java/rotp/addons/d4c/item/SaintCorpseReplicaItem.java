package rotp.addons.d4c.item;

import java.util.List;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A copy of a Saint Corpse part beyond the world's one real part (R773, the coordinator's ruling): it has the part's
 * picture in grey and is labelled, gives no effect, is in no corpse tag and crafts nothing. Players keep what they collected.
 */
public final class SaintCorpseReplicaItem extends Item {
    public SaintCorpseReplicaItem(Properties properties) {
        super(properties);
    }

    /** Values for the replica model override, including the existing values for saved replica IDs. */
    public static float partIndex(ItemStack stack) {
        ResourceLocation of = stack.get(D4CSaintCorpse.REPLICA_OF.get());
        if (of == null || !D4CAddon.MOD_ID.equals(of.getNamespace())) {
            return 0.0F;
        }
        return switch (of.getPath()) {
            case "saint_corpse_ears" -> 0.1F;
            case "saint_corpse_eyes" -> 0.2F;
            case "saint_corpse_left_eye" -> 0.21F;
            case "saint_corpse_right_eye" -> 0.22F;
            case "saint_corpse_eye_bundle" -> 0.23F;
            case "saint_corpse_head" -> 0.3F;
            case "saint_corpse_heart" -> 0.4F;
            case "saint_corpse_left_arm" -> 0.5F;
            case "saint_corpse_right_arm" -> 0.6F;
            case "saint_corpse_legs" -> 0.7F;
            case "saint_corpse_thorax" -> 0.8F;
            case "saint_corpse_spine" -> 0.9F;
            case "complete_saint_corpse" -> 1.0F;
            default -> 0.0F;
        };
    }

    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation of = stack.get(D4CSaintCorpse.REPLICA_OF.get());
        Item item = of != null ? BuiltInRegistries.ITEM.get(of) : null;
        return item != null && (D4CSaintCorpse.isCorpse(item) || item == D4CAddon.SAINT_CORPSE_EYES.get())
                ? Component.translatable(getDescriptionId() + ".named", item.getDescription())
                : super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
            TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".tooltip")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
