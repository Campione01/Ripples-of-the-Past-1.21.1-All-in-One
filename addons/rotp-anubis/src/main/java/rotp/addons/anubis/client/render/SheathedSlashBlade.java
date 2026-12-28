package rotp.addons.anubis.client.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Optional;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.client.render.SwordAlone.Attitude;

/**
 * A blade of SlashBlade in its scabbard in nobody's hand: flat on the ground, or turning over in the air. That mod shows its blades
 * sheathed only on a body, so this has it draw the same parts here, out of its own model and as large as its blades on the ground.
 */
final class SheathedSlashBlade {
    private static final String PACKAGE = "mods.flammpfeil.slashblade.";
    /** As it lays its scabbards on the ground. */
    private static final float BLOCKS_OF_A_UNIT = 0.00625F;
    private static final float LIES_ABOVE_THE_GROUND_BLOCKS = 0.025F;
    /** Along x, in units of the model: between the end of the scabbard and that of the grip. */
    private static final float MIDDLE_UNITS = -127;
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Null until the first one is to be drawn, and for good when that mod is not as we know it. */
    @Nullable
    private static SheathedSlashBlade known;
    private static boolean isStrange;

    private final MethodHandle stateOf;
    private final MethodHandle isBroken;
    private final MethodHandle modelOf;
    private final MethodHandle textureOf;
    private final ResourceLocation usualModel;
    private final ResourceLocation usualTexture;
    private final Object models;
    private final MethodHandle shapeOf;
    private final MethodHandle drawPart;
    private final MethodHandle drawGlow;

    private SheathedSlashBlade() throws ReflectiveOperationException {
        ClassLoader loader = SheathedSlashBlade.class.getClassLoader();
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        stateOf = lookup.unreflect(Class.forName(PACKAGE + "capability.slashblade.BladeStateAccess", false, loader)
                .getMethod("of", ItemStack.class));
        Class<?> state = Class.forName(PACKAGE + "capability.slashblade.ISlashBladeState", false, loader);
        isBroken = lookup.unreflect(state.getMethod("isBroken"));
        modelOf = lookup.unreflect(state.getMethod("getModel"));
        textureOf = lookup.unreflect(state.getMethod("getTexture"));
        Class<?> usual = Class.forName(PACKAGE + "init.DefaultResources", true, loader);
        usualModel = (ResourceLocation) usual.getField("resourceDefaultModel").get(null);
        usualTexture = (ResourceLocation) usual.getField("resourceDefaultTexture").get(null);
        Class<?> manager = Class.forName(PACKAGE + "client.renderer.model.BladeModelManager", true, loader);
        models = manager.getMethod("getInstance").invoke(null);
        shapeOf = lookup.unreflect(manager.getMethod("getModel", ResourceLocation.class));
        Class<?> shape = Class.forName(PACKAGE + "client.renderer.model.obj.WavefrontObject", false, loader);
        Class<?> drawing = Class.forName(PACKAGE + "client.renderer.util.BladeRenderState", true, loader);
        Class<?>[] asked = {ItemStack.class, shape, String.class, ResourceLocation.class, PoseStack.class, MultiBufferSource.class, int.class};
        drawPart = lookup.unreflect(drawing.getMethod("renderOverrided", asked));
        drawGlow = lookup.unreflect(drawing.getMethod("renderOverridedLuminous", asked));
    }

    /**
     * @param middleBlocks how high its middle is above the zero of {@code pose} while it is in the air
     * @return false when SlashBlade is not the one we know: then it has to be shown in another way, and the log has said so once
     */
    static boolean draw(ItemStack stack, Attitude attitude, float middleBlocks, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0, Mth.lerp(attitude.settled(), middleBlocks, LIES_ABOVE_THE_GROUND_BLOCKS), 0);
        pose.mulPose(Axis.YP.rotationDegrees(-attitude.yawDegrees()));
        pose.mulPose(Axis.XP.rotationDegrees(attitude.turnDegrees()));
        // All their blades lie along x with the point at the lower end; flat, that end goes where the sword points.
        pose.mulPose(Axis.YP.rotationDegrees(90));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.scale(BLOCKS_OF_A_UNIT, BLOCKS_OF_A_UNIT, BLOCKS_OF_A_UNIT);
        pose.translate(-MIDDLE_UNITS, 0, 0);
        boolean isDrawn = parts(stack, true, pose, buffers, light);
        pose.popPose();
        return isDrawn;
    }

    /**
     * Its blade, and the scabbard if asked for, in the space of its own model.
     *
     * @return false when SlashBlade is not the one we know; the log has said so once
     */
    static boolean parts(ItemStack stack, boolean withScabbard, PoseStack pose, MultiBufferSource buffers, int light) {
        if (known == null && !isStrange) {
            find();
        }
        if (known == null) {
            return false;
        }
        try {
            known.draw(stack, withScabbard, pose, buffers, light);
            return true;
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable unknown) {
            known = null;
            isStrange = true;
            LOGGER.error("SlashBlade draws its blades in a way Anubis does not know; sheathed ones on the ground look as drawn from now on, "
                    + "those of creatures as sheathed", unknown);
            return false;
        }
    }

    private static void find() {
        try {
            known = new SheathedSlashBlade();
        } catch (ReflectiveOperationException | LinkageError unknown) {
            isStrange = true;
            LOGGER.warn("This SlashBlade is not the one Anubis knows; its sheathed blades on the ground look as drawn, those of creatures as sheathed", unknown);
        }
    }

    /** The same as at the waist: in one place, blade and scabbard are one in the other. */
    private void draw(ItemStack stack, boolean withScabbard, PoseStack pose, MultiBufferSource buffers, int light) throws Throwable {
        Object state = ((Optional<?>) stateOf.invoke(stack)).orElseThrow();
        Object model = ((Optional<?>) modelOf.invoke(state)).orElse(null);
        Object texture = ((Optional<?>) textureOf.invoke(state)).orElse(null);
        ResourceLocation skin = texture == null ? usualTexture : (ResourceLocation) texture;
        Object shape = shapeOf.invoke(models, model == null ? usualModel : (ResourceLocation) model);
        String blade = (boolean) isBroken.invoke(state) ? "blade_damaged" : "blade";
        for (String part : withScabbard ? new String[] {blade, "sheath"} : new String[] {blade}) {
            drawPart.invoke(stack, shape, part, skin, pose, buffers, light);
            drawGlow.invoke(stack, shape, part + "_luminous", skin, pose, buffers, light);
        }
    }
}
