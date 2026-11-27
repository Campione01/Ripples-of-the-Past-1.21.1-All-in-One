package rotp.core.client.render;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerForms.Form;
import rotp.core.core.JojoMod;

/** The client-only body of a player form. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class PlayerFormRenderer {
    private static final Map<UUID, Proxy> PROXIES = new HashMap<>();
    private static final Map<ResourceLocation, Style> STYLES = new HashMap<>();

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
        renderer.render(body, Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot), partialTick,
                event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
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
