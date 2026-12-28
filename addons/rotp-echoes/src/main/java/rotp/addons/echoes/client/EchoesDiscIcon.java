package rotp.addons.echoes.client;

import java.io.Reader;

import javax.annotation.Nullable;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.slf4j.Logger;
import rotp.addons.echoes.RotpEchoes;
import rotp.addons.echoes.init.EchoesDataComponents;
import rotp.addons.echoes.state.EchoesForms;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.ModelFormat;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * R775: the single Echoes disc shows the EchoesTeam's own Echoes icon (their 1.21.1 tab icon: the mask, the arrow, the
 * beetle and the four ACTs) where a disc shows its Stand's icon, in place of ACT1's flat icon.
 */
public final class EchoesDiscIcon {
    static final ResourceLocation MODEL = RotpEchoes.id("geo/echoes_tab_icon.geo.json");
    static final ResourceLocation TEXTURE = RotpEchoes.id("textures/item/echoes_tab_icon.png");
    /** The square the core's disc gives its Stand icon (StandDiscRenderer: x 1 to 7, y 5 to 11, on the plane z 8). */
    static final float ICON_MIN_X = 1, ICON_MAX_X = 7, ICON_MIN_Y = 5, ICON_MAX_Y = 11, ICON_Z = 8;

    private static final Logger LOGGER = LogUtils.getLogger();
    @Nullable private static Fitted fitted;
    private static boolean loaded;

    private EchoesDiscIcon() {}

    /** The baked icon, the center of its upright bounds and their wider side in the view, in blocks. */
    record Fitted(ModelPart model, Vector3f center, float size) {}

    /** Whether this disc is the single Echoes disc, which carries the ACT its owner reached. */
    public static boolean shows(ItemStack disc, StandInstance stand) {
        return disc.has(EchoesDataComponents.REACHED_ACT.get()) && EchoesForms.actOf(stand.getStandType()) >= 0;
    }

    /** Draws the icon in place of the core's flat one. False leaves the disc to the core. */
    public static boolean render(PoseStack poseStack, StandInstance stand, ItemStack disc, MultiBufferSource buffer,
            int light, int overlay, int color) {
        if (!shows(disc, stand)) return false;
        Fitted icon = fitted();
        if (icon == null) return false;
        poseStack.pushPose();
        try {
            float scale = Math.min(ICON_MAX_X - ICON_MIN_X, ICON_MAX_Y - ICON_MIN_Y) / 16 / icon.size();
            poseStack.translate((ICON_MIN_X + ICON_MAX_X) / 32, (ICON_MIN_Y + ICON_MAX_Y) / 32, ICON_Z / 16);
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-icon.center().x(), -icon.center().y(), -icon.center().z());
            upright(poseStack);
            var vertices = ItemRenderer.getFoilBufferDirect(buffer, RenderType.entityTranslucent(TEXTURE), false,
                    disc.hasFoil());
            icon.model().render(poseStack, vertices, light, overlay, color);
        }
        finally {
            poseStack.popPose();
        }
        return true;
    }

    /**
     * The geo model is built Y-down like an entity model, its front toward -Z. Their tab icon is drawn upright and turned
     * to face the viewer (EchoesTabIconRenderer's half turn): both together are a half turn about X.
     */
    static void upright(PoseStack poseStack) {
        poseStack.mulPose(Axis.XP.rotationDegrees(180));
    }

    public static void onReload(ResourceManager resources) {
        fitted = null;
        loaded = false;
    }

    @Nullable
    private static Fitted fitted() {
        if (!loaded) {
            loaded = true;
            fitted = load(Minecraft.getInstance().getResourceManager());
        }
        return fitted;
    }

    @Nullable
    static Fitted load(ResourceManager resources) {
        Resource resource = resources.getResource(MODEL).orElse(null);
        if (resource == null) return null;
        try (Reader reader = resource.openAsReader()) {
            ModelPart model = ParseModEntityModel.parse(JsonParser.parseReader(reader), ModelFormat.GECKO).bakeRoot();
            return fit(model);
        }
        catch (Exception e) {
            LOGGER.warn("The Echoes disc icon {} could not be read; the disc keeps ACT1's icon", MODEL, e);
            return null;
        }
    }

    /** The model's bounds as it is drawn (upright, in model units); null for a model with no cubes. */
    @Nullable
    static Fitted fit(ModelPart model) {
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        PoseStack poses = new PoseStack();
        upright(poses);
        model.visit(poses, (pose, path, index, cube) -> {
            for (int corner = 0; corner < 8; corner++) {
                    // A cube is in pixels and visit's poses in blocks, as ModelPart.render draws them.
                Vector3f point = pose.pose().transformPosition(
                        ((corner & 1) == 0 ? cube.minX : cube.maxX) / 16,
                        ((corner & 2) == 0 ? cube.minY : cube.maxY) / 16,
                        ((corner & 4) == 0 ? cube.minZ : cube.maxZ) / 16, new Vector3f());
                float[] at = {point.x(), point.y(), point.z()};
                for (int axis = 0; axis < 3; axis++) {
                    min[axis] = Math.min(min[axis], at[axis]);
                    max[axis] = Math.max(max[axis], at[axis]);
                }
            }
        });
        if (min[0] > max[0]) return null;
        Vector3f center = new Vector3f((min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2);
        float size = Math.max(max[0] - min[0], max[1] - min[1]);
        return size > 0 ? new Fitted(model, center, size) : null;
    }
}
