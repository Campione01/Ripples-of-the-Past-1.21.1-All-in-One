package rotp.addons.bnrwk.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.IItemDecorator;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import rotp.addons.bnrwk.ArmedItems;
import rotp.addons.bnrwk.BnrwkAddon;

/** A small brass clock face with a red pin in the slot corner of any item that carries a clock pin. */
@EventBusSubscriber(modid = BnrwkAddon.MOD_ID, value = Dist.CLIENT)
public final class ArmedSlotClock {
    static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(BnrwkAddon.MOD_ID, "textures/gui/armed_clock.png");
    private static final int WIDTH = 8;
    private static final int HEIGHT = 7;

    private static final IItemDecorator DECORATOR = (graphics, font, stack, x, y) -> {
        if (!ArmedItems.isArmed(stack)) return false;
        graphics.pose().pushPose();
        // above the item model and under the stack count
        graphics.pose().translate(0.0F, 0.0F, 190.0F);
        graphics.blit(TEXTURE, x, y, 0.0F, 0.0F, WIDTH, HEIGHT, WIDTH, HEIGHT);
        graphics.pose().popPose();
        return true;
    };

    private ArmedSlotClock() {}

    @SubscribeEvent
    public static void register(RegisterItemDecorationsEvent event) {
        // any stack can be armed, so every item carries the check
        BuiltInRegistries.ITEM.forEach(item -> event.register(item, DECORATOR));
    }
}
