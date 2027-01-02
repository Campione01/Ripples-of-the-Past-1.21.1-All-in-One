package rotp.addons.nextalbum.client;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import rotp.core.api.client.render.ScopedPlayerModelVisibility;
import rotp.core.api.client.render.ScopedPlayerModelVisibility.Part;
import rotp.core.api.entity.Humanoids;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.addons.nextalbum.NextAlbumAddon;
import rotp.addons.nextalbum.NextAlbumIds;
import rotp.addons.nextalbum.item.AjaStoneNecklaceItem;
import rotp.addons.nextalbum.item.MistaSuitArmorItem;
import rotp.addons.nextalbum.network.NecklaceBeamUsePayload;
import rotp.addons.nextalbum.network.NecklaceChargeStatePayload;
import rotp.addons.nextalbum.state.NecklaceBeamService;
import rotp.core.client.ClientGlobals;
import rotp.core.client.input.InputHandler;
import rotp.addons.nextalbum.config.NextAlbumClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(
        modid = NextAlbumIds.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.GAME)
public final class NextAlbumClientGameEvents {
    // Ticks after a Variation+use press in which the server may have started
    // a charge it has not confirmed yet; keepalives bridge that trip.
    private static int pendingTicks;
    /** How far a being may have moved on from its step by the time the sound is here. */
    private static final double STEPPER_BLOCKS = 1.0D;
    /** As far as a step is heard. */
    private static final double STAND_NEARBY_BLOCKS = 16.0D;

    private NextAlbumClientGameEvents() {}

    // 1.16 AjaStoneNecklaceItem.handleRightClick took a use only on the
    // server, and only while a charge ran or the press started one. The
    // use with Variation held reaches the server's use events, which
    // decide; a confirmed charge takes the use here, as 1.16's server did.
    // Vanilla fires no use while an item is in use, so eating or drawing
    // a bow never starts one.
    @SubscribeEvent
    public static void onInteraction(
            InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!event.isUseItem()
                || event.getHand() != InteractionHand.MAIN_HAND
                || player == null
                || !isNecklaceEquipped(player)) {
            return;
        }
        if (NecklaceChargeStatePayload.isChargeConfirmed()) {
            PacketDistributor.sendToServer(
                    NecklaceBeamUsePayload.INSTANCE);
            // 1.16 never cancelled an entity interaction.
            if (!(minecraft.hitResult instanceof EntityHitResult)) {
                event.setSwingHand(false);
                event.setCanceled(true);
            }
            return;
        }
        // A bare hand in the air sends the server no use (1.16 took it
        // as RightClickEmpty), so ask; every other start goes through a
        // use event, below.
        HitResult hit = minecraft.hitResult;
        if (InputHandler.getInstance().isVariationKeyHeld()
                && !isNecklaceOnCooldown(player)
                && player.getMainHandItem().isEmpty()
                && (hit == null || hit.getType() == HitResult.Type.MISS)) {
            PacketDistributor.sendToServer(
                    NecklaceBeamUsePayload.INSTANCE);
            pendingTicks = NecklaceBeamService.KEEPALIVE_TIMEOUT_TICKS;
        }
    }

    // 1.16 handleRightClick ran on RightClickItem/RightClickBlock, which
    // the server fires for this same use. A use an entity interaction
    // took, or an item on cooldown, fires neither, so it starts nothing
    // and gets no keepalive either.
    @SubscribeEvent
    public static void onRightClickItem(
            PlayerInteractEvent.RightClickItem event) {
        armPendingForUse(event);
    }

    @SubscribeEvent
    public static void onRightClickBlock(
            PlayerInteractEvent.RightClickBlock event) {
        armPendingForUse(event);
    }

    // The integrated server fires these too; only the local player's
    // client-side event counts.
    private static void armPendingForUse(PlayerInteractEvent event) {
        if (event.getLevel().isClientSide()
                && event.getEntity() instanceof LocalPlayer player
                && !NecklaceChargeStatePayload.isChargeConfirmed()
                && InputHandler.getInstance().isVariationKeyHeld()
                && isNecklaceEquipped(player)
                && !isNecklaceOnCooldown(player)) {
            pendingTicks = NecklaceBeamService.KEEPALIVE_TIMEOUT_TICKS;
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            pendingTicks = 0;
            NecklaceChargeStatePayload.clearChargeConfirmed();
            return;
        }
        // A released use keeps the charge for the server's 8-tick
        // timeout, so pressing again in time goes on with it, as in
        // 1.16; the server says when the charge ended. While an item is
        // in use (eating, a drawn bow, a raised shield) vanilla sends no
        // use at all, so 1.16's charge timed out without a beam.
        if (minecraft.screen != null
                || !minecraft.options.keyUse.isDown()
                || player.isUsingItem()
                || !isNecklaceEquipped(player)) {
            pendingTicks = 0;
            return;
        }
        if (NecklaceChargeStatePayload.isChargeConfirmed()
                || pendingTicks > 0) {
            PacketDistributor.sendToServer(
                    NecklaceBeamUsePayload.INSTANCE);
        }
        if (pendingTicks > 0) {
            pendingTicks--;
        }
    }

    // Next Album 0.1.13 SoundEventHandler: footsteps show GO / DO / BA,
    // explosions show a single Resolve aura at the sound position. R778:
    // only the steps of beings of human shape, and only with a Stand out.
    // This event can come on a thread other than the client's (the sound
    // thread, in a pack with C2ME): no world random and no world access here.
    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        Minecraft minecraft = Minecraft.getInstance();
        if (sound == null || minecraft.level == null) {
            return;
        }
        boolean explosion = sound.getLocation().equals(
                SoundEvents.GENERIC_EXPLODE.value().getLocation());
        if ((!explosion && !sound.getLocation().getPath().endsWith(".step"))
                || !NextAlbumClientConfig.onomatopoeiaParticles()
                || !ClientGlobals.canSeeStands) {
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        SimpleParticleType particle;
        if (explosion) {
            particle = NextAlbumAddon.STAND_RESOLVE_AURA.get();
        }
        else {
            var words = List.of(
                    NextAlbumAddon.SOUND_GO_ORANGE.get(),
                    NextAlbumAddon.SOUND_DO_ORANGE.get(),
                    NextAlbumAddon.SOUND_BA_ORANGE.get());
            particle = words.get(random.nextInt(words.size()));
        }
        Vec3 source = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        double x = sound.getX() + (random.nextDouble() - 0.5D) * 0.3D;
        double y = sound.getY() + (random.nextDouble() - 0.5D) * 0.3D;
        double z = sound.getZ() + (random.nextDouble() - 0.5D) * 0.3D;
        minecraft.execute(() -> {
            ClientLevel level = minecraft.level;
            if (level != null && (explosion
                    || isStepOfHumanShape(minecraft, level, source) && isStandOutNearby(minecraft.player))) {
                level.addParticle(particle, true, x, y, z, 0.0D, 0.0D, 0.0D);
            }
        });
    }

    // A sound does not say whose it is: the step is that of whoever is closest to it.
    private static boolean isStepOfHumanShape(
            Minecraft minecraft, ClientLevel level, Vec3 source) {
        return level.getEntitiesOfClass(LivingEntity.class,
                        AABB.ofSize(source, 2.0D * STEPPER_BLOCKS, 2.0D * STEPPER_BLOCKS, 2.0D * STEPPER_BLOCKS),
                        entity -> !(entity instanceof StandEntity) && !entity.isSpectator())
                .stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(source)))
                .filter(entity -> isHumanShaped(minecraft, entity))
                .isPresent();
    }

    // Players, zombies, piglins, villagers, illagers and the like are the ones whose model has a head of its own that can
    // wear a skull; no animal's has. The core's two tags have the last word, as in its Humanoids, which only a server can ask.
    private static boolean isHumanShaped(
            Minecraft minecraft, LivingEntity entity) {
        if (entity.getType().is(Humanoids.NOT_HUMANOID)) {
            return false;
        }
        return entity.getType().is(Humanoids.HUMANOID)
                || minecraft.getEntityRenderDispatcher().getRenderer(entity) instanceof LivingEntityRenderer<?, ?> renderer
                        && renderer.getModel() instanceof HeadedModel;
    }

    private static boolean isStandOutNearby(LocalPlayer player) {
        if (player == null) {
            return false;
        }
        StandPower power = StandPower.get(player);
        return power != null && power.isSummoned()
                || !player.level().getEntitiesOfClass(StandEntity.class,
                        player.getBoundingBox().inflate(STAND_NEARBY_BLOCKS)).isEmpty();
    }

    @SubscribeEvent
    public static void onCigaretteTick(ClientTickEvent.Post event) {
        ClientCigaretteState.tick();
    }

    @SubscribeEvent
    public static void onLoggingOut(
            ClientPlayerNetworkEvent.LoggingOut event) {
        ClientCigaretteState.clear();
    }

    @SubscribeEvent
    public static void hideSuitOverlays(
            RenderPlayerEvent.Pre event) {
        if (!(event.getEntity()
                instanceof AbstractClientPlayer player)) {
            return;
        }
        ItemStack chest =
                player.getItemBySlot(EquipmentSlot.CHEST);
        ItemStack legs =
                player.getItemBySlot(EquipmentSlot.LEGS);
        ItemStack feet =
                player.getItemBySlot(EquipmentSlot.FEET);
        boolean hideBody = chest.getItem()
                instanceof MistaSuitArmorItem cloth
                && cloth.hidesBodyOverlay();
        boolean hideArms = chest.getItem()
                instanceof MistaSuitArmorItem cloth
                && cloth.hidesArmOverlays();
        boolean hideLegs =
                legs.getItem()
                                instanceof MistaSuitArmorItem pants
                        && pants.hidesLegOverlays()
                    || feet.getItem()
                                instanceof MistaSuitArmorItem boots
                        && boots.hidesLegOverlays();
        if (!hideBody && !hideArms && !hideLegs) {
            return;
        }
        var model = event.getRenderer().getModel();
        if (hideBody) {
            ScopedPlayerModelVisibility.hidePartsForCurrentRender(
                    player, model, Part.JACKET);
        }
        if (hideArms) {
            ScopedPlayerModelVisibility.hidePartsForCurrentRender(
                    player,
                    model,
                    Part.LEFT_SLEEVE,
                    Part.RIGHT_SLEEVE);
        }
        if (hideLegs) {
            ScopedPlayerModelVisibility.hidePartsForCurrentRender(
                    player,
                    model,
                    Part.LEFT_PANTS,
                    Part.RIGHT_PANTS);
        }
    }

    private static boolean isNecklaceEquipped(
            LocalPlayer player) {
        return AjaStoneNecklaceItem.isEquipped(
                player,
                NextAlbumAddon.AJA_STONE_NECKLACE.get());
    }

    private static boolean isNecklaceOnCooldown(
            LocalPlayer player) {
        return player.getCooldowns().isOnCooldown(
                NextAlbumAddon.AJA_STONE_NECKLACE.get());
    }
}
