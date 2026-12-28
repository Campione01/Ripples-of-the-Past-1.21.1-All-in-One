package rotp.addons.twoh.client.overwrite.looks;

import javax.annotation.Nullable;

import org.joml.Quaternionf;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.client.overwrite.ConversionCarrierView;
import rotp.addons.twoh.client.overwrite.body.WalkingBodyRenderer;
import rotp.addons.twoh.client.overwrite.looks.mixin.LookParts;
import rotp.addons.twoh.client.overwrite.looks.mixin.LookTag;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.core.api.entity.PlayerForms;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import virtuoel.pehkui.util.ScaleUtils;

/**
 * Draws a being as what it only looks like. The game's own renderers do that, so that shader packs show it as they show such a
 * creature, such an item or such a block. What is its own stays to be seen: its name, its leash, its hit box.
 */
public final class LookRenderer {
    /** The picture the game is drawing right now. */
    @Nullable private static Entity drawn;
    /** Whom that picture stands for. */
    @Nullable private static LivingEntity drawnFor;

    private LookRenderer() {}

    /**
     * What this being is seen as, or null. A phantom of it has no look, but the number and the name it has in the world. So has its
     * picture, which is seen as what it is, whenever somebody asks: or it would get a picture itself, and that one again.
     */
    @Nullable
    static ConversionResult lookOf(Entity being) {
        if (isPicture(being)) return null;
        ConversionResult own = Looks.of(being);
        return own == null ? LookClient.lookOfOriginal(being) : own;
    }

    /** Whether this being is drawn as its look now. */
    public static boolean replaces(Entity entity) {
        ConversionResult look = entity instanceof LivingEntity ? lookOf(entity) : null;
        return look != null && !entity.isSpectator() && !isElsewhere((LivingEntity) entity)
                && (look.kind() == ConversionResult.Kind.BLOCK ? look.blockState().isPresent()
                        : LookBody.of((LivingEntity) entity, look) != null);
    }

    /** Whether a block, an item or another thing is seen where this being is, and no creature: it is one, or only looks like one. */
    public static boolean isSeenAsThing(Entity being) {
        return replaces(being) ? lookOf(being).kind() != ConversionResult.Kind.CREATURE : WalkingForms.of(being) != null;
    }

    /** What hides the body of a being, or gives it another one for a while, does so whatever the being looks like. */
    private static boolean isElsewhere(LivingEntity being) {
        return being.hasEffect(ModStatusEffects.FULL_INVISIBILITY) || LivingComponentPossession.isPossessingSomeone(being)
                || being instanceof Player player && (ConversionCarrierView.hides(player)
                        || player.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM)
                        || PlayerForms.form(player).filter(form -> !form.source().equals(ConversionMorphs.SOURCE)).isPresent());
    }

    /** A picture has no look and no name of its own. */
    static boolean isPicture(Entity entity) {
        return LookBody.isPicture(entity);
    }

    /** Whom somebody has to see to see this body: a picture is in no team, and has no friends. */
    public static LivingEntity original(LivingEntity body) {
        return body == drawn && drawnFor != null ? drawnFor : body;
    }

    /** Only for a being that {@link #replaces} is true for, as everything that follows. */
    public static boolean isInView(EntityRenderDispatcher dispatcher, LivingEntity being, Frustum frustum, double cameraX, double cameraY,
            double cameraZ) {
        LookBody body = LookBody.of(being, lookOf(being));
        if (body != null) return dispatcher.shouldRender(body.follow(being), frustum, cameraX, cameraY, cameraZ);
        // A bed lies a whole block out of the box of whoever looks like one.
        return being.shouldRender(cameraX, cameraY, cameraZ)
                && frustum.isVisible(being.getBoundingBox().inflate(Math.max(1, being.getBbHeight())));
    }

    /**
     * Draws the being with its feet at the origin of the pose. What hides or bends the body of a player does so whatever he looks
     * like.
     *
     * @param yaw     where the being looks, in degrees
     * @param light   packed, at the being
     * @param inWorld false for its picture on a screen
     */
    public static void draw(EntityRenderDispatcher dispatcher, LivingEntity being, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, boolean inWorld) {
        // A form of his would be drawn by whoever is asked here, under the look.
        PlayerRenderer renderer = being instanceof AbstractClientPlayer player && PlayerForms.form(player).isEmpty()
                && dispatcher.getRenderer(player) instanceof PlayerRenderer own ? own : null;
        if (renderer == null) {
            drawLook(dispatcher, being, yaw, partialTick, pose, buffers, light, inWorld);
            return;
        }
        Player player = (Player) being;
        if (NeoForge.EVENT_BUS.post(new RenderPlayerEvent.Pre(player, renderer, partialTick, pose, buffers, light)).isCanceled()) return;
        drawLook(dispatcher, being, yaw, partialTick, pose, buffers, light, inWorld);
        NeoForge.EVENT_BUS.post(new RenderPlayerEvent.Post(player, renderer, partialTick, pose, buffers, light));
    }

    private static void drawLook(EntityRenderDispatcher dispatcher, LivingEntity being, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, boolean inWorld) {
        ConversionResult look = lookOf(being);
        LookBody body = LookBody.of(being, look);
        if (look.kind() == ConversionResult.Kind.CREATURE) {
            Entity seen = body.follow(being);
            // A blaze is bright by itself.
            drawPicture(dispatcher, being, body, yaw, partialTick, pose, buffers,
                    inWorld ? brighter(light, dispatcher.getPackedLightCoords(seen, partialTick)) : light, false);
            drawName(dispatcher.getRenderer(being), being, seen, partialTick, pose, buffers, light);
        }
        else {
            drawThing(dispatcher, being, look, body, yaw, partialTick, pose, buffers, light, inWorld, false);
            if (body == null && being.displayFireAnimation()) {
                ((LookParts) dispatcher).twoh$drawFlames(pose, buffers, being,
                        Mth.rotationAroundAxis(Mth.Y_AXIS, dispatcher.cameraOrientation(), new Quaternionf()));
            }
            Entity holder = being instanceof Leashable held ? held.getLeashHolder() : null;
            if (holder != null) ((LookTag) dispatcher.getRenderer(being)).twoh$drawLeash(being, partialTick, pose, buffers, holder);
        }
        if (dispatcher.shouldRenderHitBoxes() && !being.isInvisible() && !Minecraft.getInstance().showOnlyReducedInfo()) {
            LookParts.twoh$drawHitBox(pose, buffers.getBuffer(RenderType.lines()), being, partialTick, 1, 1, 1);
        }
    }

    /**
     * Draws only the body that is seen: no name, no shadow, no flames, no leash.
     *
     * @return false for a being that is seen as what it is; nothing is drawn then
     */
    public static boolean drawBare(EntityRenderDispatcher dispatcher, LivingEntity being, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light) {
        if (!replaces(being)) return false;
        ConversionResult look = lookOf(being);
        LookBody body = LookBody.of(being, look);
        if (look.kind() == ConversionResult.Kind.CREATURE) {
            return drawPicture(dispatcher, being, body, yaw, partialTick, pose, buffers, light, true);
        }
        drawThing(dispatcher, being, look, body, yaw, partialTick, pose, buffers, light, true, true);
        return true;
    }

    /**
     * Draws what is seen in place of a being whose own renderer is asked for it: by an effect that shows its body once more, apart
     * from the world or in other colours.
     *
     * @return false for a being that is seen as what it is; nothing is drawn then
     */
    public static boolean drawInstead(LivingEntity being, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (WalkingBodyRenderer.replaces(being)) {
            WalkingBodyRenderer.drawBare(being, yaw, partialTick, pose, buffers, light);
            return true;
        }
        return drawBare(Minecraft.getInstance().getEntityRenderDispatcher(), being, yaw, partialTick, pose, buffers, light);
    }

    /**
     * Draws the creature or the lying item. One that breaks off leaves its pose behind, which is not the pose of the level.
     *
     * @param bare without its own shadow and its own flames
     * @return false if it could not be drawn: whoever has this look is seen as what he is from now on
     */
    private static boolean drawPicture(EntityRenderDispatcher dispatcher, LivingEntity being, LookBody body, float yaw, float partialTick,
            PoseStack pose, MultiBufferSource buffers, int light, boolean bare) {
        PoseStack own = new PoseStack();
        own.last().pose().set(pose.last().pose());
        own.last().normal().set(pose.last().normal());
        Entity seen = body.follow(being);
        Entity before = drawn;
        LivingEntity beforeFor = drawnFor;
        boolean boxes = dispatcher.shouldRenderHitBoxes();
        drawn = seen;
        drawnFor = being;
        dispatcher.setRenderHitBoxes(false);
        body.hold(being);
        try {
            if (bare) dispatcher.getRenderer(seen).render(seen, yaw + body.turn(), partialTick, own, buffers, light);
            else dispatcher.render(seen, 0, 0, 0, yaw + body.turn(), partialTick, own, buffers, light);
            return true;
        }
        catch (RuntimeException failure) {
            body.giveUp(being, failure);
            return false;
        }
        finally {
            body.letGo();
            dispatcher.setRenderHitBoxes(boxes);
            drawn = before;
            drawnFor = beforeFor;
        }
    }

    /** Whatever hides, moves or lights up a body does it with the thing that is seen in its place. */
    private static void drawThing(EntityRenderDispatcher dispatcher, LivingEntity being, ConversionResult look, @Nullable LookBody body, float yaw,
            float partialTick, PoseStack pose, MultiBufferSource buffers, int light, boolean inWorld, boolean bare) {
        // Nobody sees through a thing: it is there or it is not.
        Player viewer = Minecraft.getInstance().player;
        if (viewer != null && being.isInvisibleTo(viewer)) return;
        LivingEntityRenderer<?, ?> renderer = dispatcher.getRenderer(being) instanceof LivingEntityRenderer<?, ?> own ? own : null;
        if (renderer != null && NeoForge.EVENT_BUS.post(before(renderer, being, partialTick, pose, buffers, light)).isCanceled()) return;
        pose.pushPose();
        if (being.deathTime > 0) fall(being, partialTick, pose);
        if (body == null) {
            drawBlock(being, look.blockState().orElseThrow(), partialTick, pose, buffers, light, inWorld);
        }
        else {
            pose.scale(being.getScale(), being.getScale(), being.getScale());
            drawPicture(dispatcher, being, body, yaw, partialTick, pose, buffers, light, bare);
        }
        pose.popPose();
        if (renderer != null) NeoForge.EVENT_BUS.post(after(renderer, being, partialTick, pose, buffers, light));
    }

    private static <E extends LivingEntity, M extends EntityModel<E>> RenderLivingEvent.Pre<E, M> before(LivingEntityRenderer<E, M> renderer,
            LivingEntity being, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        return new RenderLivingEvent.Pre<>(being, renderer, partialTick, pose, buffers, light);
    }

    private static <E extends LivingEntity, M extends EntityModel<E>> RenderLivingEvent.Post<E, M> after(LivingEntityRenderer<E, M> renderer,
            LivingEntity being, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        return new RenderLivingEvent.Post<>(being, renderer, partialTick, pose, buffers, light);
    }

    private static void drawBlock(LivingEntity being, BlockState block, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
            boolean inWorld) {
        float width = being.getScale() * ScaleUtils.getModelWidthScale(being, partialTick);
        pose.pushPose();
        pose.scale(width, being.getScale() * ScaleUtils.getModelHeightScale(being, partialTick), width);
        WalkingBodyRenderer.drawAs(being, block, partialTick, pose, buffers, light, inWorld);
        pose.popPose();
    }

    /** On its side, as the game lets everything that dies fall (LivingEntityRenderer.setupRotations). */
    private static void fall(LivingEntity being, float partialTick, PoseStack pose) {
        float turned = 180 - Mth.rotLerp(partialTick, being.yBodyRotO, being.yBodyRot);
        float fallen = Math.min(1, Mth.sqrt((being.deathTime + partialTick - 1) / 20 * 1.6F));
        pose.mulPose(Axis.YP.rotationDegrees(turned));
        pose.mulPose(Axis.ZP.rotationDegrees(fallen * 90));
        pose.mulPose(Axis.YP.rotationDegrees(-turned));
    }

    /** Its own name, whenever its own renderer would show it, above the head that is seen (EntityRenderer.render). */
    private static <E extends LivingEntity> void drawName(EntityRenderer<? super E> renderer, E being, Entity seen, float partialTick,
            PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 own = being.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, being.getViewYRot(partialTick));
        Vec3 shown = seen.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, seen.getViewYRot(partialTick));
        pose.pushPose();
        if (own != null && shown != null) pose.translate(shown.x - own.x, shown.y - own.y, shown.z - own.z);
        RenderNameTagEvent event = NeoForge.EVENT_BUS.post(
                new RenderNameTagEvent(being, being.getDisplayName(), renderer, pose, buffers, light, partialTick));
        LookTag tag = (LookTag) renderer;
        if (event.canRender().isTrue() || event.canRender().isDefault() && tag.twoh$showsName(being)) {
            tag.twoh$drawName(being, event.getContent(), pose, buffers, light, partialTick);
        }
        pose.popPose();
    }

    private static int brighter(int one, int other) {
        return LightTexture.pack(Math.max(LightTexture.block(one), LightTexture.block(other)),
                Math.max(LightTexture.sky(one), LightTexture.sky(other)));
    }
}
