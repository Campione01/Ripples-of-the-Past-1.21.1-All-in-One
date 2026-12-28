package rotp.addons.anubis.client;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.addons.anubis.sword.SwordSetup;

/** What has become of our own steel, as its item models show it. How far it is out of its scabbard is {@code OurModels}' business. */
final class AntiqueSwordLooks {
    private AntiqueSwordLooks() {}

    static void register() {
        ItemProperties.register(SwordSetup.ANTIQUE_SWORD.get(), AnubisAddon.id("broken"),
                (stack, level, entity, seed) -> AntiqueSwordState.of(stack).broken() ? 1 : 0);
        ItemProperties.register(SwordSetup.ANTIQUE_SWORD.get(), AnubisAddon.id("rust"), (stack, level, entity, seed) -> rust(stack));
        ItemProperties.register(SwordSetup.POINT.get(), AnubisAddon.id("rust"), (stack, level, entity, seed) -> rust(stack));
    }

    /** Not a whole third for the first two stages; the models ask for a little less. */
    private static float rust(ItemStack stack) {
        return (float) AntiqueSwordState.of(stack).rustStage() / AntiqueSwordState.MAX_RUST_STAGE;
    }
}
