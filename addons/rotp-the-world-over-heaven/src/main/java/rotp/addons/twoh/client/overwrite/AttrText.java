package rotp.addons.twoh.client.overwrite;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.ISlotType;

/**
 * The words of the attribute editor from the game's own registries: an attribute's name and its value in its own
 * format, a mod's name, a Curios slot's name and icon as Curios gives them. An id this client does not know reads as
 * itself.
 */
public final class AttrText {
    private AttrText() {}

    @Nullable
    private static Attribute attribute(ResourceLocation id) {
        return BuiltInRegistries.ATTRIBUTE.get(id);
    }

    public static Component name(ResourceLocation id) {
        Attribute a = attribute(id);
        return a != null ? Component.translatable(a.getDescriptionId()) : Component.literal(id.toString());
    }

    /** A value as the attribute writes it itself (NeoForge's toValueComponent: its unit, its percent, on or off). */
    public static Component value(ResourceLocation id, double value) {
        Attribute a = attribute(id);
        return a != null ? a.toValueComponent(null, value, TooltipFlag.NORMAL)
                : Component.literal(OwText.oneDecimal(value));
    }

    public static Component range(ResourceLocation id, double min, double max) {
        return Component.translatable("gui.rotp_twoh.cap.range", value(id, min), value(id, max));
    }

    /** A percent range: "-25%～+25%". */
    public static Component percentRange(double min, double max) {
        return Component.translatable("gui.rotp_twoh.cap.range", CorpseCaps.number("percent", min),
                CorpseCaps.number("percent", max, min < 0 && max > 0));
    }

    /** A mod's name in the mod list, or its namespace. */
    public static String mod(String namespace) {
        return ModList.get().getModContainerById(namespace).map(c -> c.getModInfo().getDisplayName())
                .orElse(namespace);
    }

    /** A Curios slot kind's name, Curios' own translation (curios.identifier.&lt;id&gt;). */
    public static Component slotName(String id) {
        return Component.translatableWithFallback("curios.identifier." + id, id);
    }

    /** A Curios slot kind's icon on the block atlas, drawn at 16 x 16; nothing without Curios. */
    public static void slotIcon(GuiGraphics g, String id, int x, int y) {
        ResourceLocation icon = ModList.get().isLoaded("curios") ? Curios.icon(id) : null;
        if (icon != null) {
            TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(icon);
            g.blit(x, y, 0, 16, 16, sprite);
        }
    }

    /** Loaded only with Curios present. */
    private static final class Curios {
        @Nullable
        static ResourceLocation icon(String id) {
            return CuriosApi.getSlot(id, true).map(ISlotType::getIcon).orElse(null);
        }
    }
}
