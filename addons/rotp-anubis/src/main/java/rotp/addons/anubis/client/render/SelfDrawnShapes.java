package rotp.addons.anubis.client.render;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import rotp.addons.anubis.AnubisAddon;

/**
 * Where the blade of a sword lies that draws itself and tells nobody. When it is first seen it is asked to draw itself once more, for
 * {@link DrawnFaces}, and that is read like any model; a moment later once again. Only a blade that has stood still in between has a shape,
 * for whatever is laid behind one that moves would hang beside it. Kept until the resources are loaded anew. Render thread only.
 */
final class SelfDrawnShapes {
    private static final int SECOND_LOOK_AFTER_MILLIS = 500;
    /** One that changes what it says about itself again and again has no shape from then on: it must not be drawn anew each time. */
    private static final int MOST_LOOKS_OF_ONE = 24;
    private static final float STOOD_STILL_TEXELS = 0.25F;
    /** What does not begin near the fist is not held as a sword is. */
    private static final float NEAR_THE_FIST_BLOCKS = 4 / 16F;
    /** Whatever else stands on a stack may change how it looks. */
    private static final Set<DataComponentType<?>> NOT_SEEN = Set.of(DataComponents.DAMAGE, DataComponents.MAX_DAMAGE,
            DataComponents.UNBREAKABLE, DataComponents.REPAIR_COST, DataComponents.CUSTOM_NAME, DataComponents.ITEM_NAME, DataComponents.LORE,
            DataComponents.RARITY, DataComponents.ENCHANTMENTS, DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponents.ATTRIBUTE_MODIFIERS,
            DataComponents.HIDE_ADDITIONAL_TOOLTIP, DataComponents.HIDE_TOOLTIP);
    /** Another one on each stack, only to tell them apart. */
    private static final ResourceLocation GECKOLIB_ID = ResourceLocation.fromNamespaceAndPath("geckolib", "stack_animatable_id");
    private static final Logger LOGGER = LogUtils.getLogger();

    /** @param look what stands on the stack, without what nobody can see */
    private record Key(Item item, DataComponentPatch look, ItemDisplayContext context) {}

    /** @param first what the first look has found, until the second one @param sword what both have; null when there is nothing */
    private record Known(@Nullable BladeShape first, long secondLookAtMillis, @Nullable SolidSword sword) {
        private static final Known NOTHING = new Known(null, 0, null);
    }

    private static final Map<Key, Known> KNOWN = new HashMap<>();
    private static final Map<Item, Integer> LOOKS = new HashMap<>();

    private SelfDrawnShapes() {}

    static void forgetAll() {
        KNOWN.clear();
        LOOKS.clear();
    }

    /**
     * Null when nobody knows it, or not yet.
     *
     * @param context how it is shown: some draw themselves otherwise in each view
     * @param model that of the item, not yet turned for the hand
     */
    @Nullable
    static SolidSword of(ItemStack stack, ItemDisplayContext context, BakedModel model) {
        Key key = new Key(stack.getItem(), stack.getComponentsPatch().forget(SelfDrawnShapes::isNotSeen), context);
        Known known = KNOWN.get(key);
        if (known == null) {
            if (LOOKS.merge(key.item, 1, Integer::sum) > MOST_LOOKS_OF_ONE) {
                return null;
            }
            known = first(look(stack, context, model), stack);
            KNOWN.put(key, known);
        } else if (known.first != null && Util.getMillis() >= known.secondLookAtMillis) {
            known = second(known.first, look(stack, context, model), stack);
            KNOWN.put(key, known);
        }
        return known.sword;
    }

    private static boolean isNotSeen(DataComponentType<?> type) {
        ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
        return NOT_SEEN.contains(type) || GECKOLIB_ID.equals(id) || id != null && AnubisAddon.MOD_ID.equals(id.getNamespace());
    }

    private static Known first(@Nullable BladeShape shape, ItemStack stack) {
        if (shape == null) {
            LOGGER.info("No blade found on {}, which draws itself; it has no second one", stack.getItem());
            return Known.NOTHING;
        }
        return new Known(shape, Util.getMillis() + SECOND_LOOK_AFTER_MILLIS, null);
    }

    private static Known second(BladeShape before, @Nullable BladeShape now, ItemStack stack) {
        if (now == null || !stoodStill(before, now)) {
            LOGGER.info("The blade of {}, which draws itself, does not stand still; it has no second one", stack.getItem());
            return Known.NOTHING;
        }
        return new Known(null, 0, SolidSword.of(before, true));
    }

    /** Only the steel: a stone may turn in the guard. */
    private static boolean stoodStill(BladeShape before, BladeShape now) {
        List<BladeCell> steelBefore = before.cells().stream().filter(BladeCell::steel).toList();
        List<BladeCell> steelNow = now.cells().stream().filter(BladeCell::steel).toList();
        if (steelBefore.size() != steelNow.size()) {
            return false;
        }
        float most = STOOD_STILL_TEXELS * before.texelBlocks();
        for (int i = 0; i < steelBefore.size(); i++) {
            for (int k = 0; k < 4; k++) {
                if (steelBefore.get(i).corners()[k].distance(steelNow.get(i).corners()[k]) > most) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Null when it cannot be read, or is nothing like a sword in a fist. */
    @Nullable
    private static BladeShape look(ItemStack stack, ItemDisplayContext context, BakedModel model) {
        // Its glint would come as faces of its own.
        ItemStack plain = stack.copy();
        plain.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
        DrawnFaces drawn = new DrawnFaces();
        try {
            IClientItemExtensions.of(plain).getCustomRenderer().renderByItem(plain, context, new PoseStack(), drawn, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("{} cannot be asked how it looks; it has no second blade", stack.getItem(), failure);
            return null;
        }
        List<BladeShapes.Face> faces = drawn.all();
        BladeShape shape = faces == null ? null : BladeShapes.ofDrawn(model, faces);
        return shape != null && shape.rows() > 0 && isInTheFist(shape) ? shape : null;
    }

    private static boolean isInTheFist(BladeShape shape) {
        float most = NEAR_THE_FIST_BLOCKS / shape.sizeInHand();
        for (BladeCell cell : shape.cells()) {
            for (Vector3f corner : cell.corners()) {
                if (corner.distance(shape.grip()) <= most) {
                    return true;
                }
            }
        }
        return false;
    }
}
