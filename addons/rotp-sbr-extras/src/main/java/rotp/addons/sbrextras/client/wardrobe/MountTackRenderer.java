package rotp.addons.sbrextras.client.wardrobe;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.CamelModel;
import net.minecraft.client.model.HorseModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.client.mount.MountRenderEvent;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountSync;
import rotp.addons.sbrextras.mount.MountWardrobe;
import rotp.addons.sbrextras.wardrobe.MountCoats;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.clothes.client.layer.ClothesModelLoader;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class MountTackRenderer {
    private static final ResourceLocation HORSE_COAT = ExtrasAddon.id("textures/clothes/horse/valkyrie_coat.png");
    private static final ResourceLocation CAMEL_COAT = ExtrasAddon.id("textures/clothes/camel/urmds_camel_coat.png");
    private static final ResourceLocation PIG_TACK = ExtrasAddon.id("pig/valkyrie");
    private static final ResourceLocation PIG_TEXTURE = ExtrasAddon.id("textures/clothes/pig/valkyrie.png");
    private static final String[] LEGS = {"left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg"};

    private MountTackRenderer() {}

    /** The base texture and horse markings both follow the server-resolved look. */
    @Nullable
    public static ResourceLocation coat(LivingEntity mount) {
        ResourceLocation look = MountCoats.look(mount);
        if (mount instanceof Horse && StorySets.VALKYRIE.equals(look)) {
            return HORSE_COAT;
        }
        if (mount instanceof Camel && StorySets.CAMEL.equals(look)) {
            return CAMEL_COAT;
        }
        return null;
    }

    @SubscribeEvent
    public static void render(MountRenderEvent event) {
        if (event.mount.isInvisible()) {
            return;
        }
        ModelPart root;
        if (event.model instanceof CamelModel<?> camel) {
            root = camel.root();
        } else if (event.model instanceof MountModelRoot model) {
            root = model.rotp_sbr_extras$mountRoot();
        } else {
            return;
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(event.mount, 0.0F);
        renderSlot(event, root, MountSlot.HEAD, overlay);
        renderSlot(event, root, MountSlot.CHEST, overlay);
        renderSlot(event, root, MountSlot.LEGS, overlay);
    }

    private static void renderSlot(MountRenderEvent event, ModelPart root, MountSlot slot, int overlay) {
        ItemStack stack = MountSync.visible(event.mount, slot);
        if (!MountWardrobe.accepts(event.mount, slot, stack)) {
            return;
        }
        var data = stack.get(ModItemDataComponents.CLOTHES_PIECE);
        if (data == null || data.getPiece() == null) {
            return;
        }
        // Valkyrie fits both equines. The same pieces use a smaller mesh on pigs.
        boolean pig = event.mount instanceof Pig && data.getClothesSet().is(StorySets.VALKYRIE);
        ResourceLocation asset = pig ? PIG_TACK : data.getPiece().modelId.location();
        ResourceLocation texture = pig ? PIG_TEXTURE : data.getPiece().textureActualPath;
        var entry = ClothesModelLoader.getInstance().getClothesModelEntry(asset);
        if (entry == null || !(entry.getModel() instanceof Model_1_21_2plus model)) {
            return;
        }
        ModelPart tack = model.jojo_ripples$root();
        VertexConsumer buffer = event.buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        boolean equine = event.model instanceof HorseModel<?>;
        boolean camel = event.model instanceof CamelModel<?>;
        event.pose.pushPose();
        try {
            if (event.model.young) {
                poseYoung(event.pose, slot, equine, camel);
            }
            ModelPart parent = root;
            if (camel) {
                if (!root.visible) {
                    return;
                }
                root.translateAndRotate(event.pose);
                if (slot == MountSlot.HEAD) {
                    parent = root.getChild("body");
                    if (!parent.visible) {
                        return;
                    }
                    parent.translateAndRotate(event.pose);
                }
            }
            switch (slot) {
                case HEAD -> renderPart(event, parent, tack, equine ? "head_parts" : "head", buffer, overlay);
                case CHEST -> renderPart(event, parent, tack, "body", buffer, overlay);
                case LEGS -> {
                    for (String leg : LEGS) {
                        renderPart(event, parent, tack, leg, buffer, overlay);
                    }
                }
                case PLATE -> { }
            }
        } finally {
            event.pose.popPose();
        }
    }

    /** CamelModel scales its whole root. AgeableListModel scales head and body separately. */
    private static void poseYoung(PoseStack pose, MountSlot slot, boolean equine, boolean camel) {
        if (camel) {
            pose.scale(0.45F, 0.45F, 0.45F);
            pose.translate(0.0F, 29.35F / 16.0F, 0.0F);
        } else if (slot != MountSlot.HEAD) {
            pose.scale(0.5F, 0.5F, 0.5F);
            pose.translate(0.0F, (equine ? 20.0F : 24.0F) / 16.0F, 0.0F);
        } else if (equine) {
            float scale = 1.5F / 2.7272F;
            pose.scale(scale, scale, scale);
            pose.translate(0.0F, 16.2F / 16.0F, 1.36F / 16.0F);
        } else {
            pose.translate(0.0F, 4.0F / 16.0F, 4.0F / 16.0F);
        }
    }

    private static void renderPart(MountRenderEvent event, ModelPart parent, ModelPart tack, String name,
            VertexConsumer buffer, int overlay) {
        boolean foalLeg = event.model.young && event.model instanceof HorseModel<?> && name.endsWith("_leg");
        ModelPart anchor = parent.children.get(foalLeg ? name.replace("_leg", "_baby_leg") : name);
        ModelPart part = tack.children.get(name);
        if (anchor == null || !anchor.visible || part == null) {
            return;
        }
        event.pose.pushPose();
        try {
            anchor.translateAndRotate(event.pose);
            if (foalLeg) {
                // HorseModel inflates the 11-pixel leg by 5.5 at each end about its center.
                event.pose.translate(0.0F, -(5.5F - 1.01F) / 16.0F, 0.0F);
                event.pose.scale(1.0F, 2.0F, 1.0F);
            }
            // Zero-pivot Gecko bones are baked 24 pixels below their local origin.
            event.pose.translate(0.0F, -24.0F / 16.0F, 0.0F);
            part.render(event.pose, buffer, event.light, overlay);
        } finally {
            event.pose.popPose();
        }
    }
}
