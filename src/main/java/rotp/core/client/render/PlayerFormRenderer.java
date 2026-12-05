package rotp.core.client.render;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerForms.Form;
import rotp.core.core.JojoMod;

/** The client-only body of a player form. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class PlayerFormRenderer {
    private static final Map<UUID, Proxy> PROXIES = new HashMap<>();
    private static final Map<ResourceLocation, Style> STYLES = new HashMap<>();
    @Nullable private static LivingEntity drawingProxy;

    public interface NameTagRenderer {
        void jojo_ripples$renderFormNameTag(Player player, float partialTick,
                PoseStack poseStack, MultiBufferSource buffer, int packedLight);
    }

    private PlayerFormRenderer() {}

    /** Add-on styling for a form source, on the client. */
    public static void registerStyle(ResourceLocation source, Consumer<LivingEntity> initialize,
            BiConsumer<Player, LivingEntity> prepare) {
        STYLES.put(source, new Style(initialize, prepare));
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        Form form = PlayerForms.form(player).orElse(null);
        if (form == null) {
            PROXIES.remove(player.getUUID());
            return;
        }
        LivingEntity body = body(player, form);
        if (body == null) return;
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(body);
        if (renderer == null) return;
        float partialTick = event.getPartialTick();
        copyPose(player, body, partialTick);
        Style style = STYLES.get(form.source());
        if (style != null) style.prepare.accept(player, body);
        event.setCanceled(true);
        LivingEntity previousProxy = drawingProxy;
        drawingProxy = body;
        try {
            renderer.render(body, Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot), partialTick,
                    event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        }
        finally {
            drawingProxy = previousProxy;
        }
        renderPlayerNameTag(event, player, body);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hideProxyNameTag(RenderNameTagEvent event) {
        if (event.getEntity() == drawingProxy) event.setCanRender(TriState.FALSE);
    }

    private static void renderPlayerNameTag(RenderPlayerEvent.Pre event, Player player, LivingEntity body) {
        float partialTick = event.getPartialTick();
        Vec3 originalAnchor = player.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, player.getViewYRot(partialTick));
        Vec3 formAnchor = body.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, body.getViewYRot(partialTick));
        Vec3 offset = nameTagOffset(originalAnchor, formAnchor);
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            poseStack.translate(offset.x, offset.y, offset.z);
            ((NameTagRenderer) event.getRenderer()).jojo_ripples$renderFormNameTag(player, partialTick,
                    poseStack, event.getMultiBufferSource(), event.getPackedLight());
        }
        finally {
            poseStack.popPose();
        }
    }

    static Vec3 nameTagOffset(@Nullable Vec3 originalAnchor, @Nullable Vec3 formAnchor) {
        return originalAnchor == null || formAnchor == null ? Vec3.ZERO : formAnchor.subtract(originalAnchor);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        LocalPlayer local = Minecraft.getInstance().player;
        if (local != null && PlayerForms.form(local).isPresent()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player player) {
            PROXIES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PROXIES.clear();
    }

    @Nullable
    private static LivingEntity body(Player player, Form form) {
        Proxy proxy = PROXIES.get(player.getUUID());
        if (proxy == null || proxy.body.level() != player.level() || !proxy.form.equals(form)) {
            if (!(form.entityType().create(player.level()) instanceof LivingEntity body)) return null;
            Style style = STYLES.get(form.source());
            if (style != null) style.initialize.accept(body);
            proxy = new Proxy(form, body);
            PROXIES.put(player.getUUID(), proxy);
        }
        return proxy.body;
    }

    private static void copyPose(Player player, LivingEntity body, float partialTick) {
        body.setPos(player.getX(), player.getY(), player.getZ());
        body.xo = player.xo;
        body.yo = player.yo;
        body.zo = player.zo;
        body.setYRot(player.getYRot());
        body.yRotO = player.yRotO;
        body.setXRot(player.getXRot());
        body.xRotO = player.xRotO;
        body.yBodyRot = player.yBodyRot;
        body.yBodyRotO = player.yBodyRotO;
        body.yHeadRot = player.yHeadRot;
        body.yHeadRotO = player.yHeadRotO;
        body.setPose(player.getPose());
        body.tickCount = player.tickCount;
        body.swinging = player.swinging;
        body.swingTime = player.swingTime;
        body.hurtTime = player.hurtTime;
        body.deathTime = player.deathTime;
        // Both interpolation endpoints take the player's walk speed.
        float speed = player.walkAnimation.speed(partialTick);
        body.walkAnimation.update(speed, 1.0F);
        body.walkAnimation.update(speed, 1.0F);
        body.setInvisible(player.isInvisible());
    }

    private record Proxy(Form form, LivingEntity body) {}
    private record Style(Consumer<LivingEntity> initialize, BiConsumer<Player, LivingEntity> prepare) {}
}
