package rotp.core.impl.stands.goldexperience.client;

import javax.annotation.Nullable;

import rotp.core.config.client.screen.ConfigChoiceIcons;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.core.JojoMod;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * The creature icon of the settings' lists ({@link ConfigChoices.IconKind#ENTITY}), such as the Gold Experience lifeform
 * exceptions: the creature's portrait as the lifeform menu draws it; on the title screen its egg or the letters of its
 * name; a kind this game does not know, "?".
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class LifeformChoiceIcon {
    private LifeformChoiceIcon() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ConfigChoiceIcons.register(ConfigChoices.IconKind.ENTITY, LifeformChoiceIcon::render);
    }

    /** The entity type an item of such a list names: its whole id ({@code minecraft:wolf}, or {@code wolf}), else none. */
    @Nullable
    public static ResourceLocation typeOf(String id) {
        return id.isBlank() ? null : ResourceLocation.tryParse(id.strip());
    }

    // always true: even a kind it cannot find gets its "?" here (the settings' own fallback, entity_icon/unknown.png, is
    // fully transparent)
    static boolean render(GuiGraphics graphics, String id, int x, int y, int size) {
        LifeformPortrait.render(graphics, null, typeOf(id), x, y, size, false, 1.0F);
        return true;
    }
}
