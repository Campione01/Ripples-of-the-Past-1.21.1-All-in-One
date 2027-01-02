package rotp.addons.ultimate_lifeform.client;

import java.util.OptionalInt;

import rotp.core.api.stand.StandUserSize;
import rotp.core.client.firstperson.FirstPersonRender;
import rotp.core.client.ui.hud_power.PowerHud.AbilityHud;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.entityglow.EntityGlowChannel;
import rotp.core.util.functions.UtilFunctions;

import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformAcceptance.ClientReceipt;
import rotp.addons.ultimate_lifeform.network.UltimateWallClimbInputPayload;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client game-bus half of the donor's client-only behaviours: the Enhanced Senses
 * tinted glow sweep, the per-tick directional wall-climb input the server needs as
 * its truth, and the wall-climb head clamp (the local climber every tick and every
 * rendered frame, every other climbing player before it is drawn). The server side
 * of the glow and the climb input is deliberately inert without this class -
 * UltimateLifeformCombat leaves ENHANCED_SENSES to the client and
 * UltimateWallClimbInputPayload is registered but never sent.
 */
@EventBusSubscriber(
        modid = UltimateLifeformAddon.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.GAME)
public final class UltimateLifeformClientGameEvents {
    private static final OptionalInt ENHANCED_SENSES_COLOR =
            OptionalInt.of(7_693_155);
    private static final int GLOW_DURATION_TICKS = 160;
    private static final double MAX_SCAN_RADIUS = 64.0D;
    private static boolean renderingExtraArm;

    private UltimateLifeformClientGameEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        UltimateLifeformDownstreamSubmissions.observeClientLevel(
                minecraft.level);
        UltimateLifeformHud.ensureAdded();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        UltimateLifeformData data = PlayerPower.getPowerData(
                        player,
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .orElse(null);
        if (data == null) {
            return;
        }
        tickEnhancedSenses(player, data);
        if (data.isWallClimbing()) {
            UltimateLifeformData.climbLimitHeadRot(player, data.getWallFace());
        }
        tickWallInput(minecraft, player, data);
    }

    // 1.16 ClientEventHandler.onRenderTick (START): the local climber is held
    // within the wall limits every rendered frame, not only every tick.
    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !player.isAlive()) {
            return;
        }
        limitClimbHeadRot(player);
    }

    // 1.16 ClientEventHandler.onRenderPlayer: every other climbing player is
    // drawn facing the wall too.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (player != Minecraft.getInstance().player) {
            limitClimbHeadRot(player);
        }
    }

    /*
     * 1.16 ClientEvents.onRenderHand: no first-person hands while gliding
     * without an elytra on; with the Ultimate Barrage selected in the HUD and
     * both hands free the empty off-hand arm is drawn too.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null
                || minecraft.getCameraEntity() != player
                || PlayerPower.getPowerData(player,
                                UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                        .isEmpty()) {
            return;
        }
        if (hidesHandsWhileGliding(player)) {
            event.setCanceled(true);
            return;
        }
        if (event.isCanceled()
                || renderingExtraArm
                || event.getHand() != InteractionHand.MAIN_HAND
                || player.isInvisible()
                || !drawsBarrageOffHand(player, isHudAbilitySelected(
                        UltimateLifeformSpec.ULTIMATE_BARRAGE.id))) {
            return;
        }
        renderingExtraArm = true;
        try {
            FirstPersonRender.renderExtraPlayerArm(
                    event, player, InteractionHand.OFF_HAND);
        }
        finally {
            renderingExtraArm = false;
        }
    }

    private static boolean hidesHandsWhileGliding(Player player) {
        return player.isFallFlying()
                && !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
    }

    private static boolean drawsBarrageOffHand(
            Player player, boolean barrageSelected) {
        return barrageSelected
                && UtilFunctions.isHandFree(player, InteractionHand.MAIN_HAND)
                && UtilFunctions.isHandFree(player, InteractionHand.OFF_HAND);
    }

    private static boolean isHudAbilitySelected(String abilityName) {
        AbilityHud hud = PowerHud.abilityHUDInstance;
        return hud != null && hud.isAbilitySelected(abilityName);
    }

    private static void limitClimbHeadRot(Player player) {
        PlayerPower.getPowerData(
                        player,
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .filter(UltimateLifeformData::isWallClimbing)
                .ifPresent(data -> UltimateLifeformData.climbLimitHeadRot(
                        player, data.getWallFace()));
    }

    private static void tickEnhancedSenses(
            LocalPlayer player, UltimateLifeformData data) {
        if (data.getHeldAbility() != UltimateLifeformSpec.ENHANCED_SENSES) {
            return;
        }
        int ticks = data.getHeldTicks();
        if (ticks >= GLOW_DURATION_TICKS && ticks % 20 != 0) {
            return;
        }
        double radius = Math.min((double) ticks, MAX_SCAN_RADIUS)
                * StandUserSize.power(player).rangeScale();
        Vec3 center = player.getBoundingBox().getCenter();
        AABB area = new AABB(center, center).inflate(radius);
        for (LivingEntity target : player.level().getEntitiesOfClass(
                LivingEntity.class,
                area,
                candidate -> candidate != player && candidate.isAlive())) {
            EntityGlowChannel.PILLARMAN_ENHANCED_SENSES.apply(
                    target, ENHANCED_SENSES_COLOR, GLOW_DURATION_TICKS);
            UltimateLifeformClientAcceptance.recordGlobalVisual(
                    target,
                    ClientReceipt.ENHANCED_SENSES_GLOW,
                    UltimateLifeformSpec.ENHANCED_SENSES.id);
        }
    }

    private static void tickWallInput(
            Minecraft minecraft,
            LocalPlayer player,
            UltimateLifeformData data) {
        if (!data.isWallClimbing()) {
            return;
        }
        boolean jump = minecraft.options.keyJump.isDown();
        PacketDistributor.sendToServer(
                new UltimateWallClimbInputPayload(
                        player.xxa, player.zza, jump));
    }
}
