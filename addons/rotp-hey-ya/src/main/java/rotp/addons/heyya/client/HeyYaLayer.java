package rotp.addons.heyya.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.heyya.HeyYaMod;
import rotp.addons.heyya.HeyYaState;
import rotp.core.api.client.render.BodyJoints;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityrender.HiddenModelPartsUtil;
import rotp.core.client.entityrender.entities.SimpleEntityModel;
import rotp.core.client.entityrender.stand.StandOpacityPolicy;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.StandPower;

/** A shoulder attachment in the player's body frame. No separate Stand entity is drawn. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class HeyYaLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation MODEL = HeyYaMod.id("hey_ya");
    private static final ResourceLocation TEXTURE = HeyYaMod.id("textures/entity/hey_ya.png");
    private static final ActionAnimIdentifier IDLE = ActionAnimIdentifier.getOrCreate("idle", true);
    private static final ActionAnimIdentifier SUMMON = ActionAnimIdentifier.getOrCreate("summon1", false);
    private static final ActionAnimIdentifier CHEER = ActionAnimIdentifier.getOrCreate("laugh", false);
    private static final ActionAnimIdentifier POINT = ActionAnimIdentifier.getOrCreate("point", false);
    private static final ActionAnimIdentifier LUCK = ActionAnimIdentifier.getOrCreate("luck_trigger", false);
    private static final float FADE_IN = 6.0F;
    private static final float FADE_OUT = 5.0F;

    private HeyYaLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new HeyYaLayer(renderer));
            }
        }
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, AbstractClientPlayer user,
            float limbSwing, float limbSwingAmount, float partialTick, float age, float netHeadYaw, float headPitch) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientGlobals.canSeeStands || mc.level != user.level() || user.isInvisible() || user.isSpectator()
                || !getParentModel().body.visible) {
            return;
        }
        if (user == mc.player && mc.getCameraEntity() == user && mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        var state = HeyYaState.view(user);
        long now = user.level().getGameTime();
        long summon = state.summonedAt();
        float fade = presence(state.active(), summon, state.recalledAt(), now, partialTick);
        if (fade <= 0) {
            return;
        }
        float alpha = StandOpacityPolicy.apply(fade, user);
        StandSkinsLoader loader = StandSkinsLoader.getInstance();
        if (alpha <= 0 || loader == null) {
            return;
        }
        StandSkin skin = loader.getSkin(StandPower.get(user));
        if (skin == null || !MODEL.equals(skin.standTypeId)) {
            skin = loader.getDefaultSkin(MODEL);
        }
        if (skin == null) {
            return;
        }
        SimpleEntityModel<AbstractClientPlayer> model = skin.getModel(MODEL, HeyYaLayer::bake);
        if (model == null) {
            return;
        }

        // A skin caches its baked model across players. Reset every joint and all clip-only parts before reuse.
        ((Model_1_21_2plus) model).jojo_ripples$allParts().forEach(ModelPart::resetPose);
        HiddenModelPartsUtil.reset(model);
        var look = AnimMolangVariables.set(Mth.clamp(headPitch, -22, 22), Mth.clamp(netHeadYaw, -35, 35), 0);
        play(model, skin, IDLE, look, Math.floorMod(now - summon, 80L) + partialTick);
        play(model, skin, SUMMON, look, elapsed(now, partialTick, summon, summon));
        long cheer = Math.max(state.cheerAt(), state.detourUntil() - 200);
        play(model, skin, CHEER, look, elapsed(now, partialTick, summon, cheer));
        play(model, skin, POINT, look, elapsed(now, partialTick, summon, state.pingAt()));
        play(model, skin, LUCK, look, elapsed(now, partialTick, summon, state.luckAt()));

        poses.pushPose();
        try {
            BodyJoints.toChest(getParentModel(), poses);
            getParentModel().body.translateAndRotate(poses);
            // At 0.8 scale the neck is 4.8 units below the baked origin. Keep it just above the shoulder.
            float armor = user.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? 0 : 0.8F;
            float helmet = user.getItemBySlot(EquipmentSlot.HEAD).isEmpty() ? 0 : 0.6F;
            poses.translate((-7.55F - helmet) / 16, (-5.85F - armor) / 16, (4.95F + armor) / 16);
            poses.scale(0.8F, 0.8F, 0.8F);
            var material = material(skin, user, partialTick, fade, alpha);
            int color = Math.round(255 * alpha) << 24 | 0xFFFFFF;
            model.renderToBuffer(poses, buffers.getBuffer(material), light, OverlayTexture.NO_OVERLAY, color);
        }
        finally {
            poses.popPose();
        }
    }

    private static SimpleEntityModel<AbstractClientPlayer> bake(LayerDefinition layer) {
        var model = new SimpleEntityModel<AbstractClientPlayer>(layer.bakeRoot());
        ((Model_1_21_2plus) model).jojo_ripples$initRoot(model.root());
        HiddenModelPartsUtil.initHiddenParts(model);
        return model;
    }

    private static float presence(boolean active, long summon, long recall, long now, float partialTick) {
        if (active) {
            return summon == 0 ? 1 : Mth.clamp((now - summon + partialTick) / FADE_IN, 0, 1);
        }
        if (recall == 0 || recall < summon) {
            return 0;
        }
        float peak = summon == 0 ? 1 : Math.min(1, (recall - summon) / FADE_IN);
        return peak * Mth.clamp(1 - (now - recall + partialTick) / FADE_OUT, 0, 1);
    }

    private static float elapsed(long now, float partialTick, long summon, long start) {
        return start == 0 || start < summon ? -1 : now - start + partialTick;
    }

    private static void play(SimpleEntityModel<?> model, StandSkin skin, ActionAnimIdentifier id,
            AnimMolangVariables look, float ticks) {
        if (ticks < 0) {
            return;
        }
        RotpAnimDefinition clip = skin.getStandAnimation(set -> set.getNamedAnim(id));
        if (clip == null || (id != IDLE && ticks >= clip.lengthInSeconds * 20)) {
            return;
        }
        var frame = clip.calcAnimPose(look, null, clip.getAnimTime(ticks), 1);
        // Only keyed joints replace the idle loop. Ease the last three ticks back into the moving perch.
        if (id != IDLE) {
            frame.blendWeight = Math.min(1, (clip.lengthInSeconds * 20 - ticks) / 3);
            if (id != SUMMON) {
                frame.blendWeight = Math.min(frame.blendWeight, ticks / 2);
            }
        }
        RotpAnimDefinition.animate(model, frame);
    }

    private static RenderType material(StandSkin skin, AbstractClientPlayer user, float partialTick,
            float fade, float alpha) {
        ResourceLocation texture = skin.getTexture(TEXTURE);
        if (alpha >= 1 || ClientRenderCompatibility.isIrisShadowPass()) {
            return RenderType.entityCutoutNoCull(texture);
        }
        if (!skin.usesSurfaceTranslucency() || EntityMaskPostEffect.isCapturePass()) {
            return ModRenderTypes.standTranslucent(texture);
        }
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var delta = user.getPosition(partialTick).add(0, user.getBbHeight() * 0.75, 0).subtract(camera.getPosition());
        var forward = camera.getLookVector();
        double depth = delta.x * forward.x() + delta.y * forward.y() + delta.z * forward.z();
        return ModRenderTypes.standSurfaceDiagnostic(texture, false, depth, user.getId(), fade >= 1);
    }
}
