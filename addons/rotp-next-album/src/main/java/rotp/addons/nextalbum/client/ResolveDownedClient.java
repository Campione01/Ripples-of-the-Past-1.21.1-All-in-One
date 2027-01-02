package rotp.addons.nextalbum.client;

import java.util.Iterator;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.render.StandMaterialTintPolicies;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_misc.LongGauge;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.init.ModParticles;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.nextalbum.NextAlbumIds;
import rotp.addons.nextalbum.network.ResolveDownedGiveUpPayload;
import rotp.addons.nextalbum.state.ResolveDowned;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Next Album 0.1.13 ResolveDownedClient: the downed view, the give-up hold, the timer bar and the Stand fade. */
@EventBusSubscriber(
        modid = NextAlbumIds.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.GAME)
public final class ResolveDownedClient {
    private static final ResourceLocation ADDITIONAL_UI =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/additional.png");
    public static final String ID = "rotp_nextalbum:downed_timer";
    private static final int CLASSIC_WIDTH = 182;
    private static boolean lastGiveUpPacket;
    private static boolean toldHowToGiveUp;

    private ResolveDownedClient() {}

    /** 0.1.13 StandEntityDownedMixin.getAlpha: a downed user's Stand (not Sex Pistols) fades out. */
    public static void registerStandFade() {
        if (!RotpAddonApi.supportsFeature(
                RotpAddonApi.FEATURE_STAND_MATERIAL_TINT_POLICIES_V1)) {
            return;
        }
        StandMaterialTintPolicies.register(NextAlbumIds.id("resolve_downed"), query -> {
            StandEntity stand = query.stand();
            LivingEntity user = stand.getUser();
            if (user == null || ResolveDowned.isSexPistolsUser(user)) {
                return null;
            }
            float fade = ResolveDowned.standAlpha(user);
            if (fade >= 0.999F) {
                return null;
            }
            return argb -> {
                int alpha = Math.round((argb >>> 24) * fade);
                return alpha << 24 | argb & 0xFFFFFF;
            };
        });
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) {
            return;
        }
        pruneDeadStates(mc);
        spawnSoulParticles(mc);
        ResolveDowned.View view = ResolveDowned.clientView(player);
        if (view == null) {
            if (lastGiveUpPacket) {
                PacketDistributor.sendToServer(new ResolveDownedGiveUpPayload(false));
                lastGiveUpPacket = false;
            }
            toldHowToGiveUp = false;
            return;
        }
        player.deathTime = ResolveDowned.DOWNED_POSE_TICKS;
        boolean holding = isGiveUpInputHeld(mc);
        if (holding != lastGiveUpPacket) {
            PacketDistributor.sendToServer(new ResolveDownedGiveUpPayload(holding));
            lastGiveUpPacket = holding;
        }
        // 0.1.13 said it only to whoever was holding the keys already
        if (!toldHowToGiveUp) {
            toldHowToGiveUp = true;
            player.displayClientMessage(Component.translatable(
                    "message.rotp_nextalbum.resolve_downed.give_up",
                    VariationKeyName.get(), mc.options.keyJump.getTranslatedKeyMessage()), true);
        }
    }

    private static boolean isGiveUpInputHeld(Minecraft mc) {
        return InputHandler.getInstance().isVariationKeyHeld() && mc.options.keyJump.isDown();
    }

    private static void pruneDeadStates(Minecraft mc) {
        Iterator<LivingEntity> iterator = ResolveDowned.clientViewEntities().iterator();
        while (iterator.hasNext()) {
            LivingEntity entity = iterator.next();
            if (entity.level() != mc.level || mc.level.getEntity(entity.getId()) != entity
                    || ResolveDowned.isActuallyDead(entity)) {
                iterator.remove();
            }
        }
    }

    private static void spawnSoulParticles(Minecraft mc) {
        long gameTime = mc.level.getGameTime();
        for (LivingEntity living : ResolveDowned.clientViewEntities()) {
            if (gameTime % 10L == 5L) {
                mc.level.addParticle(ParticleTypes.SOUL,
                        living.getRandomX(1.0D),
                        living.getY(living.getRandom().nextDouble() * 0.25D),
                        living.getRandomZ(1.0D),
                        living.getRandom().nextGaussian() * 0.02D,
                        living.getRandom().nextGaussian() * 0.02D,
                        living.getRandom().nextGaussian() * 0.02D);
            }
            if (gameTime % 8L == 0L) {
                for (int i = 0; i < 3; i++) {
                    mc.level.addParticle(ModParticles.SOUL_CLOUD.get(),
                            living.getRandomX(1.0D),
                            living.getRandomY(),
                            living.getRandomZ(1.0D),
                            living.getRandom().nextGaussian() * 0.02D,
                            living.getRandom().nextGaussian() * 0.02D,
                            living.getRandom().nextGaussian() * 0.02D);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onInput(MovementInputUpdateEvent event) {
        if (!ResolveDowned.isDowned(event.getEntity())) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.jumping = false;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        if (!isGiveUpInputHeld(Minecraft.getInstance())) {
            input.shiftKeyDown = event.getEntity().isShiftKeyDown();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void cancelHands(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player != null && minecraft.getCameraEntity() == player && ResolveDowned.isDowned(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void cancelDeathScreen(ScreenEvent.Opening event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (event.getNewScreen() instanceof DeathScreen
                && player != null && ResolveDowned.isDowned(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (!ResolveDowned.isDowned(entity)) {
            return;
        }
        if (ResolveDowned.isActuallyDead(entity)) {
            ResolveDowned.clearClientView(entity);
            return;
        }
        entity.deathTime = ResolveDowned.DOWNED_POSE_TICKS;
    }

    // 0.1.13 replaced the experience bar with the time left, on the core's bar sprite: the classic look's bar. The new
    // look's is the core's bronze soul gauge (R775). It holds the core HUD layout's XP slot, and the core hides
    // vanilla's bar and level while it does.
    public static void registerLayer(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.EXPERIENCE_BAR, NextAlbumIds.id("downed_timer"),
                ResolveDownedClient::renderTimer);
        HudLayout.register(HudSpec.builder(ID, NextAlbumIds.MOD_ID).anchor(HudAnchor.above(HudRef.HOTBAR))
                .xpSlot(3).box(frame -> box(frame.width(), frame.height()))
                .visible(() -> view() != null).relevant(() -> view() != null)
                .preview((graphics, frame, box) -> drawBar(graphics, box.x(), box.y(), 0.6F))
                .tags("any").build());
    }

    static ResolveDowned.View view() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && !player.isSpectator() ? ResolveDowned.clientView(player) : null;
    }

    public static HudBox box(int guiWidth, int guiHeight) {
        int width = UiLook.classic() ? CLASSIC_WIDTH : LongGauge.WIDTH;
        return new HudBox(guiWidth / 2 - width / 2, guiHeight - 32 + 3, width, 5);
    }

    public static void renderTimer(GuiGraphics graphics, DeltaTracker deltaTracker) {
        ResolveDowned.View view = view();
        if (view == null || Minecraft.getInstance().options.hideGui) {
            return;
        }
        HudBox box = box(graphics.guiWidth(), graphics.guiHeight());
        try (Placement p = HudLayout.place(graphics, ID, box)) {
            if (p.shown()) {
                float remaining = view.duration() <= 0 ? 0.0F : (float) view.ticksLeft() / view.duration();
                drawBar(graphics, box.x(), box.y(), remaining);
            }
        }
    }

    private static void drawBar(GuiGraphics graphics, int x, int y, float remaining) {
        if (!UiLook.classic()) {
            LongGauge.render(graphics, Minecraft.getInstance(), LongGauge.SOUL, x, y,
                    (int) (remaining * (LongGauge.WIDTH + 1)), BlitFloat.NO_TINT);
            return;
        }
        int fill = (int) (remaining * (CLASSIC_WIDTH + 1));
        graphics.blit(ADDITIONAL_UI, x, y, 0, 0.0F, 208.0F, CLASSIC_WIDTH, 5, 256, 256);
        if (fill > 0) {
            graphics.blit(ADDITIONAL_UI, x, y, 0, 0.0F, 213.0F, Math.min(fill, CLASSIC_WIDTH), 5, 256, 256);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player player) {
            ResolveDowned.onClientPlayerJoin(player);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player player) {
            ResolveDowned.clearClientView(player);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            ResolveDowned.clearClientViews(level);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ResolveDowned.clearClientViews();
        lastGiveUpPacket = false;
        toldHowToGiveUp = false;
    }
}
