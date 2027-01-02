package rotp.addons.twoh.client.selfoverwrite;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows.Show;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteKind;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteMoment;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteRun;
import rotp.core.api.client.render.BodyPartLayers;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.mechanics.clothes.ClothesArmorPriority;

/**
 * The user's own hand coming to their chest before their eyes: their skin, sleeve, armour and clothes on an arm of its own,
 * with the light on its palm. Minecraft's hand on that side sinks as if it were put away, and comes back at the end.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class SelfOverwriteHand {
    /** Minecraft's hand has sunk by then, and is let up again this long before the end. */
    private static final float SUNK_TICK = 1.0F;
    private static final int RISES_TICKS = 2;
    /** The block light the palm throws on its own arm at full strength. */
    private static final float PALM_BLOCK_LIGHT = 13.0F;
    /** Where Minecraft's own first-person arm hangs in its model, for what draws an arm in its place. */
    private static final float ARM_X_BLOCKS = 5.0F / 16.0F;
    private static final float ARM_Y_BLOCKS = 2.0F / 16.0F;
    private static final float ARM_Z_ROT = 0.1F;

    private record Arms(ModelPart right, ModelPart rightSleeve, ModelPart left, ModelPart leftSleeve,
                        HumanoidModel<LivingEntity> armour) {
        static Arms bake(EntityModelSet models, boolean slim) {
            ModelPart body = models.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
            return new Arms(atOrigin(body, "right_arm"), atOrigin(body, "right_sleeve"), atOrigin(body, "left_arm"),
                    atOrigin(body, "left_sleeve"), new HumanoidArmorModel<>(models.bakeLayer(
                            slim ? ModelLayers.PLAYER_SLIM_OUTER_ARMOR : ModelLayers.PLAYER_OUTER_ARMOR)));
        }

        private static ModelPart atOrigin(ModelPart body, String name) {
            ModelPart part = body.getChild(name);
            part.loadPose(PartPose.ZERO);
            return part;
        }
    }

    private static Arms wide;
    private static Arms slim;
    private static double handFovDegrees = SelfOverwriteHandView.HAND_FOV_DEGREES;

    private SelfOverwriteHand() {}

    @SubscribeEvent
    public static void bake(EntityRenderersEvent.AddLayers event) {
        wide = Arms.bake(event.getEntityModels(), false);
        slim = Arms.bake(event.getEntityModels(), true);
    }

    /** Minecraft draws the hands with a field of view of their own: 70, less under water. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fieldOfView(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) {
            handFovDegrees = event.getFOV();
        }
    }

    /** The tangent of half the hands' field of view, as of the last frame. */
    static double halfFovTangent() {
        return Math.tan(Math.toRadians(handFovDegrees / 2.0));
    }

    /** The hands trail a little behind the view as it turns, as ItemInHandRenderer has it. */
    static Matrix4f sway(LocalPlayer player, float partialTick) {
        float x = player.getViewXRot(partialTick) - Mth.lerp(partialTick, player.xBobO, player.xBob);
        float y = player.getViewYRot(partialTick) - Mth.lerp(partialTick, player.yBobO, player.yBob);
        return new Matrix4f().rotateX(x * 0.1F * Mth.DEG_TO_RAD).rotateY(y * 0.1F * Mth.DEG_TO_RAD);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Show show = shown(player);
        if (show == null || mc.isPaused() || !holdsDown(show)) {
            return;
        }
        ItemInHandRenderer hands = mc.gameRenderer.itemInHandRenderer;
        InteractionHand hand = hand(player, show.run());
        hands.itemUsed(hand);
        if (hand == InteractionHand.OFF_HAND && player.getOffhandItem().isEmpty()
                && player.getMainHandItem().getItem() instanceof MapItem) {
            // a map before an empty off hand is held with both arms
            hands.itemUsed(InteractionHand.MAIN_HAND);
        }
    }

    /**
     * Last of all: a hand that something else hides (an arm that is missing) stays hidden. The first hand of the frame brings
     * ours along, since Minecraft leaves a hand out while a bow is drawn; a shader pack draws the hands twice.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void hand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Show show = shown(player);
        if (show == null || mc.getCameraEntity() != player || player.isScoping()) {
            return;
        }
        boolean ours = event.getHand() == hand(player, show.run());
        if (ours) {
            show.handHidden = event.isCanceled();
        }
        if (!show.handDrawn && !show.handHidden) {
            show.handDrawn = true;
            draw(event, player, show);
        }
        if (ours && show.moment().ticks() >= SUNK_TICK && holdsDown(show)) {
            event.setCanceled(true);
        }
    }

    private static Show shown(LocalPlayer player) {
        Show show = SelfOverwriteShows.of(player);
        return show != null && show.run().kind() == SelfOverwriteKind.CHEST && !show.busy() && show.moment().ticks() >= 0.0F
                && show.moment().ticks() < show.run().act().lengthTicks() && SelfOverwriteScene.seesThemself(player) ? show : null;
    }

    private static boolean holdsDown(Show show) {
        return show.run().brokenOff() || show.moment().ticks() < show.run().act().lengthTicks() - RISES_TICKS;
    }

    private static InteractionHand hand(LocalPlayer player, SelfOverwriteRun run) {
        return run.rightHand() == (player.getMainArm() == HumanoidArm.RIGHT) ? InteractionHand.MAIN_HAND
                : InteractionHand.OFF_HAND;
    }

    private static void draw(RenderHandEvent event, LocalPlayer player, Show show) {
        SelfOverwriteRun run = show.run();
        SelfOverwriteMoment moment = show.moment();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        Matrix4f arm = SelfOverwriteHandView.arm(run.act(), run.rightHand(), moment.clipTicks(), show.hand());
        if (!player.isInvisible()) {
            stack.pushPose();
            stack.mulPose(arm);
            drawArm(stack, buffers, lit(event.getPackedLight(), moment.light()), player,
                    run.rightHand() ? HumanoidArm.RIGHT : HumanoidArm.LEFT, ClientUtil.partialTick(player));
            stack.popPose();
        }
        new PalmLight(buffers.getBuffer(RenderType.entityTranslucent(FxDraw.SOLID)), stack.last().pose(), RealFx.underPack())
                .draw(arm, run.rightHand(), moment);
    }

    private static int lit(int packedLight, float light) {
        int block = Math.max(LightTexture.block(packedLight), Math.round(PALM_BLOCK_LIGHT * Mth.sqrt(light)));
        return LightTexture.pack(block, LightTexture.sky(packedLight));
    }

    /** {@code stack} is the arm's space: the shoulder is its origin. */
    private static void drawArm(PoseStack stack, MultiBufferSource buffers, int light, LocalPlayer player, HumanoidArm side,
                                float partialTick) {
        if (drawnInItsPlace(stack, buffers, light, player, side)) {
            return;
        }
        boolean right = side == HumanoidArm.RIGHT;
        Arms arms = player.getSkin().model() == PlayerSkin.Model.SLIM ? slim : wide;
        ResourceLocation skin = player.getSkin().texture();
        (right ? arms.right() : arms.left()).render(stack, buffers.getBuffer(RenderType.entitySolid(skin)), light,
                OverlayTexture.NO_OVERLAY);
        BodyPartLayers.Part part = BodyPartLayers.Part.arm(side);
        if (BodyPartLayers.showsOuterLayer(player, part, true)) {
            (right ? arms.rightSleeve() : arms.leftSleeve()).render(stack,
                    buffers.getBuffer(RenderType.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY);
        }
        drawArmour(stack, buffers, light, player, right, arms.armour());
        BodyPartLayers.render(player, part, stack, buffers, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, partialTick, true);
    }

    /** A disguise or another look of the arm, drawn by whoever has it where Minecraft's own arm would be: laid on ours. */
    private static boolean drawnInItsPlace(PoseStack stack, MultiBufferSource buffers, int light, LocalPlayer player,
                                           HumanoidArm side) {
        float s = side == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        stack.pushPose();
        stack.mulPose(Axis.ZP.rotation(-s * ARM_Z_ROT));
        stack.translate(s * ARM_X_BLOCKS, -ARM_Y_BLOCKS, 0.0F);
        boolean drawn = ClientHooks.renderSpecificFirstPersonArm(stack, buffers, light, player, side);
        stack.popPose();
        return drawn;
    }

    /** The chest piece's arm, which Minecraft leaves out in first person; as HumanoidArmorLayer paints it. */
    private static void drawArmour(PoseStack stack, MultiBufferSource buffers, int light, LocalPlayer player, boolean right,
                                   HumanoidModel<LivingEntity> plain) {
        ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!(worn.getItem() instanceof ArmorItem item) || item.getEquipmentSlot() != EquipmentSlot.CHEST
                || !ClothesArmorPriority.current().showsArmor(ClothesLookPolicies.shownOwner(player), EquipmentSlot.CHEST)
                || !(ClientHooks.getArmorModel(player, worn, EquipmentSlot.CHEST, plain) instanceof HumanoidModel<?> model)) {
            return;
        }
        ModelPart arm = right ? model.rightArm : model.leftArm;
        PartPose pose = arm.storePose();
        boolean visible = arm.visible;
        arm.loadPose(PartPose.ZERO);
        arm.visible = true;
        paintArmour(arm, stack, buffers, light, player, worn, item);
        arm.visible = visible;
        arm.loadPose(pose);
    }

    private static void paintArmour(ModelPart arm, PoseStack stack, MultiBufferSource buffers, int light, LocalPlayer player,
                                    ItemStack worn, ArmorItem item) {
        IClientItemExtensions look = IClientItemExtensions.of(worn);
        int dye = look.getDefaultDyeColor(worn);
        int index = 0;
        for (ArmorMaterial.Layer layer : item.getMaterial().value().layers()) {
            int tint = look.getArmorLayerTintColor(worn, player, layer, index++, dye);
            if (tint != 0) {
                ResourceLocation texture = ClientHooks.getArmorTexture(player, worn, layer, false, EquipmentSlot.CHEST);
                arm.render(stack, buffers.getBuffer(RenderType.armorCutoutNoCull(texture)), light, OverlayTexture.NO_OVERLAY, tint);
            }
        }
        ArmorTrim trim = worn.get(DataComponents.TRIM);
        if (trim != null) {
            VertexConsumer pattern = Minecraft.getInstance().getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET)
                    .getSprite(trim.outerTexture(item.getMaterial()))
                    .wrap(buffers.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal())));
            arm.render(stack, pattern, light, OverlayTexture.NO_OVERLAY);
        }
        if (worn.hasFoil()) {
            arm.render(stack, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY);
        }
    }

    /**
     * The light on the palm, in squares. {@code view} maps view space to what the pass draws; a shader pack has no
     * translucent hands to speak of and blooms on its own, so there only the bright middle is drawn, and solid.
     */
    private record PalmLight(VertexConsumer out, Matrix4f view, boolean solid) {
        private static final float SOLID_FROM = 0.5F;

        void draw(Matrix4f arm, boolean rightHand, SelfOverwriteMoment moment) {
            float face = (rightHand ? 1.0F : -1.0F) * SelfOverwriteHandView.PALM_FACE_PX / 16.0F;
            float half = SelfOverwriteHandView.CELL_PX / 2.0F;
            SelfOverwriteHandView.cells(moment.light(), moment.flare(), moment.ticks(), (y, z, value) -> {
                if (!solid || value >= SOLID_FROM) {
                    int colour = FxDraw.argb(SelfOverwriteHandView.cellColour(value),
                            solid ? 1.0F : SelfOverwriteHandView.cellAlpha(value));
                    quad(arm.transformPosition(new Vector3f(face, (y - half) / 16.0F, (z - half) / 16.0F)),
                            arm.transformPosition(new Vector3f(face, (y - half) / 16.0F, (z + half) / 16.0F)),
                            arm.transformPosition(new Vector3f(face, (y + half) / 16.0F, (z + half) / 16.0F)),
                            arm.transformPosition(new Vector3f(face, (y + half) / 16.0F, (z - half) / 16.0F)), colour);
                }
            });
        }

        private void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int argb) {
            corner(a, 0.0F, 0.0F, argb);
            corner(b, 0.0F, 1.0F, argb);
            corner(c, 1.0F, 1.0F, argb);
            corner(d, 1.0F, 0.0F, argb);
        }

        private void corner(Vector3f at, float u, float v, int argb) {
            // the normal straight up in the world, so that the entity shader leaves the light at full brightness
            out.addVertex(view, at.x, at.y, at.z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        }
    }
}
