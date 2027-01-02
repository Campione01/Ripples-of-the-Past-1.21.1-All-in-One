package rotp.addons.twoh.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import rotp.addons.twoh.client.canonfx.armament.ArmamentFx;
import rotp.addons.twoh.client.canonfx.bend.MarkFx;
import rotp.addons.twoh.client.canonfx.blink.StandBlinkFx;
import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;
import rotp.addons.twoh.client.diary.DiaryOpener;
import rotp.addons.twoh.client.diary.DiaryState;
import rotp.addons.twoh.client.diary.DiaryVoice;
import rotp.addons.twoh.client.env.EnvSync;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.addons.twoh.client.fx.TimeInteractionFx;
import rotp.addons.twoh.client.hud.Armament;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.morph.ui.MorphRowState;
import rotp.addons.twoh.client.overwrite.BlackHoleForward;
import rotp.addons.twoh.client.overwrite.BlackHoleText;
import rotp.addons.twoh.client.overwrite.CanonForward;
import rotp.addons.twoh.client.overwrite.ConversionCarrierView;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.ItemPricing;
import rotp.addons.twoh.client.overwrite.MarkToggle;
import rotp.addons.twoh.client.overwrite.EnchantmentChoice;
import rotp.addons.twoh.client.overwrite.OwCells;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.CrosshairKind;
import rotp.addons.twoh.client.overwrite.OwCodes.DeadCategory;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwPrefs;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.RacePageState;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.RealmSize;
import rotp.addons.twoh.client.overwrite.StartRefusal;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.WorldPricing;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.inplace.OverwritePress;
import rotp.addons.twoh.client.overwrite.inplace.QuickStrip;
import rotp.addons.twoh.client.overwrite.inplace.TargetLines;
import rotp.addons.twoh.client.overwrite.page.PageLines;
import rotp.addons.twoh.client.overwrite.page.PageRenewal;
import rotp.addons.twoh.client.overwrite.page.StandIcons;
import rotp.addons.twoh.client.overwrite.page.StandOps;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.client.overwrite.past.KnownPast;
import rotp.addons.twoh.client.overwrite.past.PastSentences;
import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;
import rotp.addons.twoh.client.overwrite.quick.QuickWrites;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.client.overwrite.race.RaceStore;
import rotp.addons.twoh.client.realm.HeavenRealmReceiver;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.addons.twoh.net.AscensionFxPayload;
import rotp.addons.twoh.net.AuraArmorPayload;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.addons.twoh.net.ConversionCarrierPayload;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.net.DiaryCuePayload;
import rotp.addons.twoh.net.DiaryStatusPayload;
import rotp.addons.twoh.net.FormKindsPayload;
import rotp.addons.twoh.net.GrabBlinkPositionPayload;
import rotp.addons.twoh.net.GrabInPlacePayload;
import rotp.addons.twoh.net.InitialMarkFxPayload;
import rotp.addons.twoh.net.ItemPicture;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteCellPayloads;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteCreatablePayload;
import rotp.addons.twoh.net.OverwriteDefsPayload;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteZoneStopPayload;
import rotp.addons.twoh.net.OverwritesPayload;
import rotp.addons.twoh.net.PastPayloads;
import rotp.addons.twoh.net.PressUnderWay;
import rotp.addons.twoh.net.ProjectileStasisPayload;
import rotp.addons.twoh.net.RaceOverwritePayloads;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmRadiusPayload;
import rotp.addons.twoh.net.ScarcityPayload;
import rotp.addons.twoh.net.SelfOverwritePayload;
import rotp.addons.twoh.net.SlotPricesPayload;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.addons.twoh.net.StandFullPowerPayload;
import rotp.addons.twoh.net.TouchMarksPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.TrueHitPayload;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.net.WorldZonesPayload;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.block.ChunkLooks;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOrder;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload;
import rotp.addons.twoh.worldrules.WorldRulePreview;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.world.DimensionNames;
import rotp.core.client.input.InputHandler;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.mod.LogOnce;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The client side of the add-on's payloads and of opening the diary: the only class that reads the backend's payload
 * records, so a change in them stays here. Everything runs on the render thread. The overwrite's records are the
 * backend's v2 wire (overwrite_page and its update with the B42 traces, and at version 8 the marked Stands), mapped
 * here into the client's own model (OwModel, OwState).
 */
final class TwohClientHooksImpl implements TwohClientHooks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WIRE_VERSION = 8;
    private static final ResourceLocation FORBID = rotp.addons.twoh.TheWorldOverHeavenAddon.id("will_forbid");
    private static final ResourceLocation FORM = rotp.addons.twoh.TheWorldOverHeavenAddon.id("form");
    private static final ResourceLocation ENCHANT = rotp.addons.twoh.TheWorldOverHeavenAddon.id("item_enchant");

    // the synced catalogue as the server's shared classes read it: availability and world prices
    private static List<OverwriteOperationDefinition> definitions = List.of();
    private static OverwriteAvailability.Rules rules = OverwriteAvailability.Rules.DEFAULT;
    private static Map<ResourceLocation, WorldRuleViews.PriceDefinition> worldPrices = Map.of();
    /** What the prices of world rules go by besides the rule, as the page last told it: he is in his own Heaven, the settings. */
    private static boolean inOwnHeaven;
    private static final WorldRuleViews.PricingSettings USUAL_PRICING = new WorldRuleViews.PricingSettings(0.1, 1.0);
    private static WorldRuleViews.PricingSettings pricing = USUAL_PRICING;
    private static final PressUnderWay TOUCH = new PressUnderWay();
    /** This session's Stand rows by index, kept after a row goes so a late TARGET_LOST can still name it. */
    private static final Map<Integer, Component> STAND_NAMES = new HashMap<>();

    TwohClientHooksImpl() {
        OwRequests.install(new Sender());
        OwRequests.installClock(TwohClientHooksImpl::now);
        OwQuotes.install(new QuoteWire());
        PageRenewal.install(nonce -> {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection == null || !connection.hasChannel(OverwriteClientPayloads.PageRenew.TYPE)) {
                return false;
            }
            PacketDistributor.sendToServer(new OverwriteClientPayloads.PageRenew(nonce));
            return true;
        });
        OwQuotes.quotable(TwohClientHooksImpl::quotable);
        OwCells.install((kind, row) -> {
            var page = OwState.page();
            var connection = Minecraft.getInstance().getConnection();
            if (page == null || connection == null || !connection.hasChannel(OverwriteCellPayloads.Watch.TYPE)) return;
            PacketDistributor.sendToServer(new OverwriteCellPayloads.Watch(page.nonce(), wireRef(kind, row)));
        });
        OwPricing.install(new Pricer());
        ItemPricing.install(new ItemPricer());
        WorldPricing.install(new WorldPricer());
        // optional v1 channel (round 36): a server without it leaves the editor on the definitions' bounds
        rotp.addons.twoh.client.overwrite.AttrCatalogue.install((nonce, requestId, kind, row) -> {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection == null
                    || !connection.hasChannel(rotp.addons.twoh.net.AttributeEditorPayloads.Query.TYPE)) {
                return false;
            }
            PacketDistributor.sendToServer(new rotp.addons.twoh.net.AttributeEditorPayloads.Query(nonce, requestId,
                    wireRef(kind, row)));
            return true;
        });
        KnownPast.install((nonce, requestId, kind, row, whole) -> {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection != null && connection.hasChannel(PastPayloads.Query.TYPE)) {
                PacketDistributor.sendToServer(new PastPayloads.Query(nonce, requestId, wireRef(kind, row), whole));
            }
        });
    }

    /** Leaving a server: what it has told goes, and the next one tells its own as he joins. */
    static void reset() {
        definitions = List.of();
        rules = OverwriteAvailability.Rules.DEFAULT;
        worldPrices = Map.of();
        inOwnHeaven = false;
        pricing = USUAL_PRICING;
        TOUCH.forget();
        STAND_NAMES.clear();
    }

    @Override
    public void overwritePast(PastPayloads.Past payload) {
        onMain(() -> {
            if (Minecraft.getInstance().player != null) {
                KnownPast.accept(payload, Minecraft.getInstance().player.getUUID());
            }
        });
    }

    @Override
    public void overwriteAttributeCatalogue(rotp.addons.twoh.net.AttributeEditorPayloads.Catalogue payload) {
        onMain(() -> rotp.addons.twoh.client.overwrite.AttrCatalogue.accept(payload));
    }

    @Override
    public void overwriteAttributeChange(rotp.addons.twoh.net.AttributeEditorPayloads.Change payload) {
        onMain(() -> rotp.addons.twoh.client.overwrite.fx.AttrChangeFx.play(payload));
    }

    @Override
    public void individualTimeState(rotp.addons.twoh.net.IndividualTimePayload payload) {
        onMain(() -> rotp.addons.twoh.client.overwrite.fx.IndividualTimeFx.accept(payload.entityId(),
                payload.identity(), payload.nominalRate(), payload.active(), payload.expiresAt()));
    }

    private static void onMain(Runnable task) {
        Minecraft.getInstance().execute(task);
    }

    private static long now() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.getGameTime() : 0L;
    }

    // ---------------------------------------------------------------------------------------------- existing
    @Override
    public void soulEnergy(SoulEnergyPayload payload) {
        onMain(() -> TwohClientState.acceptSoulEnergy(payload.value(), payload.delta()));
    }

    @Override
    public void touchMarks(TouchMarksPayload payload) {
        onMain(() -> TwohClientState.acceptTouchMarks(payload.entityIds(), payload.expiryGameTimes()));
    }

    /**
     * Server brief 19.4: every touch_marks carries the mark toggle; the marks themselves, with whether an assignment
     * waits on each and whether it carries a realm-bound state, go to the overhead marks directly.
     */
    @Override
    public void touchMarks(TouchMarksV2Payload payload) {
        onMain(() -> {
            MarkToggle.received(payload.marksEnabled());
            TwohClientState.acceptMarks(payload);
        });
    }

    /** The mark_toggle ability's icon on this client (the backend's MarkToggleAbility#getSpriteName asks here). */
    @Override
    public boolean marksEnabled() {
        return MarkToggle.enabled();
    }

    @Override
    public void ascensionFx(AscensionFxPayload payload) {
        onMain(() -> AscensionFx.start(payload.userId(), payload.standId(), payload.startGameTime(),
                payload.durationTicks(), payload.rite()));
    }

    @Override
    public void openDiary(Player player, InteractionHand hand) {
        onMain(() -> DiaryOpener.open(player, hand));
    }

    /** Called inside the core's key handling on this thread: the key it just pressed must be read now. */
    @Override
    public void quickWheel(LivingEntity user) {
        if (user == Minecraft.getInstance().player) {
            QuickStrip.pressed(InputHandler.lastActionKey);
        }
    }

    @Override
    public void overwriteKey(LivingEntity user) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player != null && user == player) {
            // the core sends the packet right after this call, and the network thread keeps the order it is given
            var network = player.connection.getConnection().channel().eventLoop();
            TOUCH.made(OverwritePress.PRESS.key(OwState.speaking()),
                    gone -> minecraft.tell(() -> network.execute(gone)));
        }
    }

    @Override
    public TouchPress touchPress(LivingEntity user) {
        TouchPress pressed = TOUCH.read();
        return pressed != null ? pressed : TwohClientHooks.super.touchPress(user);
    }

    @Override
    public void slotPrices(SlotPricesPayload payload) {
        onMain(() -> QuickWrites.answered(payload));
    }

    @Override
    public boolean speaking(LivingEntity user) {
        return user == Minecraft.getInstance().player && OwState.speaking();
    }

    /**
     * ADDENDUM-56: the server's snapshot of his diary, sent whenever he uses it; kept for the pages, and the book opened
     * when the server asks (it refused the rite for the friend or the phrases, which the client cannot judge).
     */
    @Override
    public void diaryStatus(DiaryStatusPayload payload) {
        onMain(() -> {
            if (DiaryState.accept(payload)) {
                DiaryOpener.openAsked(payload.hand());
            }
        });
    }

    /** Backend 11.4: the server cued the notes of a progress he reached; they join the diary's queue, book open or shut. */
    @Override
    public void diaryCue(DiaryCuePayload payload) {
        List<Integer> notes = List.copyOf(payload.notes());
        onMain(() -> DiaryVoice.cue(notes));
    }

    /**
     * Backend 12.2 and ADDENDUM-50 3.4: the Saint's Corpse parts he has, for the pips beside the soul count; at full
     * power, his rifts. The workspace's own state keeps it too.
     */
    @Override
    public void corpsePower(CorpsePowerPayload payload) {
        onMain(() -> {
            TwohClientState.acceptCorpsePower(payload);
            CorpsePower.accept(payload.parts(), payload.fullPower(), payload.partMask());
            CanonForward.corpse(payload.fullPower(), CanonForward.STATE);
        });
    }

    /**
     * ADDENDUM-50 section 4: a holder's Heaven Armament: its picture (the effects lane's ArmamentFx) for everyone, and
     * for the local player the HUD's icon.
     */
    @Override
    public void armament(ArmamentPayload payload) {
        onMain(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            long now = now();
            if (minecraft.level != null) {
                ArmamentFx.accept(payload.userEntityId(), payload.active(), payload.permanent(),
                        payload.remainingTicks(), now);
                TwohCastPoses.armament(payload, minecraft.level);
            }
            Armament.accept(payload.userEntityId(), payload.active(), payload.permanent(), payload.remainingTicks(), now);
        });
    }

    @Override
    public void annihilation(AnnihilationPayload payload) {
        onMain(() -> rotp.addons.twoh.client.overwrite.fx.EraseFx.accept(payload));
    }

    @Override
    public void trueHit(TrueHitPayload payload) {
        onMain(() -> TrueHitFx.accept(payload.x(), payload.y(), payload.z(), payload.scale()));
    }

    @Override
    public void grabBlinkPosition(GrabBlinkPositionPayload payload) {
        onMain(() -> {
            var level = Minecraft.getInstance().level;
            if (level != null && level.getEntity(payload.entityId()) instanceof LivingEntity entity) {
                if (entity instanceof StandEntity stand) {
                    StandBlinkFx.accept(new StandBlinkFx.Event(stand.getId(), stand.position(), payload.position()));
                }
                payload.apply(entity);
            }
        });
    }

    @Override
    public void grabInPlace(GrabInPlacePayload payload) {
        onMain(() -> {
            var level = Minecraft.getInstance().level;
            if (level != null && level.getEntity(payload.targetId()) instanceof LivingEntity target) {
                payload.apply(target);
            }
        });
    }

    @Override
    public void conversionCarrier(Player viewer, ConversionCarrierPayload payload) {
        onMain(() -> ConversionCarrierView.accept(viewer, payload));
    }

    @Override
    public void placedLooks(LevelChunk chunk, ChunkLooks before, ChunkLooks now) {
        PlacedLooks.changed(chunk, before, now);
    }

    @Override
    public void morphSpecies(rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesPayload payload) {
        onMain(() -> rotp.addons.twoh.client.morph.MorphClientState.accept(payload));
    }

    @Override
    public void morphAbilityEffect(rotp.addons.twoh.net.MorphAbilityPayload.Effect payload) {
        onMain(() -> rotp.addons.twoh.client.morph.MorphAbilityFx.accept(payload));
    }

    /** ADDENDUM-61 3: his two morph ability slots and the server's flag, for the skill bar's morph row. */
    @Override
    public void morphAbilityState(rotp.addons.twoh.net.MorphAbilityPayload.State payload) {
        MorphRowState.Slot primary = morphSlot(payload.primary());
        MorphRowState.Slot secondary = morphSlot(payload.secondary());
        boolean usable = payload.usable();
        onMain(() -> MorphRowState.accept(primary, secondary, usable, now()));
    }

    @Nullable
    private static MorphRowState.Slot morphSlot(@Nullable rotp.addons.twoh.net.MorphAbilityPayload.Slot slot) {
        return slot == null ? null : new MorphRowState.Slot(slot.abilityId(), slot.remainingTicks(), slot.cooldownTicks());
    }

    @Override
    public void projectileStasis(ProjectileStasisPayload payload) {
        onMain(() -> ProjectileStasisClient.accept(payload));
    }

    /** C8: the server's own overtime and Heaven choices (at login, on respawn and after each change). */
    @Override
    public void overwritePrefsState(rotp.addons.twoh.net.OverwritePrefsStatePayload payload) {
        onMain(() -> {
            rotp.addons.twoh.client.overwrite.page.PrefsPanel.serverState(payload.autoOvertime(),
                    payload.autoRealmOvertime());
            OwPrefs.acceptHolds(payload.holds());
        });
    }

    /** The black hole's terrain debris (black_hole_debris v1): into the view the opaque stage draws. */
    @Override
    public void blackHoleDebris(rotp.addons.twoh.net.BlackHoleDebrisPayload payload) {
        onMain(() -> rotp.addons.twoh.client.blackhole.BlackHoleDebrisClient.accept(payload));
    }

    /** ADDENDUM-62 A: the time-flow editor's limits, quote and fields. */
    @Override
    public void timeFlow(rotp.addons.twoh.timeflow.TimeFlowPayloads.StatePart payload) {
        onMain(() -> rotp.addons.twoh.client.overwrite.timeflow.TimeFlowClient.accept(payload));
    }

    /** ADDENDUM-53: every operation's limits for this holder, what each part relaxes, and the thresholds. */
    @Override
    public void corpseLimits(CorpseLimitsPayload payload) {
        onMain(() -> {
            if (!payload.equals(OwState.corpseLimits())) OwQuotes.invalidate();
            OwState.acceptCorpseLimits(payload);
            CorpseLimitText.accept(payload.operations());
        });
    }

    /** ADDENDUM-57: the race details of the page's target (race-details-3). */
    @Override
    public void raceDetails(RaceOverwritePayloads.Details payload) {
        OwCodes.TargetKind kind = kind(payload.target().kind());
        int row = row(payload.target());
        onMain(() -> {
            RacePageState.accept(payload);
            RaceStore.acceptDetails(payload.nonce(), kind, row, raceDetails(payload.data(), raceBody(payload.target())));
        });
    }

    /** Whose details these are, if he is here: they are asked for oneself or for a mark. */
    @Nullable
    private static Entity raceBody(OverwriteWire.TargetRef target) {
        Minecraft minecraft = Minecraft.getInstance();
        if (target.kind() == OverwriteWire.TargetKind.SELF) return minecraft.player;
        var page = OwState.page();
        return page == null || minecraft.level == null ? null
                : page.mark(target.row()).map(mark -> minecraft.level.getEntity(mark.entityId())).orElse(null);
    }

    /** ADDENDUM-57: a quote for the page's target, or the answer to a write on it. */
    @Override
    public void raceStatus(RaceOverwritePayloads.Status payload) {
        RaceModel.Quote quote = new RaceModel.Quote(RaceModel.Phase.valueOf(payload.phase().name()),
                RaceModel.Code.valueOf(payload.code().name()), payload.souls(), payload.affordable(), payload.archived(),
                payload.beneficial(), fields(payload.values()));
        OwCodes.TargetKind kind = kind(payload.target().kind());
        int row = row(payload.target());
        onMain(() -> {
            RacePageState.accept(payload);
            RaceStore.acceptQuote(payload.nonce(), kind, row, quote);
        });
    }

    /**
     * race-details-4 in the page's shape: the powers it holds and their live
     * trainings, the races it may become, the reader's kept-aside trainings, its weaknesses, the
     * reader's own writes he may restore, and each occupied Stand slot (standSlots: slot, power, xp, resolve and the
     * moves with their trainingKey, percent and writable, named here by moveName).
     */
    private static RaceModel.Details raceDetails(RaceJobs.TargetData data, @Nullable Entity body) {
        List<RaceModel.Archive> archives = new ArrayList<>();
        for (RaceJobs.Archive a : data.archives()) {
            archives.add(new RaceModel.Archive(a.power(), fields(a.values())));
        }
        List<RaceModel.Weakness> weaknesses = new ArrayList<>();
        for (RaceWeaknesses.Entry e : data.weaknesses()) {
            List<RaceModel.Grade> grades = new ArrayList<>();
            e.grades().forEach(gr -> grades.add(new RaceModel.Grade(gr.id(), gr.name())));
            weaknesses.add(new RaceModel.Weakness(e.id(), e.name(), grades, e.current()));
        }
        List<RaceModel.Edit> restores = new ArrayList<>();
        for (RaceJobs.Edit edit : data.restores()) {
            RaceModel.Edit mapped = switch (edit) {
                case RaceJobs.RestoreTraining r -> new RaceModel.RestoreTraining(
                        RaceModel.Operation.valueOf(r.operation().name()));
                case RaceJobs.RestoreRace r -> new RaceModel.RestoreRace();
                case RaceJobs.RestoreWeakness r -> new RaceModel.RestoreWeakness(r.weakness());
                default -> null;
            };
            if (mapped != null) {
                restores.add(mapped);
            }
        }
        List<RaceModel.StandSlot> stands = new ArrayList<>();
        for (RaceJobs.StandTraining s : data.standSlots()) {
            StandPower power = body instanceof LivingEntity user ? StandSlots.power(user, s.slot()) : null;
            boolean known = power != null && power.getPowerType() != null && power.getPowerType().getId().equals(s.power());
            List<RaceModel.Skill> skills = new ArrayList<>();
            for (RaceJobs.AbilityTraining a : s.abilities()) {
                skills.add(new RaceModel.Skill(a.ability(), a.trainingKey(), moveName(known ? power : null, s.power(), a),
                        a.percent(), a.writable()));
            }
            stands.add(new RaceModel.StandSlot(s.slot(), s.power(), s.xp(), s.resolve() == null ? null
                    : new RaceModel.Resolve(s.resolve().level(), s.resolve().gaugePercent()), skills));
        }
        Map<ResourceLocation, Map<RaceModel.Field, Double>> trainings = new HashMap<>();
        data.trainings().forEach((power, values) -> trainings.put(power, fields(values)));
        return new RaceModel.Details(data.current(), data.held(), List.copyOf(data.destinations()), archives, weaknesses,
                restores, trainings, data.along(), stands);
    }

    /**
     * A move's name as its user's own skill bar has it, in the look he wears; in its Stand's first look when this client
     * does not have him. How long another's time stop lasts is only known from the server.
     */
    private static Component moveName(@Nullable StandPower user, ResourceLocation stand, RaceJobs.AbilityTraining row) {
        boolean stopsTime = row.timeStopTicks() > 0;
        String seconds = String.format(Locale.ROOT, "%.2f", row.timeStopTicks() / 20F);
        if (user != null && user.getMoveset().getAbility(row.ability()) instanceof Ability move) {
            Component name = move.getName(user);
            return stopsTime && name.getContents() instanceof TranslatableContents text && text.getArgs().length == 1
                    ? Component.translatable(text.getKey(), seconds) : name;
        }
        StandType type = StandType.fromId(stand);
        Ability move = type != null ? type.getBaseMoveset().getAbility(row.ability()) : null;
        if (move == null) return Component.literal(row.ability());
        StandSkin look = StandSkinsLoader.getInstance().getDefaultSkin(stand);
        Object[] numbers = stopsTime ? new Object[]{seconds} : new Object[0];
        return look != null ? look.translatable(move.getTranslationKey(), numbers)
                : Component.translatable(move.getTranslationKey(), numbers);
    }

    private static Map<RaceModel.Field, Double> fields(Map<RaceOrder.Field, Double> values) {
        Map<RaceModel.Field, Double> out = new EnumMap<>(RaceModel.Field.class);
        values.forEach((f, v) -> out.put(RaceModel.Field.valueOf(f.name()), v));
        return out;
    }

    private static Map<RaceOrder.Field, Double> wireFields(Map<RaceModel.Field, Double> values) {
        Map<RaceOrder.Field, Double> out = new EnumMap<>(RaceOrder.Field.class);
        values.forEach((f, v) -> out.put(RaceOrder.Field.valueOf(f.name()), v));
        return out;
    }

    /** The page's edit as the race lane's RaceJobs.Edit. */
    static RaceJobs.Edit raceEdit(RaceModel.Edit edit) {
        return switch (edit) {
            case RaceModel.Train t -> new RaceJobs.Train(new RaceOrder(RaceOrder.Operation.valueOf(t.operation().name()),
                    t.powerId(), t.slot(), t.ability(), wireFields(t.values())));
            case RaceModel.Swap s -> new RaceJobs.Swap(new RaceChange.Order(s.expected(), s.destination(),
                    s.fullVampire(), s.pillarStage(), PillarmanMode.values()[s.mode()], s.permanent(), s.alone()));
            case RaceModel.Suppress s -> new RaceJobs.Suppress(new RaceWeaknesses.Order(s.weakness(), s.grade(), s.permanent()));
            case RaceModel.RestoreTraining r -> new RaceJobs.RestoreTraining(
                    RaceOrder.Operation.valueOf(r.operation().name()));
            case RaceModel.RestoreRace r -> new RaceJobs.RestoreRace();
            case RaceModel.RestoreWeakness r -> new RaceJobs.RestoreWeakness(r.weakness());
        };
    }

    // ---------------------------------------------------------------------------------------------- target rows
    /** The wire's kind as the page names it: both hands are its HELD (row 0 the main hand, 1 the off hand). */
    static OwCodes.TargetKind kind(OverwriteWire.TargetKind kind) {
        return switch (kind) {
            case HELD_MAIN, HELD_OFF -> OwCodes.TargetKind.HELD;
            default -> OwCodes.parse(OwCodes.TargetKind.class, kind.name(), OwCodes.TargetKind.NONE);
        };
    }

    static int row(OverwriteWire.TargetRef ref) {
        return switch (ref.kind()) {
            case HELD_MAIN -> 0;
            case HELD_OFF -> 1;
            default -> ref.row();
        };
    }

    /** A page row as the wire's TargetRef: only a mark, a dead or a Stand row carries a row index; the rest carry -1. */
    static OverwriteWire.TargetRef wireRef(OwCodes.TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.MARK, row);
            case DEAD -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.DEAD, row);
            case STAND -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.STAND, row);
            case CELL -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.CELL, row);
            // a world effect's row (main's R8: TargetRef(WORLD, effectIndex)); rules, restores and time flow send -1
            case WORLD -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.WORLD, row);
            case HELD -> new OverwriteWire.TargetRef(row == 1 ? OverwriteWire.TargetKind.HELD_OFF
                    : OverwriteWire.TargetKind.HELD_MAIN, -1);
            default -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.valueOf(kind.name()), -1);
        };
    }

    /**
     * ADDENDUM-60: his Heaven size (rotp_twoh:realm_radius version 2; 0 on the wire is max), his limit, the parts he
     * has absorbed and the least he may set (the fourth field, realmRadiusMin), for the World tab. Sent at login,
     * respawn, after each change of his and when the minimum, the limit or the parts move.
     */
    @Override
    public void realmRadius(RealmRadiusPayload payload) {
        int setting = RealmSize.fromWire(payload.preferredRadius());
        onMain(() -> RealmSize.accept(setting, payload.maxRadius(), payload.minRadius()));
    }

    /** Backend 12.8: another holder's full-power bit, for the rifts at his feet (CANON-FX 3.7). */
    @Override
    public void standFullPower(StandFullPowerPayload payload) {
        onMain(() -> CanonForward.standFullPower(payload.userEntityId(), payload.fullPower(), CanonForward.STATE));
    }

    /** The dimension's zones: the area-scope ones go to the rifts on the ground (CANON-FX 3.7). */
    @Override
    public void worldZones(WorldZonesPayload payload) {
        List<CanonForward.Zone> zones = new ArrayList<>(payload.zones().size());
        for (OverwriteWire.WorldZone z : payload.zones()) {
            zones.add(new CanonForward.Zone(z.id(), z.scope() != null ? z.scope().name() : null, z.center(),
                    z.radius()));
        }
        onMain(() -> CanonForward.zones(zones, CanonForward.STATE));
    }

    // ---------------------------------------------------------------------------------------------- catalogue
    @Override
    public void overwriteDefs(OverwriteDefsPayload payload) {
        onMain(() -> {
            OverwritePress.PRESS.choose(TouchPress.NO_SLOT);
            definitions = List.copyOf(payload.operations());
            rules = payload.rules();
            OwRows.rules(rules);
            Map<ResourceLocation, WorldRuleViews.PriceDefinition> prices = new HashMap<>();
            for (WorldRuleViews.PriceDefinition p : payload.priceDefinitions()) {
                prices.put(p.rule(), p);
            }
            worldPrices = prices;
            List<OwModel.OpDef> ops = new ArrayList<>();
            for (int i = 0; i < definitions.size(); i++) {
                OverwriteOperationDefinition op = definitions.get(i);
                OverwriteOperationDefinition.Magnitude m = op.magnitude();
                OwModel.Magnitude magnitude = m != null
                        ? new OwModel.Magnitude(m.min(), m.max(), m.step(), m.defaultValue(),
                                BodySize.unitFor(op.id(), m.unit())) : null;
                List<OwModel.Option> options = new ArrayList<>();
                for (String o : op.options()) {
                    options.add(new OwModel.Option(o, op.handler() == OverwriteOperationDefinition.Handler.EXTERNAL
                            ? Component.translatableWithFallback(op.nameKey() + ".option." + o, o) : optionName(op.id(), o)));
                }
                ops.add(new OwModel.OpDef(i, op.id(), OwCodes.parse(Group.class, op.group(), Group.VITAL),
                        OwCodes.parse(Kind.class, op.kind().name(), Kind.EVENT), OwRows.targetBits(op), magnitude,
                        options, shapeNames(op), op));
            }
            OwState.acceptDefs(new OwModel.Defs(WIRE_VERSION, ops, payload.catalogRevision(), payload.operationRevision()));
            WorldModel.acceptDefs(worldRules(payload.worldRules()));
            OwItems.acceptRules(payload.itemRules() != null ? rules(payload.itemRules()) : OwItems.Rules.EMPTY);
            OwState.acceptDisabled(!payload.rules().enabled());
        });
    }

    @Override
    public void formKinds(FormKindsPayload payload) {
        onMain(() -> OwState.acceptFormKinds(payload));
    }

    /** The catalogue's shapes in its order, by their names (a request names a shape by its place in this list). */
    static List<String> shapeNames(OverwriteOperationDefinition op) {
        List<String> out = new ArrayList<>();
        for (OverwriteOperationDefinition.Shape s : op.shapes()) {
            out.add(s.name().toLowerCase(java.util.Locale.ROOT));
        }
        return out;
    }

    /**
     * An option's name: an effect's or an attribute's own name for its id, the operation's own key when it has one
     * (growth's adult and baby), else its key under overwrite.rotp_twoh.option.
     */
    private static Component optionName(ResourceLocation op, String option) {
        String part = rotp.addons.twoh.client.overwrite.CorpseOps.part(option);
        if (part != null) {
            // a Saint's Corpse part by its own name, whether or not the corpse's add-on is loaded
            return Component.translatableWithFallback("gui.rotp_twoh.corpse.part." + part, OwText.words(part));
        }
        ResourceLocation id = option.indexOf(':') > 0 ? ResourceLocation.tryParse(option) : null;
        MobEffect effect = id != null ? BuiltInRegistries.MOB_EFFECT.get(id) : null;
        if (effect != null) {
            return effect.getDisplayName();
        }
        if (id != null && BuiltInRegistries.ATTRIBUTE.containsKey(id)) {
            return rotp.addons.twoh.client.overwrite.AttrText.name(id);
        }
        String own = "overwrite.rotp_twoh.op." + op.getNamespace() + "." + op.getPath() + ".option." + option;
        return net.minecraft.locale.Language.getInstance().has(own) ? Component.translatable(own)
                : Component.translatableWithFallback("overwrite.rotp_twoh.option." + option, OwText.words(option));
    }

    private static int opIndex(ResourceLocation id) {
        for (int i = 0; i < definitions.size(); i++) {
            if (definitions.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private static Component opName(ResourceLocation id) {
        return Component.translatableWithFallback("overwrite.rotp_twoh.op." + id.getNamespace() + "." + id.getPath(),
                OwText.words(id.toString()));
    }

    private static Group group(int opIndex) {
        return OwState.defs().op(opIndex).map(OwModel.OpDef::group).orElse(Group.VITAL);
    }

    /** A refusal code of the server's as the page's; a threshold name is CORPSE_THRESHOLD. */
    private static StateCode state(@Nullable OverwriteAvailability.Code code) {
        return state(code, null);
    }

    private static StateCode state(@Nullable OverwriteAvailability.Code code, @Nullable String path) {
        if (code == null) {
            return StateCode.OK;
        }
        StateCode state = OwCodes.state(code.name(), path);
        return state != null ? state : StateCode.WRONG_TARGET;
    }

    // ---------------------------------------------------------------------------------------------- the page
    @Override
    public void overwritePage(OverwritePagePayload p) {
        onMain(() -> {
            if (!OwState.defs().matches(p.world())) return;
            boolean book = p.touch() == TouchPress.NO_FACTS;
            if (!book && !p.renewal() && !TargetLines.awaits(p.touch())) {
                // the server keeps one session, and this one has taken the place of theirs
                TargetLines.close();
                OwRequests.pageClose(p.nonce());
                return;
            }
            long now = now();
            OwRows.clear();
            List<OwModel.MarkRow> marks = new ArrayList<>();
            List<OwModel.MarkRow> held = new ArrayList<>();
            for (OverwriteWire.MarkRow m : p.marks()) {
                OwModel.MarkRow row = mark(m, now);
                if (row != null) {
                    (m.held() ? held : marks).add(row);
                }
            }
            List<OwModel.DeadRow> dead = new ArrayList<>();
            for (OverwriteWire.DeadRow d : p.dead()) {
                dead.add(dead(d, now));
            }
            OwRows.self(p.self());
            OwRows.realm(p.self().facts().insideOwnRealm(), p.world().pricing().realmCostFactor());
            OwModel.CrosshairRow crosshair = null;
            if (p.crosshair() != null) {
                OwRows.put(TargetKind.CROSSHAIR, -1, p.crosshair().facts().availability());
                crosshair = crosshair(p.crosshair());
                BlockPos pos = crosshair.pos();
                if (pos != null) {
                    OwRows.block(TargetKind.CROSSHAIR, -1, () -> Minecraft.getInstance().level == null
                            ? Blocks.AIR.defaultBlockState() : Minecraft.getInstance().level.getBlockState(pos));
                }
            }
            List<OwModel.StandRow> stands = new ArrayList<>();
            STAND_NAMES.clear();
            for (OverwriteWire.StandRow s : p.stands()) {
                OwModel.StandRow row = stand(s);
                if (row != null) {
                    stands.add(row);
                    STAND_NAMES.put(row.row(), row.standName());
                }
            }
            // a page that goes on with what its target became asks for all of its prices anew
            if (p.renewal() && p.initialRow().kind() == OverwriteWire.TargetKind.NONE) OwQuotes.renewed(p.nonce(), now);
            else OwQuotes.session(p.nonce());
            OwModel.Page page = new OwModel.Page(p.nonce(), p.expiresAt(), kind(p.initialRow().kind()),
                    row(p.initialRow()), marks, dead, crosshair, p.ownRealm(), selfName(p.self().snapshot()),
                    truth(p.self().snapshot()), ledger(p.authored()), processes(p.processes(), now), presets(p.presets()),
                    OverwritePress.PRESS.chosen(), p.souls(), stands, p.registered(),
                    p.restorable().stream().map(TwohClientHooksImpl::restorable).toList(), p.armedHoldSeconds(), held);
            acceptPricing(p.ownRealm(), p.world().pricing());
            WorldModel.acceptView(worldView(p.nonce(), p.world()));
            // H5-D2 part 2: a renewal replaces the open page's session in place and never opens a closed page
            OwModel.Page shown = OwState.page();
            if (p.renewal()) {
                OwState.renewed(shown != null ? shown.nonce() : null, p.nonce());
            }
            OwState.acceptPage(page, book && !p.renewal());
            if (!p.renewal()) OwCells.reset();
            PageRenewal.opened(p.nonce(), p.expiresAt());
            OwState.acceptPresets(page.presets(), latestDead(page));
            OwItems.acceptHeld(held(p.mainHand(), 0), held(p.offHand(), 1));
            if (!book && !p.renewal()) {
                PageLines touched = new PageLines(page);
                if (!TargetLines.open(touched)) {
                    touched.close();
                }
            }
        });
    }

    /** Each indexed list receives only the changed window and the row numbers to remove. */
    @Override
    public void overwritePageUpdate(OverwritePageUpdatePayload p) {
        onMain(() -> {
            OwModel.Page old = OwState.page();
            if (old == null || !OwModel.sameSession(old.nonce(), p.nonce()) || !OwState.defs().matches(p.world())) {
                return;
            }
            long now = now();
            Map<Integer, OwModel.MarkRow> marks = new LinkedHashMap<>();
            old.marks().forEach(m -> marks.put(m.row(), m));
            Map<Integer, OwModel.MarkRow> held = new LinkedHashMap<>();
            old.held().forEach(m -> held.put(m.row(), m));
            for (int removed : p.removedMarks()) {
                marks.remove(removed);
                held.remove(removed);
                OwRows.remove(TargetKind.MARK, removed);
                OwQuotes.invalidate(TargetKind.MARK, removed);
            }
            for (OverwriteWire.MarkRow m : p.marks()) {
                boolean wasTooFar = OwRows.tooFar(TargetKind.MARK, m.row());
                OwModel.MarkRow row = mark(m, now);
                if (row != null) {
                    var left = (m.held() ? marks : held).remove(row.row());
                    var shown = (m.held() ? held : marks).put(row.row(), row);
                    var before = shown != null ? shown : left;
                    boolean near = !OwRows.tooFar(TargetKind.MARK, row.row());
                    if (before != null && (before.erased() != row.erased() || before.restoreStatus() != row.restoreStatus())
                            || wasTooFar && near) {
                        OwQuotes.invalidate(TargetKind.MARK, row.row());
                    }
                    if (near && (wasTooFar || m.held())) RaceStore.nearAgain(old.nonce(), TargetKind.MARK, row.row(), now);
                }
            }
            Map<Integer, OwModel.DeadRow> dead = new LinkedHashMap<>();
            old.dead().forEach(d -> dead.put(d.row(), d));
            for (int removed : p.removedDead()) {
                dead.remove(removed);
                OwQuotes.invalidate(TargetKind.DEAD, removed);
            }
            for (OverwriteWire.DeadRow d : p.dead()) {
                dead.put(d.row(), dead(d, now));
            }
            Map<Integer, OverwriteWire.RegisteredRow> registered = new LinkedHashMap<>();
            old.registered().forEach(r -> registered.put(r.row(), r));
            p.removedRegistered().forEach(registered::remove);
            p.registered().forEach(r -> registered.put(r.row(), r));
            Map<Integer, OwModel.RestorableRow> restorable = new LinkedHashMap<>();
            old.restorable().forEach(r -> restorable.put(r.row(), r));
            for (int removed : p.removedRestorable()) {
                restorable.remove(removed);
                OwQuotes.invalidate(TargetKind.DEAD, removed);
            }
            for (var r : p.restorable()) {
                var row = restorable(r);
                var before = restorable.put(row.row(), row);
                if (before != null && (before.status() != row.status() || before.restorePrice() != row.restorePrice())) {
                    OwQuotes.invalidate(TargetKind.DEAD, row.row());
                }
            }
            List<OwModel.StandRow> stands = mergeStands(old.stands(), p.removedStands(), p.stands(),
                    TwohClientHooksImpl::stand);
            p.removedStands().forEach(row -> OwQuotes.invalidate(TargetKind.STAND, row));
            stands.forEach(s -> STAND_NAMES.put(s.row(), s.standName()));
            OwQuotes.pageChanged(now);
            OwRows.self(p.self());
            OwRows.realm(p.self().facts().insideOwnRealm(), p.world().pricing().realmCostFactor());
            OwModel.CrosshairRow crosshair = old.crosshair();
            if (crosshair != null && p.crosshair() != null) {
                OverwriteWire.CrosshairStatus c = p.crosshair();
                crosshair = new OwModel.CrosshairRow(crosshair.kind(), crosshair.name(), crosshair.pos(),
                        crosshair.entityId(), c.distance(), crosshair.reach(), c.present(), written(c.states()),
                        rowPending(c.pending()), null, crosshair.stack());
            }
            // the server renews the session on each accepted request and sends the new end with the update (v9)
            long expiresAt = p.expiresAt() > 0 ? p.expiresAt() : old.expiresAt();
            OwModel.Page page = new OwModel.Page(old.nonce(), expiresAt, old.openKind(), old.openRow(),
                    new ArrayList<>(marks.values()), new ArrayList<>(dead.values()), crosshair, p.ownRealm(),
                    old.selfName(), truth(p.self().snapshot()), p.replaceAuthored() ? ledger(p.authored()) : old.ledger(),
                    processes(p.processes(), now),
                    presets(p.presets()), OverwritePress.PRESS.chosen(), p.souls(), stands,
                    List.copyOf(registered.values()), List.copyOf(restorable.values()), p.armedHoldSeconds(),
                    List.copyOf(held.values()));
            acceptPricing(p.ownRealm(), p.world().pricing());
            WorldModel.acceptView(worldView(old.nonce(), p.world()));
            OwState.acceptPage(page, false);
            OwState.acceptPresets(page.presets(), latestDead(page));
            OwItems.acceptHeld(held(p.mainHand(), 0), held(p.offHand(), 1));
        });
    }

    /** The page with the quick-write chosen since it came. */
    private static OwModel.Page rebuild(OwModel.Page page, int armedHoldSeconds) {
        return new OwModel.Page(page.nonce(), page.expiresAt(), page.openKind(), page.openRow(), page.marks(),
                page.dead(), page.crosshair(), page.insideOwnRealm(), page.selfName(), page.self(), page.ledger(),
                page.processes(), page.presets(), OverwritePress.PRESS.chosen(), page.souls(), page.stands(), page.registered(),
                page.restorable(), armedHoldSeconds, page.held());
    }

    @Nullable
    private static OwModel.Pending rowPending(@Nullable OverwriteWire.Operation op) {
        return op != null && op.operationIndex() >= 0 ? new OwModel.Pending(op.operationIndex(), -1) : null;
    }

    private static Component selfName(OverwriteWire.LivingSnapshot self) {
        Player player = Minecraft.getInstance().player;
        return player != null ? player.getDisplayName() : self.name();
    }

    @Nullable
    private static OwModel.MarkRow mark(OverwriteWire.MarkRow m, long now) {
        // the user and his own Stand are never listed; he writes on himself through the Self tab
        if (m.entityId() >= 0 && TwohStands.isSelfOrOwnStand(m.entityId())) {
            return null;
        }
        OwRows.mark(m);
        // B42: a mark whose body went to another dimension is a trace (kind TRACE, entity id -1)
        OwModel.Trace trace = "TRACE".equals(m.kind()) && m.traceDimension().isPresent()
                ? new OwModel.Trace(m.traceDimension().get(), m.traceSeconds(), now, m.summonPrice()) : null;
        OverwriteWire.LivingSnapshot s = m.snapshot();
        return new OwModel.MarkRow(m.row(), m.entityId(), s.name(), s.type(), m.facts().player(),
                m.distance(), truth(s), rowPending(m.pending()), m.entityId() >= 0
                && TwohClientState.markRealmBound(m.entityId()), m.favorite(), trace, m.erased(), state(m.restoreStatus()));
    }

    private static OwModel.DeadRow dead(OverwriteWire.DeadRow d, long now) {
        DeadCategory category = switch (d.category()) {
            case FOLLOWER -> DeadCategory.FOLLOWER;
            case PLAYER -> DeadCategory.PLAYER;
            case GENERAL -> DeadCategory.OTHER;
        };
        OverwriteWire.DeadSnapshot s = d.snapshot();
        OwModel.Truth record = new OwModel.Truth((float) s.health(), (float) s.maxHealth(), Float.NaN, Float.NaN,
                Float.NaN, effects(s.effects()), s.standName() != null ? Component.literal(s.standName()) : null,
                s.ownerName() != null ? Component.literal(s.ownerName()) : null, -1, List.of());
        return new OwModel.DeadRow(d.row(), d.name(), d.type(), category, d.secondsAgo(), now,
                d.deathDimension(), d.deathPosition(), record, d.revivePrice(), state(d.status(), "revive"),
                rowPending(d.pending()), d.deathGameTime());
    }

    private static OwModel.RestorableRow restorable(OverwriteWire.RestorableRow r) {
        return new OwModel.RestorableRow(r.row(), r.name(), r.type(), r.dimension(), r.position(), r.restorePrice(),
                state(r.status()), null);
    }

    private static OwModel.CrosshairRow crosshair(OverwriteWire.CrosshairRow c) {
        return new OwModel.CrosshairRow(CrosshairKind.valueOf(c.kind().name()), c.name(), c.position(), c.entityId(),
                c.distance(), c.reachLimit(), c.present(), written(c.snapshot().states()), rowPending(c.pending()),
                null, held(c.snapshot().item(), -1));
    }

    /** A block's or object's truth: only what is written on it. */
    private static OwModel.Truth written(List<OverwriteWire.StateRow> states) {
        return new OwModel.Truth(Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, List.of(), null, null, -1,
                states(states));
    }

    /**
     * A marked Stand (the v8 page): its name as this client's Stand registry gives it (as a living row's Stand), the
     * server's when this client does not know the type; the user himself and his own Stand are never listed.
     */
    @Nullable
    static OwModel.StandRow stand(OverwriteWire.StandRow s) {
        // his own The World Over Heaven is sent on purpose since main's R7 (the Self tab's door to its awakening)
        if (s.standEntityId() >= 0 && TwohStands.isSelfOrOwnStand(s.standEntityId())
                && !StandOps.TWOH.equals(s.standId())) {
            return null;
        }
        return standRow(s, StandIcons.known(s.standId()) ? StandIcons.name(s.standId()) : null);
    }

    /** The wire's Stand row in the page's shape; {@code localName} is this client's name for its type, if it has one. */
    static OwModel.StandRow standRow(OverwriteWire.StandRow s, @Nullable Component localName) {
        Component name = localName != null ? localName : Component.empty().equals(s.standName())
                ? Component.literal(OwText.words(s.standId().toString())) : s.standName();
        return new OwModel.StandRow(s.row(), s.standEntityId(), s.standId(), name, s.userName(),
                Math.max(0, s.resolveLevel()), Math.max(0, s.maxResolveLevel()), s.summoned(),
                rowPending(s.assignment()), states(s.states()), s.markExpiresAt(), s.held());
    }

    /**
     * An update's Stand rows over the page's: the removed rows go, each row sent replaces its own or joins at the end,
     * and one this client does not list ({@code map} gives null: his own Stand) goes too.
     */
    static List<OwModel.StandRow> mergeStands(List<OwModel.StandRow> old, List<Integer> removed,
            List<OverwriteWire.StandRow> sent, java.util.function.Function<OverwriteWire.StandRow, OwModel.StandRow> map) {
        Map<Integer, OwModel.StandRow> rows = new LinkedHashMap<>();
        old.forEach(s -> rows.put(s.row(), s));
        removed.forEach(rows::remove);
        for (OverwriteWire.StandRow s : sent) {
            OwModel.StandRow row = map.apply(s);
            if (row != null) {
                rows.put(row.row(), row);
            }
            else {
                rows.remove(s.row());
            }
        }
        return new ArrayList<>(rows.values());
    }

    private static OwModel.Truth truth(OverwriteWire.LivingSnapshot s) {
        Component stand = s.standTypeId() != null ? StandIcons.name(s.standTypeId())
                : s.standName() != null ? Component.literal(s.standName()) : null;
        return new OwModel.Truth((float) s.health(), (float) s.maxHealth(), (float) s.armor(), (float) s.attack(),
                (float) s.speed(), effects(s.effects()), stand,
                s.ownerName() != null ? Component.literal(s.ownerName()) : null, s.soulValue(), states(s.states()),
                s.relations(), (float) s.absorption());
    }

    private static List<OwModel.EffectView> effects(List<OverwriteWire.Effect> wire) {
        List<OwModel.EffectView> out = new ArrayList<>();
        for (OverwriteWire.Effect e : wire) {
            out.add(new OwModel.EffectView(e.id(), e.amplifier()));
        }
        return out;
    }

    /**
     * Several bans stand on one being, so each says what it forbids. A look says what it shows, and of a being's past each
     * says what is told now.
     */
    private static Component stateName(ResourceLocation op, String option) {
        return op.equals(FORBID) && !option.isEmpty()
                ? Component.translatable("gui.rotp_twoh.page.ledger.at", opName(op), optionName(op, option))
                : op.equals(FORM) ? ConversionResult.read(option).map(Looks::label).orElseGet(() -> opName(op))
                : PastSentences.row(op, option).orElseGet(() -> opName(op));
    }

    private static Component stateName(ResourceLocation op, OverwriteWire.Operation order, String option) {
        if (order.result() != null) return Looks.label(shown(order.result()));
        var enchantments = op.equals(ENCHANT) ? EnchantmentChoice.registry() : null;
        var enchantment = enchantments == null ? null : enchantments.byId(order.optionIndex());
        return enchantment == null ? stateName(op, option)
                : Component.translatable("gui.rotp_twoh.page.ledger.at", opName(op), enchantment.description());
    }

    private static Component shown(OverwriteWire.ResultRef look) {
        int raw = look.registryIndex();
        return switch (look.kind()) {
            case BLOCK -> BuiltInRegistries.BLOCK.byId(raw).getName();
            case ITEM -> BuiltInRegistries.ITEM.byId(raw).getDescription();
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.byId(raw).getDescription();
        };
    }

    /** The states written on a target; only one TWOH exists, so the author is never shown (owner, 2026-11-26). */
    private static List<OwModel.StateRecord> states(List<OverwriteWire.StateRow> rows) {
        List<OwModel.StateRecord> out = new ArrayList<>();
        for (OverwriteWire.StateRow r : rows) {
            int op = r.parameters().operationIndex() >= 0 ? r.parameters().operationIndex() : opIndex(r.operation());
            int option = r.parameters().optionIndex();
            String chosen = OwState.defs().op(op).filter(def -> option >= 0 && option < def.options().size())
                    .map(def -> def.options().get(option).id()).orElse("");
            Component label = rotp.addons.twoh.client.overwrite.IndividualTime.is(r.operation())
                    ? rotp.addons.twoh.client.overwrite.IndividualTime.stateLabel(opName(r.operation()),
                            r.parameters().magnitude()) : stateName(r.operation(), r.parameters(), chosen);
            // the page's list of records says of which thing in the target each is, as his own list does
            out.add(new OwModel.StateRecord(r.index(), op, r.thing() == null ? label
                    : Component.translatable("gui.rotp_twoh.page.ledger.at", label, r.thing()), r.restorePrice(), r.realmBound(),
                    Math.max(0, r.expiresGameTime()), chosen, r.parameters().magnitude(), r.thing(), r.former()));
        }
        return out;
    }

    private static Component where(GlobalPos place) {
        BlockPos pos = place.pos();
        return Component.translatable("gui.rotp_twoh.page.where", DimensionNames.of(place.dimension().location()),
                pos.getX(), pos.getY(), pos.getZ());
    }

    private static List<OwModel.LedgerEntry> ledger(List<OverwriteWire.AuthoredState> wire) {
        List<OwModel.LedgerEntry> out = new ArrayList<>();
        for (OverwriteWire.AuthoredState a : wire) {
            out.add(new OwModel.LedgerEntry(a.id(), opIndex(a.operation()), a.target(),
                    a.place() == null ? null : where(a.place()), a.waiting()));
        }
        return out;
    }

    /**
     * A process: its operation's name, or its own key for one that is not an operation (the erasing fist); its upkeep
     * for the next second and how long it has run (the v7 wire's elapsedSeconds).
     */
    private static List<OwModel.ProcessEntry> processes(List<OverwriteWire.Process> wire, long receivedAt) {
        List<OwModel.ProcessEntry> out = new ArrayList<>();
        for (OverwriteWire.Process p : wire) {
            Component name = opIndex(p.kind()) >= 0 ? opName(p.kind())
                    : Component.translatableWithFallback("overwrite.rotp_twoh.process." + p.kind().getNamespace() + "."
                            + p.kind().getPath(), OwText.words(p.kind().toString()));
            out.add(new OwModel.ProcessEntry(p.id(), name, p.costPerSecond(), p.elapsedSeconds(), p.kind(),
                    p.remainingTicks(), receivedAt));
        }
        return out;
    }

    private static List<OwModel.Preset> presets(List<OverwriteWire.Preset> wire) {
        List<OwModel.Preset> out = new ArrayList<>();
        for (int slot = 0; slot < OverwriteWire.PRESET_SLOTS; slot++) {
            OwModel.Preset found = new OwModel.Preset(slot, -1, 0, -1);
            for (OverwriteWire.Preset p : wire) {
                if (p.slot() == slot) {
                    OverwriteWire.Operation op = p.operation();
                    var def = OwState.defs().op(op.operationIndex()).orElse(null);
                    var external = def != null && def.external() ? OwModel.ExternalPreset.from(def, op) : null;
                    if (def != null && def.external() && external == null) continue;
                    found = new OwModel.Preset(slot, op.operationIndex(), op.magnitude(), op.optionIndex(),
                            p.worldRule() != null ? order(p.worldRule()).withPermanent(op.permanent()) : null, op.positionInput(), external,
                            p.holdSeconds(), Math.max(0, op.shapeIndex()));
                }
            }
            out.add(found);
        }
        return out;
    }

    @Nullable
    private static OwState.LatestDead latestDead(OwModel.Page page) {
        return page.latestRevivable().map(row -> new OwState.LatestDead(row.name(), row.price())).orElse(null);
    }

    @Nullable
    private static OwItems.Held held(@Nullable OverwriteWire.ItemSnapshot h, int hand) {
        if (h == null) {
            return null;
        }
        List<OwModel.EffectView> enchantments = new ArrayList<>();
        for (OverwriteWire.Enchantment e : h.enchantments()) {
            enchantments.add(new OwModel.EffectView(e.id(), e.level()));
        }
        OverwriteWire.ItemProps p = h.props();
        OwItems.Props props = p == null ? OwItems.Props.NONE : new OwItems.Props(grant(p.aura()), grant(p.meal()),
                p.mealPaid(), p.originalMax(), p.extraDurability(), p.unbreakable(), p.unbreakablePrice(),
                p.neverConsumed(), List.copyOf(p.neverUses()), p.neverConsumedBase());
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return new OwItems.Held(h.name(), h.type(), h.count(), h.damage(), h.maxDamage(),
                h.rarity(), enchantments, h.scarcity(), rowPending(h.pending()), props,
                ItemPicture.stack(h, connection == null ? RegistryAccess.EMPTY : connection.registryAccess()));
    }

    private static OwItems.Rules rules(OverwriteWire.ItemRules r) {
        return new OwItems.Rules(rules(r.aura()), rules(r.meal()), r.maxSeconds(), r.maxPerItem(), r.permanentFactor(),
                r.durabilityFactor());
    }

    private static List<OwItems.Rule> rules(List<OverwriteWire.EffectRule> wire) {
        List<OwItems.Rule> out = new ArrayList<>();
        for (OverwriteWire.EffectRule e : wire) {
            out.add(new OwItems.Rule(e.effect(), e.maxLevel(), e.weight()));
        }
        return out;
    }

    @Nullable
    private static OwItems.Grant grant(@Nullable OverwriteWire.Grant g) {
        if (g == null) {
            return null;
        }
        List<OwItems.Effect> effects = new ArrayList<>();
        for (OverwriteWire.EffectChoice e : g.effects()) {
            effects.add(new OwItems.Effect(e.effect(), e.level()));
        }
        return new OwItems.Grant(effects, g.ticks(), g.remainingTicks());
    }

    @Override
    public void overwriteCells(OverwriteCellPayloads.Held held) {
        onMain(() -> OwCells.accept(new OwCells.Inside(held.nonce(), kind(held.holder().kind()), row(held.holder()),
                state(held.state(), kind(held.holder().kind()), -1), held.unopened(), held.whole(), held.free(),
                held.cells().stream().map(cell -> new OwCells.Row(cell.row(), cell.part(), cell.place(), held(cell.item(), 0),
                        state(cell.against(), TargetKind.CELL, -1))).toList())));
    }

    @Override
    public void overwriteQuotes(OverwriteQuotes.Reply r) {
        onMain(() -> OwQuotes.accept(r, r.quotes().stream().map(q -> state(q.status(),
                kind(q.selection().target().kind()), q.refusedOperation() >= 0 ? q.refusedOperation()
                        : q.selection().operation().operationIndex())).toList(), now()));
    }

    /** The quote request on the wire: each key as the same TargetRef and Operation an Arm of it sends. */
    static List<OverwriteQuotes.Selection> selections(List<OwQuotes.Key> keys) {
        List<OverwriteQuotes.Selection> out = new ArrayList<>(keys.size());
        for (OwQuotes.Key k : keys) {
            if (k.external() != null) {
                out.add(k.externalSelection());
                continue;
            }
            out.add(new OverwriteQuotes.Selection(wireRef(k.target(), k.row()), operation(k.target(), k.row(),
                    k.opIndex(), k.magnitude(), k.shape(), k.option(), k.permanent(), k.result() != null
                            ? formResult(k.result(), k.resultIndex(), k.resultCount(), k.answers()) : null, k.recordIndex(),
                    k.position(), k.secondRow()), k.edit() != null ? itemEdit(k.edit()) : null));
        }
        return out;
    }

    private static OverwriteWire.ItemEdit itemEdit(OwRequests.ItemEdit edit) {
        return new OverwriteWire.ItemEdit(edit.mode(), edit.effects().stream()
                .map(e -> new OverwriteWire.EffectChoice(e.effect(), e.level())).toList(), edit.ticks(),
                edit.permanent(), edit.removeGrant(), edit.extraDurability(), edit.unbreakable(), edit.neverConsumed());
    }

    /** A form's result as the wire's ResultRef: a count only for an item (a block or an entity is one). */
    static OverwriteWire.ResultRef formResult(OwCodes.FormKind kind, int registryIndex, int count, FormAnswers answers) {
        return new OverwriteWire.ResultRef(OverwriteWire.FormKind.valueOf(kind.name()), registryIndex,
                kind == OwCodes.FormKind.ITEM ? Math.max(1, count) : 1, answers);
    }

    /** Which rows the page asks the server to price, by the operation the row names. */
    static boolean quotable(OwQuotes.Key k) {
        return k.target() != TargetKind.NONE && k.opIndex() >= 0 && k.opIndex() < definitions.size()
                && OwQuotes.asks(OwState.page(), definitions.get(k.opIndex()), k);
    }

    /**
     * A refusal code in its context: the server's SPECIAL reads as a creation's refusal or as stand_proof, and an
     * individual time's ALREADY_EXISTS as its same rate.
     */
    static StateCode state(@Nullable OverwriteAvailability.Code code, TargetKind target, int opIndex) {
        String path = opIndex >= 0 && opIndex < definitions.size() ? definitions.get(opIndex).id().getPath() : null;
        if ("revive".equals(path)) return state(code, path);
        return OwCodes.inContext(state(code), target, path);
    }

    /** The optional quote channels are used only when negotiated in both directions. */
    private static final class QuoteWire implements OwQuotes.Wire {
        @Override
        public boolean ready() {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            return connection != null && connection.hasChannel(OverwriteQuotes.Request.TYPE)
                    && connection.hasChannel(OverwriteQuotes.Reply.TYPE);
        }

        @Override
        @Nullable
        public List<?> send(SessionNonce nonce, int requestId, List<OwQuotes.Key> keys) {
            try {
                List<OverwriteQuotes.Selection> selections = selections(keys);
                var request = OverwriteQuotes.Request.fitting(nonce, requestId, selections);
                PacketDistributor.sendToServer(request);
                return request.selections();
            } catch (IllegalArgumentException e) {
                LogOnce.debug(LOGGER, null, "A price request could not be written and is dropped", e);
                return null;
            }
        }
    }

    /** Canon 8: what this player can create now, and how many of each he made in the window. */
    @Override
    public void overwriteCreatable(OverwriteCreatablePayload p) {
        Map<Integer, Integer> created = new HashMap<>();
        for (OverwriteCreatablePayload.Entry e : p.items()) {
            created.put(e.item(), Math.max(0, e.createdInWindow()));
        }
        int minutes = p.windowMinutes();
        onMain(() -> OwItems.acceptCreatable(created, minutes));
    }

    @Override
    public void scarcity(ScarcityPayload p) {
        double[] blocks = p.blocks().stream().mapToDouble(Double::doubleValue).toArray();
        double[] items = p.items().stream().mapToDouble(Double::doubleValue).toArray();
        double[] entities = p.entityTypes().stream().mapToDouble(Double::doubleValue).toArray();
        onMain(() -> OwItems.acceptScarcity(blocks, items, entities));
    }

    // ---------------------------------------------------------------------------------------------- the HUD
    /**
     * The chosen quick-write and what a tap of X costs, for the chip (the server sends it after the page opens and after
     * every change). What it refused to keep flashes as a refusal.
     */
    @Override
    public void overwriteArmed(OverwriteArmedPayload p) {
        onMain(() -> {
            OverwritePress.PRESS.choose(p.presetSlot());
            OwState.acceptArmed(new OwModel.Armed(p.armed() != null ? p.armed().operationIndex() : -1, p.presetSlot(),
                    p.armedHoldSeconds()));
            OwModel.Page page = OwState.page();
            if (page != null) {
                OwModel.Page rebuilt = rebuild(page, p.armedHoldSeconds());
                OwState.acceptPage(rebuilt, false);
                OwState.acceptPresets(rebuilt.presets(), latestDead(rebuilt));
            }
            if (p.presets() != null) OwState.acceptPresets(presets(p.presets()), OwState.latestDead());
            OwState.acceptWorldPick(rotp.addons.twoh.client.overwrite.WorldPick.of(p.presetSlot(), p.total(),
                    OwState.presets()));
            long now = now();
            for (OverwriteWire.ArmSkip skip : p.skipped()) {
                StateCode code = state(skip.code(), kind(skip.target().kind()), -1);
                OwItems.acceptRefusal(new OwItems.Refusal(kind(skip.target().kind()), row(skip.target()),
                        code != StateCode.OK ? code : StateCode.WRONG_TARGET, now, null));
            }
        });
    }

    /** The charge: its entries' total and time while it runs; at its end each entry's result. */
    @Override
    public void overwriteCharge(OverwriteChargeV2Payload p) {
        onMain(() -> {
            switch (p.phase()) {
                case START, UPDATE -> {
                    if (StartRefusal.refusedAll(p.entries(), p.skipped())) {
                        OwState.startRefused(refusals(p));
                        return;
                    }
                    OverwriteWire.ChargeEntry first = p.entries().isEmpty() ? null : p.entries().get(0);
                    Group group = first != null ? group(first.operationIndex()) : Group.VITAL;
                    OwState.chargeStarted(new OwModel.Charge(p.batch(), p.entries().size(), p.cost(),
                            p.requiredTicks(), p.heldTicks(), p.affordable(), !p.batch() && first != null
                            ? targetName(first.target()) : null, group, now(), false));
                    if (p.phase() == OverwriteWire.ChargePhase.START && !p.batch()) {
                        // he speaks and the world is about to change: nothing of the page is needed for it
                        TruthPageScreen.closeIfOpen();
                    }
                }
                case END -> {
                    List<WriteReceipts.Line> results = new ArrayList<>();
                    StartRefusal.Op asked = StartRefusal.Op.of(p.entries().isEmpty() ? -1
                            : p.entries().get(0).operationIndex());
                    for (OverwriteWire.ChargeSkip skip : p.skipped()) {
                        OverwriteWire.TargetRef target = skip.target().target();
                        results.add(new WriteReceipts.Line(kind(target.kind()), row(target), StartRefusal.result(skip,
                                kind(target.kind()), targetName(skip.target()), asked.on(kind(target.kind())),
                                CorpsePower.mask())));
                    }
                    for (OverwriteWire.ChargeResult r : p.results()) {
                        int op = -1;
                        for (OverwriteWire.ChargeEntry e : p.entries()) {
                            if (e.target().target().equals(r.target().target())) {
                                op = e.operationIndex();
                            }
                        }
                        String path = op >= 0 && op < definitions.size() ? definitions.get(op).id().getPath() : null;
                        ResultCode code = OwCodes.parse(ResultCode.class, r.code().name(), null);
                        if (OwCodes.alreadySo(code, path)) {
                            code = null;
                        }
                        StateCode reason = code == null ? OwCodes.state(r.code().name(), path) : null;
                        if (reason != null) {
                            reason = OwCodes.inContext(reason, kind(r.target().target().kind()), path);
                        }
                        CorpseCaps.Need need = reason == StateCode.CORPSE_THRESHOLD
                                ? StartRefusal.need(OverwriteAvailability.Code.valueOf(r.code().name()),
                                        StartRefusal.Op.of(op).on(kind(r.target().target().kind())), CorpsePower.mask()) : null;
                        results.add(new WriteReceipts.Line(kind(r.target().target().kind()), row(r.target().target()),
                                new OwModel.Result(code != null ? code : ResultCode.REFUSED, reason, op,
                                        targetName(r.target()), r.number() != null ? r.number() : 0, group(op), 0,
                                        need)));
                    }
                    OwState.chargeEnded(results, p.batch(), p.requiredTicks());
                }
            }
        });
    }

    /** A START that charges nothing: why each target was refused, as the end of a charge would say it (US-D27). */
    private static List<OwModel.Result> refusals(OverwriteChargeV2Payload p) {
        OwModel.Armed armed = OwState.armed();
        int mask = CorpsePower.mask();
        List<OwModel.Result> results = new ArrayList<>();
        for (OverwriteWire.ChargeSkip skip : p.skipped()) {
            if (StartRefusal.toldByServer(skip.code(), p.batch())) {
                continue;
            }
            OwCodes.TargetKind kind = kind(skip.target().target().kind());
            int op = p.batch() || armed == null ? -1 : armed.opIndex();
            results.add(StartRefusal.result(skip, kind, targetName(skip.target()), StartRefusal.Op.of(op).on(kind), mask));
        }
        return results;
    }

    /**
     * A charge entry's target as the result line names it: the server's name, or for a Stand it can no longer resolve
     * (lost, or its user took another: TARGET_LOST with no name) the name its row last had on this page.
     */
    static Component targetName(OverwriteWire.TargetDescriptor target) {
        if (Component.empty().equals(target.name()) && target.target().kind() == OverwriteWire.TargetKind.STAND) {
            Component known = STAND_NAMES.get(target.target().row());
            return known != null ? known : Component.translatableWithFallback("gui.rotp_twoh.page.stand.someone",
                    "the Stand");
        }
        return target.name();
    }

    /**
     * The world effects everyone tracking sees (client/overwrite/fx), the warning to a player who is the target of a
     * hostile charge, and the batch-4 time cues (TimeInteractionFx): each target's operation and the sign of an
     * attribute change, the charge's time and the revive's returned drops come with the payload.
     */
    @Override
    public void overwriteFx(OverwriteFxPayload p) {
        onMain(() -> {
            TimeInteractionFx.play(p);
            if (Minecraft.getInstance().level != null) {
                TwohCastPoses.world(p, Minecraft.getInstance().level);
            }
            List<Integer> ids = new ArrayList<>(p.targets().size());
            for (OverwriteWire.TargetDescriptor t : p.targets()) {
                ids.add(t.entityId());
            }
            // infuse's dissolve is the effects lane's (CANON-FX 3.8), not a charge's picture
            if (CanonForward.fx(p.kind() != null ? p.kind().name() : null, ids, CanonForward.STATE)) {
                return;
            }
            OwFx.Phase phase = OwCodes.parse(OwFx.Phase.class, p.kind() != null ? p.kind().name() : null, null);
            if (phase == null) {
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (p.targetWarning() && minecraft.player != null) {
                Vec3 eye = minecraft.player.getEyePosition();
                Vec3 direction = p.casterDirection();
                OwState.targeted(direction.lengthSqr() > 1e-6 ? eye.add(direction.normalize().scale(16)) : eye, 40);
            }
            int[] opOf = new int[p.targets().size()];
            java.util.Arrays.fill(opOf, -1);
            List<Integer> drops = new ArrayList<>();
            for (OverwriteFxPayload.OperationFx o : p.operations()) {
                opOf[o.targetIndex()] = opIndex(o.operationId());
                drops.addAll(o.returningDropEntityIds());
            }
            List<OwFx.Spot> spots = new ArrayList<>();
            for (int i = 0; i < p.targets().size(); i++) {
                spots.add(OwFx.Spot.of(p.targets().get(i), opOf[i], p.isWhatItBecame(i)));
            }
            int held = p.startGameTime() > 0 ? (int) Math.max(0, Math.min(p.totalTicks(), now() - p.startGameTime()))
                    : 0;
            OwFx.accept(new OwFx.Event(phase, p.group(), p.casterEntityId(), spots, p.totalTicks(), held,
                    drops.stream().mapToInt(Integer::intValue).toArray(), p.pose() != OverwriteFxPayload.Pose.NONE));
        });
    }

    @Override
    public void selfOverwrite(SelfOverwritePayload p) {
        onMain(() -> {
            if (p.run().brokenOff()) {
                SelfOverwriteShows.breakOff(p.userEntityId(), p.run().breakGameTime());
            } else {
                SelfOverwriteShows.begin(p.userEntityId(), p.run());
            }
        });
    }

    /** The Aura Armor flash on the body that was hit, towards where the hit came from. */
    @Override
    public void auraArmor(AuraArmorPayload p) {
        onMain(() -> OwFx.auraArmor(p.entityId(), p.blocked(), p.hitDirection()));
    }

    /** The states written on this player (only another user's TWOH could). */
    @Override
    public void overwrites(OverwritesPayload p) {
        onMain(() -> {
            List<OwModel.StateOnMe> onMe = new ArrayList<>();
            for (OverwriteWire.StateOnSelf s : p.onSelf()) {
                onMe.add(new OwModel.StateOnMe(opIndex(s.operation()), stateName(s.operation(), s.option()),
                        Component.literal(s.authorName()), false));
            }
            OwState.acceptStatesOnMe(onMe);
        });
    }

    // ---------------------------------------------------------------------------------------------- the realm
    // the realm lane's receivers, as it wired them in the workspace (INTEGRATION-LOG 2026-11-27 07:26)
    @Override
    public void realmFx(RealmFxPayload payload) {
        onMain(() -> HeavenRealmReceiver.accept(payload));
    }

    // ADDENDUM-63, called directly: the handler already runs on the render thread, and onMain would queue the
    // Before behind the Respawn that follows it
    @Override
    public void realmTransferBefore(rotp.addons.twoh.net.RealmSeamlessPayload.Before payload) {
        rotp.addons.twoh.client.realm.HeavenSeamlessClient.before(payload);
    }

    @Override
    public void realmTransferReady(rotp.addons.twoh.net.RealmSeamlessPayload.Ready payload) {
        rotp.addons.twoh.client.realm.HeavenSeamlessClient.ready(payload);
    }

    @Override
    public void worldEnvironment(WorldRuleEnvironmentPayload payload) {
        onMain(() -> EnvSync.accept(payload));
    }

    /** A mark's first creation (the server never sends a refresh): its show, on the target. */
    @Override
    public void initialMarkFx(InitialMarkFxPayload payload) {
        onMain(() -> {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                MarkFx.firstMark(level, payload.targetEntityId(), payload.casterEntityId(), payload.hitPosition(), payload.seed());
            }
        });
    }

    // ---------------------------------------------------------------------------------------------- the black hole
    /**
     * The black hole's picture and sound belong to the effects lane (client/blackhole, BlackHoleState); why a press opened
     * none is the frontend's line.
     */
    @Override
    public void blackHoleFx(BlackHoleFxPayload p) {
        onMain(() -> {
            if ("REFUSED".equals(p.phase())) {
                BlackHoleText.refused(p.code(), p.number());
            }
            BlackHoleForward.route(BlackHoleForward.Event.of(p), BlackHoleForward.STATE);
        });
    }

    // ---------------------------------------------------------------------------------------------- requests
    /**
     * The operation as the wire's Operation: an operation without shapes takes none (-1), and the target mode is the
     * row's own, or for a quick-wheel slot the one its targets allow (the server's modeFits).
     */
    static OverwriteWire.Operation operation(TargetKind target, int row, int opIndex, double magnitude, int shape,
            int option, boolean permanent, @Nullable OverwriteWire.ResultRef result, int recordIndex) {
        return operation(target, row, opIndex, magnitude, shape, option, permanent, result, recordIndex, null, -1);
    }

    /**
     * As above, with a position operation's destination and the second marked row of a swap (audit C9); only a
     * position operation carries them (TwohOverwriteOrder.fromWire refuses them on any other).
     */
    static OverwriteWire.Operation operation(TargetKind target, int row, int opIndex, double magnitude, int shape,
            int option, boolean permanent, @Nullable OverwriteWire.ResultRef result, int recordIndex,
            @Nullable rotp.addons.twoh.overwrite.position.PositionInput position, int secondRow) {
        OverwriteOperationDefinition def = opIndex >= 0 && opIndex < definitions.size() ? definitions.get(opIndex)
                : null;
        int shapeIndex = def == null || def.shapes().isEmpty() ? -1 : Math.max(0, shape);
        boolean positional = def != null && def.handler() == OverwriteOperationDefinition.Handler.POSITION;
        return new OverwriteWire.Operation(opIndex, mode(target, row, def), magnitude, shapeIndex,
                optionIndex(def, option), permanent, result, recordIndex, positional ? position : null,
                positional ? Math.max(-1, secondRow) : -1);
    }

    /**
     * The option as the server reads it (TwohOverwriteOrder.fromWire): an index past the definition's options is a
     * bad order, so an operation without options sends -1 (its default). One that picks from a list which is not in its
     * file (the registry's enchantments, the target's skills, the server's slots) keeps the index.
     */
    static int optionIndex(@Nullable OverwriteOperationDefinition def, int option) {
        return def == null || def.takesOption() ? option : -1;
    }

    static OverwriteWire.TargetMode mode(TargetKind target, int row, @Nullable OverwriteOperationDefinition def) {
        return switch (target) {
            case SELF -> OverwriteWire.TargetMode.SELF;
            case CROSSHAIR_FRONT -> OverwriteWire.TargetMode.CROSSHAIR_FRONT;
            case HELD -> row == 1 ? OverwriteWire.TargetMode.HELD_OFF : OverwriteWire.TargetMode.HELD_MAIN;
            case WORLD -> OverwriteWire.TargetMode.WORLD;
            // a Stand row is named by its TargetRef; the operation itself aims as at the crosshair (the v8 contract)
            case STAND -> OverwriteWire.TargetMode.CROSSHAIR;
            case NONE -> {
                List<OverwriteOperationDefinition.Target> t = def != null ? def.targets() : List.of();
                if (t.stream().anyMatch(x -> x == OverwriteOperationDefinition.Target.LIVING
                        || x == OverwriteOperationDefinition.Target.MOB || x == OverwriteOperationDefinition.Target.PLAYER
                        || x == OverwriteOperationDefinition.Target.STAND_USER)) {
                    yield OverwriteWire.TargetMode.CROSSHAIR;
                }
                yield t.contains(OverwriteOperationDefinition.Target.SELF) ? OverwriteWire.TargetMode.SELF
                        : t.contains(OverwriteOperationDefinition.Target.DEAD) ? OverwriteWire.TargetMode.LATEST_DEAD
                        : t.contains(OverwriteOperationDefinition.Target.AREA) ? OverwriteWire.TargetMode.WORLD
                        : OverwriteWire.TargetMode.CROSSHAIR;
            }
            default -> OverwriteWire.TargetMode.CROSSHAIR;
        };
    }

    private static final class Sender implements OwRequests.Sender {
        @Override
        public void external(OverwriteClientPayloads.Arm request) {
            PacketDistributor.sendToServer(request);
        }

        @Override
        public void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape,
                int option, boolean permanent, int recordIndex, int presetSlot) {
            arm(nonce, target, row, opIndex, magnitude, shape, option, permanent, recordIndex, presetSlot, 0, -1);
        }

        @Override
        public void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape,
                int option, boolean permanent, int recordIndex, int presetSlot, int holdSeconds, long shownSouls) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, magnitude, shape, option, permanent, null, recordIndex), presetSlot)
                    .withHoldSeconds(holdSeconds).withShownTotal(shownSouls));
        }

        @Override
        public void armPosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
                int option, @Nullable rotp.addons.twoh.overwrite.position.PositionInput position, int secondRow,
                int presetSlot, long shownSouls) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, magnitude, 0, option, false, null, -1, position, secondRow), presetSlot)
                    .withShownTotal(shownSouls));
        }

        @Override
        public void pin(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape,
                int option, boolean permanent, int slot, int holdSeconds) {
            // the wheel names no target: the mode says whom it acts on, the tab it was pinned from (coordinator 12-03)
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(TargetKind.NONE, -1),
                    operation(target, row, opIndex, magnitude, shape, option, permanent, null, -1), slot)
                    .withHoldSeconds(holdSeconds));
        }

        @Override
        public void pinPosition(SessionNonce nonce, int opIndex, double magnitude, int option,
                @Nullable rotp.addons.twoh.overwrite.position.PositionInput position, int slot, boolean onSelf) {
            // the wheel names no target: the operation's mode says whom it acts on (pos_recall and pos_momentum take
            // him or a living thing, and without SELF a wheel cast would look for one under the crosshair)
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(TargetKind.NONE, -1),
                    operation(onSelf ? TargetKind.SELF : TargetKind.NONE, -1, opIndex, magnitude, 0, option, false,
                            null, -1, position, -1), slot));
        }

        @Override
        public void armRows(SessionNonce nonce, List<Integer> rows, int opIndex, double magnitude, int option,
                boolean permanent, int holdSeconds, Map<Integer, Long> shownSouls) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, List.copyOf(rows), operation(
                    TargetKind.MARK, -1, opIndex, magnitude, 0, option, permanent, null, -1), -1)
                    .withHoldSeconds(holdSeconds).withShownRows(shownSouls));
        }

        @Override
        public void forget(SessionNonce nonce, TargetKind target, int row) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.MarkForget(nonce, wireRef(target, row)));
        }

        @Override
        public void forgetRows(SessionNonce nonce, List<Integer> rows) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.MarkForget(nonce, List.copyOf(rows)));
        }

        @Override
        public void favourite(SessionNonce nonce, int row, boolean favourite) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Favorite(nonce, row, favourite));
        }

        @Override
        public void presetPick(int slot) {
            // a press that follows at once is meant for it; whatever the server says to it comes with overwrite_armed
            OverwritePress.PRESS.choose(slot);
            PacketDistributor.sendToServer(new OverwriteClientPayloads.PresetPick(slot));
        }

        @Override
        public void endProcess(long id) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.EndProcess(id));
        }

        @Override
        public void pageClose(SessionNonce nonce) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.PageClose(nonce));
        }

        /**
         * Canon 8 and the v3 material form (Arm v5): the result as Operation.result(); a block result's shape (single,
         * vein, cube1..3 by the catalogue's order) on a block, the space in front of the crosshair as CROSSHAIR_FRONT.
         */
        @Override
        public void armForm(SessionNonce nonce, TargetKind target, int row, int opIndex, int shape,
                OwCodes.FormKind kind, int registryIndex, int count, FormAnswers answers, boolean permanent,
                long shownSouls) {
            OverwriteWire.ResultRef result = formResult(kind, registryIndex, count, answers);
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, 0, shape, -1, permanent, result, -1), -1).withShownTotal(shownSouls));
        }

        /** Canon 9: the editor's changes, as the quote of the same key asked for them ({@link #selections}). */
        @Override
        public void armItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex, OwRequests.ItemEdit edit,
                boolean permanent, long shownTotal) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, 0, 0, -1, permanent, null, -1), -1, List.of(), itemEdit(edit))
                    .withShownTotal(shownTotal));
        }

        /** The marks toggle rides along as it is now (the handoff: Prefs carries the current marksEnabled). */
        @Override
        public void prefs(boolean autoOvertime, boolean autoRealmOvertime) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Prefs(autoOvertime, autoRealmOvertime,
                    MarkToggle.enabled()));
        }

        @Override
        public void setHold(SessionNonce nonce, OverwriteWire.HoldKey key, int holdSeconds) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.SetHold(nonce, key, holdSeconds));
        }

        /** The marks switch rides on Prefs with the other two as they are now. */
        @Override
        public void marks(boolean enabled) {
            OwPrefs.Values now = OwPrefs.values();
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Prefs(now.autoOvertime(),
                    now.autoRealmOvertime(), enabled));
        }

        /**
         * His own written state, restored free; on himself he speaks first. Rides on EndProcess with the authored state's id until a
         * payload of its own exists: the server tries the id as his authored state after its processes.
         */
        @Override
        public void restoreOwn(long id) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.EndProcess(id));
        }

        /** A world rule: written on WORLD, or pinned to a quick-wheel slot with no target. */
        @Override
        public void armWorld(SessionNonce nonce, WorldModel.Order order, int presetSlot, long shownSouls) {
            OverwriteWire.TargetRef target = presetSlot >= 0 ? OverwriteWire.TargetRef.NONE
                    : new OverwriteWire.TargetRef(OverwriteWire.TargetKind.WORLD, -1);
            OverwriteWire.Operation op = new OverwriteWire.Operation(-1, OverwriteWire.TargetMode.WORLD, 0, -1, -1,
                    order.permanent(), null, -1);
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, target, op, presetSlot, List.of(), null,
                    worldOrder(order)).withHoldSeconds(order.holdSeconds()).withShownTotal(shownSouls));
        }

        @Override
        public void endZone(SessionNonce nonce, long zoneId) {
            PacketDistributor.sendToServer(new OverwriteZoneStopPayload(nonce, zoneId));
        }

        /** ADDENDUM-57: the page's race request for its target row, as rotp_twoh:overwrite_race_request. */
        @Override
        public void race(SessionNonce nonce, OwCodes.TargetKind target, int row, RaceModel.Action action,
                @Nullable RaceModel.Edit edit, @Nullable ResourceLocation archive, long shownSouls) {
            PacketDistributor.sendToServer(new RaceOverwritePayloads.Request(nonce, wireRef(target, row),
                    RaceOverwritePayloads.Action.valueOf(action.name()), edit == null ? null : raceEdit(edit), archive,
                    shownSouls));
        }

        /** Optional channels (the realm lane's HANDOFF): sent only to a server that has both of them. */
        @Override
        public void realmSize(int setting) {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection != null && connection.hasChannel(RealmRadiusPayload.SetPreference.TYPE)
                    && connection.hasChannel(RealmRadiusPayload.TYPE)) {
                PacketDistributor.sendToServer(new RealmRadiusPayload.SetPreference(RealmSize.toWire(setting)));
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- the World tab
    static OverwriteWire.WorldOrder worldOrder(WorldModel.Order o) {
        WorldModel.RuleDef def = WorldModel.def(o.ruleIndex());
        boolean typed = def != null && def.integer();
        // the server refuses any index but -1 for a rule without options or with a typed number, and a number for any
        // other rule (TwohWorldRuleOrder.fromWire)
        int option = def != null && (def.options().isEmpty() || typed) ? -1 : o.optionIndex();
        Integer number = !typed ? null : o.integerValue() != null ? Integer.valueOf(def.clampInteger(o.integerValue()))
                : Integer.valueOf(def.initialInteger(WorldModel.view().currentValue(def.index())));
        return new OverwriteWire.WorldOrder(o.ruleIndex(), option, wireScope(o.scope()), o.form() == WorldModel
                .Form.HELD ? OverwriteWire.RuleForm.MAINTAINED : OverwriteWire.RuleForm.INSCRIBED,
                o.scope() == WorldModel.Scope.RADIUS ? o.radius() : 0, number);
    }

    private static OverwriteWire.RuleScope wireScope(WorldModel.Scope scope) {
        return OverwriteWire.RuleScope.valueOf(scope.name());
    }

    private static WorldModel.Scope scope(OverwriteWire.RuleScope scope) {
        return WorldModel.Scope.valueOf(scope.name());
    }

    private static WorldModel.Form form(OverwriteWire.RuleForm form) {
        return form == OverwriteWire.RuleForm.MAINTAINED ? WorldModel.Form.HELD : WorldModel.Form.INSCRIBED;
    }

    private static WorldModel.Order order(OverwriteWire.WorldOrder o) {
        return new WorldModel.Order(o.ruleIndex(), o.optionIndex(), scope(o.scope()), form(o.form()), o.radius(),
                o.integerValue());
    }

    private static List<WorldModel.RuleDef> worldRules(List<OverwriteWire.WorldRuleDefinition> wire) {
        List<WorldModel.RuleDef> out = new ArrayList<>();
        for (int i = 0; i < wire.size(); i++) {
            OverwriteWire.WorldRuleDefinition d = wire.get(i);
            List<WorldModel.Scope> scopes = new ArrayList<>();
            for (OverwriteWire.RuleScope sc : d.scopes()) {
                scopes.add(scope(sc));
            }
            List<WorldModel.Form> forms = new ArrayList<>();
            for (OverwriteWire.RuleForm f : d.forms()) {
                forms.add(form(f));
            }
            WorldRuleViews.PriceDefinition price = worldPrices.get(d.id());
            out.add(new WorldModel.RuleDef(i, d.id(), d.group(), d.options(), scopes, forms, d.baseCost(),
                    price != null ? price.handler() : null, d.nameKey(), d.descriptionKey(), d.groupKey(),
                    d.inputKind(), d.integerBounds(), d.defaultValue(), d.rawGameRuleKey()));
        }
        return out;
    }

    /** {@code rows}: the page's row for each zone, which a restore names; empty, the zone's place. */
    private static List<WorldModel.Zone> worldZones(List<OverwriteWire.WorldZone> wire, List<Integer> rows) {
        List<WorldModel.Zone> zones = new ArrayList<>();
        for (int i = 0; i < wire.size(); i++) {
            OverwriteWire.WorldZone z = wire.get(i);
            int row = rows.isEmpty() ? i : rows.get(i);
            zones.add(new WorldModel.Zone(row, z.id(), z.ruleIndex(), z.optionIndex(), scope(z.scope()), z.center(),
                    z.radius(), z.ownerName(), form(z.form()), z.integerValue(), z.holdEndsAt(), z.owned()));
        }
        return zones;
    }

    private static void acceptPricing(boolean ownHeaven, WorldRuleViews.PricingSettings settings) {
        inOwnHeaven = ownHeaven;
        pricing = settings;
    }

    private static WorldModel.View worldView(SessionNonce nonce, OverwriteWire.WorldView w) {
        List<WorldModel.Zone> zones = worldZones(w.zones(), w.zoneRows());
        List<WorldModel.Availability> rules = new ArrayList<>();
        for (OverwriteWire.WorldRuleAvailability a : w.rules()) {
            rules.add(new WorldModel.Availability(a.ruleIndex(), scope(a.scope()), form(a.form()), state(a.status()),
                    a.currentValue()));
        }
        Map<Long, WorldModel.Restore> restores = new HashMap<>();
        for (WorldRuleViews.ZoneRestore r : w.restores()) {
            restores.put(r.zoneId(), new WorldModel.Restore(r.price(), state(r.status()), r.active(), r.dimension()));
        }
        List<WorldModel.Effect> effects = new ArrayList<>();
        for (int i = 0; i < w.effects().size(); i++) {
            WorldRuleViews.WorldEffect e = w.effects().get(i);
            int row = w.effectRow(i);
            effects.add(new WorldModel.Effect(row, row, e.type(), e.ownerName(), e.magnitude() != null
                    ? e.magnitude().value() : 0, e.magnitude() != null ? e.magnitude().unit() : "", e.alterable(),
                    e.bounds() != null ? e.bounds().min() : 0, e.bounds() != null ? e.bounds().max() : 0,
                    i < w.effectNames().size() ? w.effectNames().get(i) : null,
                    e.key().modId() + ":" + e.key().effectId()));
        }
        return new WorldModel.View(nonce, zones, rules, w.dimensionCount(), restores, effects, w.ownRules());
    }

    /** The world-rules lane's shared price (WorldRulePreview) with the synced definitions and settings. */
    private static final class WorldPricer implements WorldPricing.Pricer {
        /** The rules the log has named already: a price is asked for in every frame. */
        private final Set<ResourceLocation> unpriced = new HashSet<>();

        @Override
        public WorldPricing.Quote quote(WorldModel.Order order, int dimensionCount) {
            WorldModel.RuleDef def = WorldModel.def(order.ruleIndex());
            WorldRuleViews.PriceDefinition price = def != null ? worldPrices.get(def.id()) : null;
            if (price == null) {
                return WorldPricing.Quote.UNKNOWN;
            }
            String option = order.optionIndex() >= 0 && order.optionIndex() < def.options().size()
                    ? def.options().get(order.optionIndex()) : "";
            WorldRuleDefinition.Scope scope = switch (order.scope()) {
                case REALM -> WorldRuleDefinition.Scope.REALM;
                case RADIUS -> WorldRuleDefinition.Scope.AREA;
                case DIMENSION -> WorldRuleDefinition.Scope.DIMENSION;
                case UNIVERSE -> WorldRuleDefinition.Scope.UNIVERSE;
            };
            WorldRuleDefinition.Form form = order.form().server();
            try {
                WorldRulePreview.Quote q = WorldRulePreview.quote(def.baseCost(), price.globalBaseCost(),
                        price.handler(), option, scope, form, scope == WorldRuleDefinition.Scope.AREA ? order.radius() : 0,
                        inOwnHeaven, dimensionCount, WorldRulePreview.realmFactor(price.handler(), scope, form, inOwnHeaven,
                                order.permanent(), pricing.realmCostFactor()), pricing.costMultiplier());
                return new WorldPricing.Quote(q.openingSouls(), q.soulsPerSecond());
            } catch (IllegalArgumentException e) {
                // the shared code refuses an option or a radius it does not know
                if (unpriced.add(def.id())) {
                    LOGGER.warn("No price for the world rule {} here: {}", def.id(), e.getMessage());
                }
                return WorldPricing.Quote.UNKNOWN;
            }
        }
    }

    /** The shared price code's item prices (canon brief 8 and 9); the form's span has no shared preview yet. */
    private static final class ItemPricer implements ItemPricing.Pricer {
        // the shared code refuses an input it cannot price (an IllegalArgumentException): unknown, never a crash
        @Override
        public long effects(double[] weights, int[] levels, int ticks, int count, int maxSeconds, double permanentFactor) {
            try {
                return OverwriteCost.itemEffectsPrice(weights, levels, ticks, count, maxSeconds, permanentFactor);
            } catch (IllegalArgumentException e) {
                return -1;
            }
        }

        @Override
        public long durability(long unbreakablePrice, int extra, int originalMax, int factor) {
            try {
                return OverwriteCost.durabilityPrice(unbreakablePrice, extra, originalMax, factor);
            } catch (IllegalArgumentException e) {
                return -1;
            }
        }

        @Override
        public long creation(double scarcity, String rarity, int before, int count) {
            try {
                return OverwriteCost.itemCreationPrice(scarcity, rarity, before, count);
            } catch (IllegalArgumentException e) {
                return -1;
            }
        }

        @Override
        public long form(int opIndex, String targetKind, int row, String resultKind, int registryIndex) {
            return -1;
        }
    }

    /**
     * The operation lists' refusals (OverwriteAvailability on each row's synced facts). A price shows once the server
     * quotes it: per row through overwrite_quote (OwQuotes), else a trace's summon, a state's restore, a dead row's revive.
     */
    private static final class Pricer implements OwPricing.Pricer {
        @Nullable
        private static OwQuotes.Answer quoted(OwPricing.Query q) {
            OwModel.Page page = OwState.page();
            return page != null ? OwQuotes.answer(page.nonce(), OwQuotes.Key.of(q), now()) : null;
        }

        @Override
        public long price(OwPricing.Query q) {
            OwQuotes.Answer answer = quoted(q);
            if (answer != null) return answer.priced() ? answer.souls() : -1;
            var page = OwState.page();
            if (page != null && q.target() == TargetKind.DEAD && q.op().source() != null
                    && q.op().source().handler() == OverwriteOperationDefinition.Handler.RESTORE_TRUTH) {
                return page.restorableRow(q.row()).filter(r -> r.status() == StateCode.OK)
                        .map(OwModel.RestorableRow::restorePrice).orElse(-1L);
            }
            return -1;
        }

        @Override
        public boolean switchedOff(int opIndex) {
            return opIndex >= 0 && opIndex < definitions.size() && OverwriteAvailability.checkEnabled(
                    definitions.get(opIndex), rules, definitions.get(opIndex).defaultMagnitude())
                    == OverwriteAvailability.Code.DISABLED;
        }

        @Override
        public StateCode availability(OwPricing.Query q) {
            OwQuotes.Answer answer = quoted(q);
            return OwRows.availability(OwState.page(), q, answer != null ? answer.state() : null);
        }
    }
}
