package rotp.addons.twoh.client;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.diary.DiaryOpener;
import rotp.addons.twoh.client.diary.DiaryVoice;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.addons.twoh.client.hud.SoulHud;
import rotp.addons.twoh.client.marks.TouchMarkRenderer;
import rotp.addons.twoh.client.overwrite.OwCells;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.OwInput;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.PositionEchoes;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.inplace.InPlaceHud;
import rotp.addons.twoh.client.overwrite.inplace.OverwritePress;
import rotp.addons.twoh.client.overwrite.quick.QuickWrites;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowAim;
import rotp.addons.twoh.net.PositionEchoPayloads;
import rotp.addons.twoh.net.ProjectileReleasePayloads;
import rotp.addons.twoh.net.TimeFlowAimPayloads;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.util.mod.LogOnce;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The add-on's client: installs the payload hooks, the diary's item property, the soul HUD, the touch marks and the
 * ascension effect. Loaded only on the client (a dedicated server never touches this package).
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TwohClient {
    private static final ResourceLocation DIARY =
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "dio_diary");
    /** The diary's model override: 0 empty, 1 collecting (souls recorded). */
    private static final ResourceLocation SOULS_PROPERTY =
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "souls");

    private TwohClient() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        TwohClientHooks.set(new TwohClientHooksImpl());
        // the optional time channels' answers, drawn on the client thread
        ProjectileReleasePayloads.setFxReceiver(fx -> Minecraft.getInstance().execute(() -> OwFx.projectileRelease(fx)));
        PositionEchoPayloads.setClientSink(reply -> Minecraft.getInstance().execute(() -> PositionEchoes.accept(reply)));
        TimeFlowAimPayloads.setClientSink(reply -> Minecraft.getInstance().execute(() -> TimeFlowAim.accept(reply)));
        rotp.addons.twoh.client.env.EnvClient.source = rotp.addons.twoh.client.env.EnvSync::zones;
        rotp.addons.twoh.realm.RealmReach.clientArena = rotp.addons.twoh.client.realm.HeavenRealmState::unboundArena;
        event.enqueueWork(() -> {
            AddonPlayerAnimations.register(TheWorldOverHeavenAddon.id("ascension"), AscensionFx::userAnimation);
            // after the cast poses: the new Stand may flare up as Peerless in Heaven at once
            AddonStandAnimations.register(TheWorldOverHeavenAddon.id("awakening"), -1, AscensionFx::standAnimation);
            BuiltInRegistries.ITEM.getOptional(DIARY).ifPresent(diary -> ItemProperties.register(diary,
                    SOULS_PROPERTY, (stack, level, entity, seed) -> SinnerSoulLedger.effective(stack) > 0 ? 1F : 0F));
            MarkerRenderer.registerMarkerRenderer(new TouchMarkRenderer(Minecraft.getInstance()));
            OwInput.renewSavedKeys();
            QuickWrites.from(QuickWrites.sources(OverwritePress.PRESS));
        });
    }

    // after the core has made its ability HUD
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        SoulHud.ensureAdded();
        OwHud.registerLayout();
        InPlaceHud.register(event);
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "ascension_flash"),
                AscensionFx::renderFlash);
        // under the realm's white-outs, which nothing of ours may cover (brief 8)
        try {
            event.registerBelow(REALM_WHITEOUT, OwHud.layerId(), OwHud::render);
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            LogOnce.warn(LogUtils.getLogger(), null,
                    "The realm's white-out layer is missing; the overwrite HUD is drawn on top", e);
            event.registerAboveAll(OwHud.layerId(), OwHud::render);
        }
    }

    private static final ResourceLocation REALM_WHITEOUT =
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "realm_whiteout");

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        DiaryVoice.tick();
        AscensionFx.tick();
        OwRequests.drain();
    }

    /** A respawn keeps what the server sends again; a dimension change drops the marks and the page (brief 11). */
    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level().dimension() != event.getNewPlayer().level().dimension()) {
            TwohClientState.dropMarks();
            OwState.changedDimension();
        }
        AscensionFx.reset();
    }

    /** An ascension goes by the numbers of entities in this level. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            AscensionFx.reset();
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !AscensionFx.overPack()) {
            AscensionFx.renderWorld(event.getPoseStack(), event.getCamera(),
                    event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        DiaryVoice.onSoundPlayed(event.getSound());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TwohClientState.reset();
        OwState.reset();
        OwRows.clear();
        OwRows.rules(OverwriteAvailability.Rules.DEFAULT);
        OwCells.reset();
        TwohClientHooksImpl.reset();
        rotp.addons.twoh.client.overwrite.RacePageState.reset();
        DiaryVoice.reset();
        DiaryOpener.reset();
        AscensionFx.reset();
    }
}
