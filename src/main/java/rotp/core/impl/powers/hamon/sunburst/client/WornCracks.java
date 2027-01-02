package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.api.client.render.SkinOverlays;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.sunburst.client.CrackSheets.Pair;

import net.minecraft.Util;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.ClientHooks;

/**
 * Armour and clothes crack with the body in them. Called by what draws them, right after each piece, while its model still has
 * the pose and the parts it was drawn with. A piece whose model has no boxes of the game's kind stays whole.
 */
public final class WornCracks {
	private WornCracks() {}

	/**
	 * After a piece of armour.
	 *
	 * @param stack  what was drawn, which need not be what the wearer has on
	 * @param armour the game's own model for the slot
	 */
	public static void onArmour(LivingEntity wearer, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> armour, PoseStack poseStack,
			MultiBufferSource buffers, int light) {
		CrackSheets sheets = sheets(wearer);
		if (sheets == null) {
			return;
		}
		if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot
				|| !(ClientHooks.getArmorModel(wearer, stack, slot, armour) instanceof HumanoidModel<?> model)) {
			return;
		}
		List<ResourceLocation> textures = new ArrayList<>();
		for (ArmorMaterial.Layer layer : armor.getMaterial().value().layers()) {
			textures.add(ClientHooks.getArmorTexture(wearer, stack, layer, slot == EquipmentSlot.LEGS, slot));
		}
		Pair pictures = sheets.worn(model, textures);
		if (pictures != null) {
			model.renderToBuffer(poseStack, buffers.getBuffer(OnArmour.DARK.apply(pictures.dark)), light, OverlayTexture.NO_OVERLAY);
			model.renderToBuffer(poseStack, buffers.getBuffer(OnArmour.LIGHT.apply(pictures.light)), LightTexture.FULL_BRIGHT,
					OverlayTexture.NO_OVERLAY);
		}
	}

	/** After a piece of clothes. */
	public static void onClothes(@Nullable LivingEntity wearer, HumanoidModel<?> clothes, ResourceLocation texture, PoseStack poseStack,
			MultiBufferSource buffers, int light) {
		CrackSheets sheets = sheets(wearer);
		Pair pictures = sheets != null ? sheets.worn(clothes, List.of(texture)) : null;
		if (pictures != null) {
			clothes.renderToBuffer(poseStack, buffers.getBuffer(SkinOverlays.translucent(pictures.dark)), light, OverlayTexture.NO_OVERLAY);
			clothes.renderToBuffer(poseStack, buffers.getBuffer(SkinOverlays.glow(pictures.light)), LightTexture.FULL_BRIGHT,
					OverlayTexture.NO_OVERLAY);
		}
	}

	/** After the sleeve of the wearer's own first-person arm: {@code sleeves} are the parts of the clothes drawn there. */
	public static void onSleeve(LivingEntity wearer, HumanoidModel<?> clothes, ResourceLocation texture, PoseStack poseStack,
			MultiBufferSource buffers, int light, ModelPart... sleeves) {
		CrackSheets sheets = sheets(wearer);
		Pair pictures = sheets != null ? sheets.worn(clothes, List.of(texture)) : null;
		if (pictures == null) {
			return;
		}
		for (ModelPart sleeve : sleeves) {
			sleeve.render(poseStack, buffers.getBuffer(SkinOverlays.translucent(pictures.dark)), light, OverlayTexture.NO_OVERLAY);
			sleeve.render(poseStack, buffers.getBuffer(SkinOverlays.glow(pictures.light)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
		}
	}

	@Nullable
	private static CrackSheets sheets(@Nullable LivingEntity wearer) {
		SunburstVisual visual = wearer != null ? SunburstVisual.of(wearer) : null;
		return visual != null && visual.isCracked() ? visual.sheets() : null;
	}

	/** As the types of {@link SkinOverlays}, but before armour, which the game draws nearer than it is. */
	private static final class OnArmour extends RenderType {
		private static final RenderStateShard.LayeringStateShard BEFORE_ARMOUR =
				new RenderStateShard.LayeringStateShard(JojoMod.MOD_ID + ":before_armour", () -> {
					VIEW_OFFSET_Z_LAYERING.setupRenderState();
					RenderSystem.polygonOffset(0.0F, -4.0F);
					RenderSystem.enablePolygonOffset();
				}, () -> {
					RenderSystem.polygonOffset(0.0F, 0.0F);
					RenderSystem.disablePolygonOffset();
					VIEW_OFFSET_Z_LAYERING.clearRenderState();
				});
		private static final Function<ResourceLocation, RenderType> DARK = Util.memoize(texture -> create(
				JojoMod.MOD_ID + ":armour_cracks", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true,
				CompositeState.builder()
						.setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
						.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
						.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
						.setCullState(NO_CULL)
						.setLightmapState(LIGHTMAP)
						.setOverlayState(OVERLAY)
						.setLayeringState(BEFORE_ARMOUR)
						.createCompositeState(true)));
		private static final Function<ResourceLocation, RenderType> LIGHT = Util.memoize(texture -> create(
				"eyes", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
				CompositeState.builder()
						.setShaderState(RENDERTYPE_EYES_SHADER)
						.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
						.setTransparencyState(ADDITIVE_TRANSPARENCY)
						.setWriteMaskState(COLOR_WRITE)
						.setLayeringState(BEFORE_ARMOUR)
						.createCompositeState(false)));

		private OnArmour(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling,
				boolean sortOnUpload, Runnable setupState, Runnable clearState) {
			super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
		}
	}
}
