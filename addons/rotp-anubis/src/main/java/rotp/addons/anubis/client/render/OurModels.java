package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.client.fx.LookSettings;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.addons.anubis.sword.SwordSetup;

/**
 * What the models of the spirit's own sword have to know. In a slot, in a frame and where it lies about, a model of its own shows the
 * stone and the back lit, as they are when it is calm. In a hand and where it stands in the ground the model is plain steel, and
 * {@link BladeLights} adds what changes all the time.
 */
public final class OurModels {
    /** From this stage on our steel has too little left of itself to shine. */
    private static final int RUSTED_FROM_STAGE = 2;

    /** While a model is looked up for a hand; at any other time the stack alone counts. */
    @Nullable
    private static Posture asked;

    private OurModels() {}

    /** On the client's setup, once the items are there. */
    static void register() {
        registerForEitherHalf(SwordSetup.ANTIQUE_SWORD.get());
        registerForEitherHalf(SwordSetup.POINT.get());
        ItemProperties.register(SwordSetup.ANTIQUE_SWORD.get(), AnubisAddon.id("posture"),
                (stack, level, entity, seed) -> (asked == null ? Posture.onStack(stack) : asked).property());
    }

    private static void registerForEitherHalf(Item item) {
        ItemProperties.register(item, AnubisAddon.id("dwelt"), (stack, level, entity, seed) -> livesIn(stack) ? 1 : 0);
        ItemProperties.register(item, AnubisAddon.id("look"), (stack, level, entity, seed) -> LookSettings.spirit().ordinal());
    }

    /** The model of our antique sword as it looks in this posture, whatever its stack says. */
    static BakedModel in(Posture posture, ItemStack stack, @Nullable LivingEntity body) {
        asked = posture;
        try {
            return Minecraft.getInstance().getItemRenderer().getModel(stack, body == null ? null : body.level(), body, 0);
        } finally {
            asked = null;
        }
    }

    /** Whether the spirit is to be seen on this stack, or on the one it is a picture of. */
    static boolean livesIn(ItemStack stack) {
        return Dwelling.of(stack) != null || SwordStacks.isDisplay(stack);
    }

    /** Our steel, whole or either half of it. */
    public static boolean isOurs(ItemStack stack) {
        return isAntiqueSword(stack) || isPoint(stack);
    }

    static boolean isPoint(ItemStack stack) {
        return stack.is(SwordSetup.POINT.get());
    }

    static boolean isRusted(ItemStack stack) {
        return AntiqueSwordState.of(stack).rustStage() >= RUSTED_FROM_STAGE;
    }

    /** Whether it has a hilt and a scabbard of ours. */
    static boolean isAntiqueSword(ItemStack stack) {
        return stack.is(SwordSetup.ANTIQUE_SWORD.get());
    }
}
