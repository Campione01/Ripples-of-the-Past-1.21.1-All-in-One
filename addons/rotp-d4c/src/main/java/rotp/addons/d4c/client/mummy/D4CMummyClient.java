package rotp.addons.d4c.client.mummy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.time.ClientEntityClockRates;
import rotp.core.client.phantom.PhantomContext;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.client.D4CMummificationClient;
import rotp.addons.d4c.mummy.D4CMummyEquipment;
import rotp.addons.d4c.mummy.D4CMummyLook;
import rotp.addons.d4c.mummy.D4CMummyRouting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;

/**
 * The mummified look of a Love Train vessel on every client that sees it, from the stage the server syncs
 * (D4CMummificationClient.stage): dried textures through EntityRenderDispatcherMummyMixin and the first-person arm,
 * idle motion slowed on the core's entity clock, and shed skin falling at stages 2 and 3. The look follows the synced
 * stage down as the vessel recovers; nothing of it is kept for an entity at stage 0.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CMummyClient {
    private static final ResourceLocation CLOCK = ResourceLocation.fromNamespaceAndPath(D4CAddon.MOD_ID, "mummification");
    private static final BlockParticleOption FLAKE =
            new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.SAND.defaultBlockState());
    // vessels drawn since the last client tick that shed skin at their stage
    private static final Map<Entity, Boolean> SHEDDING = new WeakHashMap<>();
    private static boolean drawingArm;

    private D4CMummyClient() {}

    /** The buffers an entity's renderer draws into: the mummified look for a vessel, else the given ones. */
    public static MultiBufferSource bufferFor(Entity entity, MultiBufferSource buffer) {
        int stage = stageToDraw(entity);
        if (stage == 0) {
            return buffer;
        }
        if (D4CMummyLook.flakeInterval(stage) > 0) {
            SHEDDING.put(entity, Boolean.TRUE);
        }
        return new D4CMummyBufferSource(buffer, stage);
    }

    private static int stageToDraw(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            return 0;
        }
        int stage = D4CMummificationClient.stage(entity);
        return D4CMummyRouting.wraps(stage, PhantomContext.active, EntityMaskPostEffect.isCapturePass()) ? stage : 0;
    }

    private static float clockRate(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            return ClientEntityClockRates.NO_RATE;
        }
        int stage = D4CMummificationClient.stage(entity);
        return stage > 0 ? D4CMummyLook.clockRate(stage) : ClientEntityClockRates.NO_RATE;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientEntityClockRates.register(CLOCK, D4CMummyClient::clockRate));
    }

    @SubscribeEvent
    public static void reloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> D4CMummyTextures.clear());
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        D4CMummyTextures.clear();
        SHEDDING.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        D4CMummyEquipment.reset();
        D4CMummyTextures.tick();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        List<Entity> drawn = new ArrayList<>(SHEDDING.keySet());
        SHEDDING.clear();
        if (level == null || minecraft.isPaused()) {
            return;
        }
        for (Entity entity : drawn) {
            int interval = D4CMummyLook.flakeInterval(D4CMummificationClient.stage(entity));
            if (entity.level() == level && entity.isAlive() && interval > 0
                    && (entity.tickCount + entity.getId()) % interval == 0) {
                RandomSource random = entity.getRandom();
                level.addParticle(FLAKE,
                        entity.getX() + (random.nextDouble() - 0.5D) * entity.getBbWidth(),
                        entity.getY() + random.nextDouble() * entity.getBbHeight(),
                        entity.getZ() + (random.nextDouble() - 0.5D) * entity.getBbWidth(),
                        0.0D, 0.0D, 0.0D);
            }
        }
    }

    // First person: the arm is drawn again into the mummified buffers. The event fires again inside, where every
    // other listener runs once and may still cancel it.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void arm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        int stage = drawingArm ? 0 : stageToDraw(player);
        if (stage == 0 || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player)
                instanceof PlayerRenderer renderer)) {
            return;
        }
        event.setCanceled(true);
        MultiBufferSource buffer = new D4CMummyBufferSource(event.getMultiBufferSource(), stage);
        drawingArm = true;
        try {
            if (event.getArm() == HumanoidArm.RIGHT) {
                renderer.renderRightHand(event.getPoseStack(), buffer, event.getPackedLight(), player);
            }
            else {
                renderer.renderLeftHand(event.getPoseStack(), buffer, event.getPackedLight(), player);
            }
        }
        finally {
            drawingArm = false;
        }
    }
}
