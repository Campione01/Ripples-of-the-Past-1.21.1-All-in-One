package rotp.addons.twoh.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.armament.ArmamentFx;
import rotp.addons.twoh.client.canonfx.blink.StandBlinkFx;
import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;
import rotp.addons.twoh.client.canonfx.refvideo.MarkCrackFx;
import rotp.addons.twoh.client.diary.DiaryOpener;
import rotp.addons.twoh.client.diary.DiaryState;
import rotp.addons.twoh.client.diary.DiaryVoice;
import rotp.addons.twoh.client.env.EnvSync;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.addons.twoh.client.fx.TimeInteractionFx;
import rotp.addons.twoh.client.hud.Armament;
import rotp.addons.twoh.client.hud.CorpseLines;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.hud.TimeImmunityHud;
import rotp.addons.twoh.client.morph.ui.MorphRowState;
import rotp.addons.twoh.client.overwrite.BlackHoleForward;
import rotp.addons.twoh.client.overwrite.BlackHoleText;
import rotp.addons.twoh.client.overwrite.CanonForward;
import rotp.addons.twoh.client.overwrite.ConversionCarrierView;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.ItemPricing;
import rotp.addons.twoh.client.overwrite.MarkToggle;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.CrosshairKind;
import rotp.addons.twoh.client.overwrite.OwCodes.DeadCategory;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwCodes.OvertimeKind;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.OwPrefs;
import rotp.addons.twoh.client.overwrite.OwInput;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.RacePageState;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.RealmSize;
import rotp.addons.twoh.client.overwrite.StartRefusal;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.WorldPricing;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.page.PageRenewal;
import rotp.addons.twoh.client.overwrite.page.StandIcons;
import rotp.addons.twoh.client.overwrite.page.StandOps;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.client.overwrite.race.RaceStore;
import rotp.addons.twoh.client.realm.HeavenRealmReceiver;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.addons.twoh.net.AscensionFxPayload;
import rotp.addons.twoh.net.AuraArmorPayload;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.addons.twoh.net.ConversionCarrierPayload;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.net.DiaryCuePayload;
import rotp.addons.twoh.net.DiaryStatusPayload;
import rotp.addons.twoh.net.GrabBlinkPositionPayload;
import rotp.addons.twoh.net.GrabInPlacePayload;
import rotp.addons.twoh.net.InitialMarkFxPayload;
import rotp.addons.twoh.net.OverwriteArmedPayload;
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
import rotp.addons.twoh.net.ProjectileStasisPayload;
import rotp.addons.twoh.net.RaceOverwritePayloads;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmRadiusPayload;
import rotp.addons.twoh.net.ScarcityPayload;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.addons.twoh.net.StandFullPowerPayload;
import rotp.addons.twoh.net.TimeImmunityPayload;
import rotp.addons.twoh.net.TouchMarksPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TrueHitPayload;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.net.TwohOvertimePayload;
import rotp.addons.twoh.net.WorldZonesPayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOrder;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload;
import rotp.addons.twoh.worldrules.WorldRulePreview;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The client side of the add-on's payloads and of opening the diary: the only class that reads the backend's payload
 * records, so a change in them stays here. Everything runs on the render thread. The overwrite's records are the
 * backend's v2 wire (overwrite_page and its update with the B42 traces, and at version 8 the marked Stands), mapped
 * here into the client's own model (OwModel, OwState).
 */
final class TwohClientHooksImpl implements TwohClientHooks {
    /** The definitions' wire version (overwrite_defs, overwrite_arm and the page at 5 or above). */
    private static final int WIRE_VERSION = 5;

    // the synced catalogue as the server's shared classes read it: availability, charge time and world prices
    private static List<OverwriteOperationDefinition> definitions = List.of();
    private static OverwriteAvailability.Rules rules = OverwriteAvailability.Rules.DEFAULT;
    private static OverwriteCost cost = OverwriteCost.DEFAULT;
    private static Map<ResourceLocation, WorldRuleViews.PriceDefinition> worldPrices = Map.of();
    private static WorldRuleViews.PricingSettings worldPricing = new WorldRuleViews.PricingSettings(0.1, 1.0);
    /** The latest overwrite_armed: the waiting assignments, which the rows' waiting tags and prices read. */
    private static List<OwModel.Assignment> assignments = List.of();
    private static boolean assignmentsKnown;
    private static int armedSlot = -1;
    /** touch_marks as the server keeps them: a reset replaces them, a delta removes ids, then upserts. */
    private static final Map<Integer, TouchMarksV2Payload.Mark> MARKS = new LinkedHashMap<>();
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
        onMain(() -> TwohClientState.acceptSoulEnergy(payload.value(), payload.delta(), payload.drainPerSecond(),
                payload.ticksToDoubling()));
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
        boolean enabled = payload.marksEnabled();
        boolean reset = payload.reset();
        List<Integer> removed = List.copyOf(payload.removedIds());
        List<TouchMarksV2Payload.Mark> marks = List.copyOf(payload.marks());
        onMain(() -> {
            MarkToggle.received(enabled, reset);
            if (reset) {
                MARKS.clear();
            }
            removed.forEach(MARKS::remove);
            for (TouchMarksV2Payload.Mark m : marks) {
                MARKS.put(m.entityId(), m);
            }
            int[] ids = new int[MARKS.size()];
            boolean[] waiting = new boolean[ids.length];
            boolean[] realm = new boolean[ids.length];
            int i = 0;
            for (TouchMarksV2Payload.Mark m : MARKS.values()) {
                ids[i] = m.entityId();
                waiting[i] = m.pending();
                realm[i++] = m.realmBound();
            }
            TwohClientState.acceptMarks(ids, waiting, realm);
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
                payload.durationTicks()));
    }

    @Override
    public void openDiary(Player player, InteractionHand hand) {
        onMain(() -> DiaryOpener.open(player, hand));
    }

    /** Called inside the core's key handling on this thread: the key it just pressed must be read now. */
    @Override
    public void quickWheel() {
        OwInput.quickWheelPressed();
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
     * Backend 12.2 and ADDENDUM-50 3.4: the Saint's Corpse parts he has, for the pips beside the soul count and the
     * action-bar line when one comes or goes; at full power, his rifts. The workspace's own state keeps it too.
     */
    @Override
    public void corpsePower(CorpsePowerPayload payload) {
        onMain(() -> {
            TwohClientState.acceptCorpsePower(payload);
            int before = CorpsePower.mask();
            CorpsePower.Change change = CorpsePower.accept(payload.parts(), payload.fullPower(), payload.partMask());
            if (change != null) {
                // changes a moment apart make one line (pass H1-D11)
                CorpsePower.Change line = CorpseLines.merge(before, CorpsePower.mask(), net.minecraft.Util.getMillis());
                if (line != null) {
                    OwHud.say(line.line(), false);
                }
            }
            CanonForward.corpse(payload.fullPower(), CanonForward.STATE);
        });
    }

    /**
     * ADDENDUM-50 section 4: a holder's Heaven Armament: its picture (the effects lane's ArmamentFx) for everyone, and
     * for the local player the HUD's icon and lines.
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
            boolean local = minecraft.player != null && minecraft.player.getId() == payload.userEntityId();
            String line = Armament.accept(payload.userEntityId(), payload.active(), payload.permanent(),
                    payload.remainingTicks(), now, local);
            if (line != null) {
                Armament.Entry entry = Armament.of(payload.userEntityId(), now);
                OwHud.say(Component.translatable(line, entry != null ? entry.secondsLeft(now) : 0), false);
            }
        });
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

    /** Batch 4: other users' time powers he is immune to, read out beside the soul count. */
    @Override
    public void timeImmunity(TimeImmunityPayload payload) {
        onMain(() -> TimeImmunityHud.accept(payload.effects()));
    }

    /** C8: the server's own overtime and Heaven choices (at login, on respawn and after each change). */
    @Override
    public void overwritePrefsState(rotp.addons.twoh.net.OverwritePrefsStatePayload payload) {
        onMain(() -> rotp.addons.twoh.client.overwrite.page.PrefsPanel.serverState(payload.autoOvertime(),
                payload.autoRealmOvertime(), payload.realmPermanent()));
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
            OwState.acceptCorpseLimits(payload);
            CorpseLimitText.accept(payload.operations());
        });
    }

    /** ADDENDUM-57: the race details of the page's target (race-details-2). */
    @Override
    public void raceDetails(RaceOverwritePayloads.Details payload) {
        RaceModel.Details details = raceDetails(payload.data());
        OwCodes.TargetKind kind = kind(payload.target().kind());
        int row = row(payload.target());
        onMain(() -> {
            RacePageState.accept(payload);
            RaceStore.acceptDetails(payload.nonce(), kind, row, details);
        });
    }

    /** ADDENDUM-57: a quote, an arming or a charge step for the page's target. */
    @Override
    public void raceStatus(RaceOverwritePayloads.Status payload) {
        RaceModel.Quote quote = new RaceModel.Quote(RaceModel.Phase.valueOf(payload.phase().name()),
                RaceModel.Code.valueOf(payload.code().name()), payload.souls(), payload.ticks(), payload.held(),
                payload.affordable(), payload.archived(), payload.beneficial(), fields(payload.values()));
        OwCodes.TargetKind kind = kind(payload.target().kind());
        int row = row(payload.target());
        onMain(() -> {
            RacePageState.accept(payload);
            RaceStore.acceptQuote(payload.nonce(), kind, row, quote);
        });
    }

    /**
     * race-details-2 in the page's shape: the race now and its live
     * training (currentTraining), the races it may become, the reader's kept-aside trainings, its weaknesses, the
     * reader's own writes he may restore, and each occupied Stand slot (standSlots: slot, power, xp, resolve and the
     * moves with their trainingKey, name, percent and writable).
     */
    static RaceModel.Details raceDetails(RaceJobs.TargetData data) {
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
            List<RaceModel.Skill> skills = new ArrayList<>();
            for (RaceJobs.AbilityTraining a : s.abilities()) {
                skills.add(new RaceModel.Skill(a.ability(), a.trainingKey(), a.name(), a.percent(), a.writable()));
            }
            stands.add(new RaceModel.StandSlot(s.slot(), s.power(), s.xp(), s.resolve() == null ? null
                    : new RaceModel.Resolve(s.resolve().level(), s.resolve().gaugePercent()), skills));
        }
        return new RaceModel.Details(data.current(), List.copyOf(data.destinations()), archives, weaknesses, restores,
                fields(data.currentTraining()), stands);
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
                    s.fullVampire(), s.pillarStage(), PillarmanMode.values()[s.mode()]));
            case RaceModel.Suppress s -> new RaceJobs.Suppress(new RaceWeaknesses.Order(s.weakness(), s.grade()));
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
        onMain(() -> RealmSize.accept(setting, payload.maxRadius(), payload.absorbedParts(), payload.minRadius()));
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
            definitions = List.copyOf(payload.operations());
            OwState.acceptExcludedEntityKinds(payload.forbidden().entities());
            rules = payload.rules();
            cost = new OverwriteCost(payload.tuning());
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
                    options.add(new OwModel.Option(o, optionName(op.id(), o)));
                }
                ops.add(new OwModel.OpDef(i, op.id(), OwCodes.parse(Group.class, op.group(), Group.VITAL),
                        OwCodes.parse(Kind.class, op.kind().name(), Kind.EVENT), targetBits(op.targets()), magnitude,
                        options, shapeNames(op)));
            }
            OwState.acceptDefs(new OwModel.Defs(WIRE_VERSION, ops));
            WorldModel.acceptDefs(worldRules(payload.worldRules()));
            CorpseLimitText.rebuild();
            OwItems.acceptRules(payload.itemRules() != null ? rules(payload.itemRules()) : OwItems.Rules.EMPTY);
            OwState.acceptDisabled(!payload.rules().enabled());
        });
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
            return Component.translatableWithFallback("gui.rotp_twoh.corpse.part." + part, option);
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
                : Component.translatableWithFallback("overwrite.rotp_twoh.option." + option, option);
    }

    private static int targetBits(List<OverwriteOperationDefinition.Target> targets) {
        int bits = 0;
        for (OverwriteOperationDefinition.Target t : targets) {
            bits |= switch (t) {
                case SELF -> OwModel.T_SELF;
                case LIVING -> OwModel.T_LIVING | OwModel.T_PLAYER;
                case MOB, STAND_USER -> OwModel.T_LIVING;
                case PLAYER -> OwModel.T_PLAYER;
                case DEAD -> OwModel.T_DEAD;
                case BLOCK -> OwModel.T_BLOCK | OwModel.T_FLUID;
                case EMPTY -> OwModel.T_FRONT;
                case ITEM_ENTITY, PROJECTILE, OBJECT -> OwModel.T_OBJECT;
                case HELD_ITEM -> OwModel.T_ITEM;
                case STAND -> OwModel.T_STAND;
                case AREA -> 0;
            };
        }
        return bits;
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
                id.toString());
    }

    private static Group group(int opIndex) {
        return OwState.defs().op(opIndex).map(OwModel.OpDef::group).orElse(Group.VITAL);
    }

    /** A refusal code of the server's as the page's; a threshold name is CORPSE_THRESHOLD. */
    private static StateCode state(@Nullable OverwriteAvailability.Code code) {
        if (code == null) {
            return StateCode.OK;
        }
        StateCode state = OwCodes.state(code.name());
        return state != null ? state : StateCode.WRONG_TARGET;
    }

    // ---------------------------------------------------------------------------------------------- the page
    @Override
    public void overwritePage(OverwritePagePayload p) {
        onMain(() -> {
            long now = now();
            OwRows.clear();
            // a new session: the server sends its assignments right after the page (syncArmed after open)
            assignments = List.of();
            assignmentsKnown = false;
            List<OwModel.MarkRow> marks = new ArrayList<>();
            for (OverwriteWire.MarkRow m : p.marks()) {
                OwModel.MarkRow row = mark(m, now);
                if (row != null) {
                    marks.add(row);
                }
            }
            List<OwModel.DeadRow> dead = new ArrayList<>();
            for (OverwriteWire.DeadRow d : p.dead()) {
                dead.add(dead(d, now));
            }
            OwRows.put(TargetKind.SELF, -1, p.self().facts().availability());
            OwModel.CrosshairRow crosshair = null;
            if (p.crosshair() != null) {
                OwRows.put(TargetKind.CROSSHAIR, -1, p.crosshair().facts().availability());
                crosshair = crosshair(p.crosshair());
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
            OwQuotes.session(p.nonce());
            OwModel.Page page = new OwModel.Page(p.nonce(), p.expiresAt(), kind(p.initialRow().kind()),
                    row(p.initialRow()), marks, dead, crosshair, p.ownRealm(), selfName(p.self().snapshot()),
                    truth(p.self().snapshot()), ledger(p.authored()), processes(p.processes()), presets(p.presets()),
                    armedSlot, p.souls(), assignments, stands);
            page = rebuild(page);
            WorldModel.acceptView(worldView(p.nonce(), p.world()));
            // H5-D2 part 2: a renewal replaces the open page's session in place and never opens a closed page
            OwModel.Page shown = OwState.page();
            if (p.renewal()) {
                OwState.renewed(shown != null ? shown.nonce() : null, p.nonce());
            }
            OwState.acceptPage(page, !p.renewal());
            PageRenewal.opened(p.nonce(), p.expiresAt());
            OwState.acceptPresets(page.presets(), latestDead(page));
            OwItems.acceptHeld(held(p.mainHand(), 0), held(p.offHand(), 1));
        });
    }

    /** Mark, dead and Stand rows are upserts by their row index, with the removed rows listed; the rest replaces. */
    @Override
    public void overwritePageUpdate(OverwritePageUpdatePayload p) {
        onMain(() -> {
            OwModel.Page old = OwState.page();
            if (old == null || !OwModel.sameSession(old.nonce(), p.nonce())) {
                return;
            }
            long now = now();
            Map<Integer, OwModel.MarkRow> marks = new LinkedHashMap<>();
            old.marks().forEach(m -> marks.put(m.row(), m));
            for (int removed : p.removedMarks()) {
                marks.remove(removed);
                OwRows.remove(TargetKind.MARK, removed);
            }
            for (OverwriteWire.MarkRow m : p.marks()) {
                OwModel.MarkRow row = mark(m, now);
                if (row != null) {
                    marks.put(row.row(), row);
                }
            }
            Map<Integer, OwModel.DeadRow> dead = new LinkedHashMap<>();
            old.dead().forEach(d -> dead.put(d.row(), d));
            p.removedDead().forEach(dead::remove);
            for (OverwriteWire.DeadRow d : p.dead()) {
                dead.put(d.row(), dead(d, now));
            }
            List<OwModel.StandRow> stands = mergeStands(old.stands(), p.removedStands(), p.stands(),
                    TwohClientHooksImpl::stand);
            stands.forEach(s -> STAND_NAMES.put(s.row(), s.standName()));
            OwQuotes.pageChanged(now);
            OwRows.put(TargetKind.SELF, -1, p.self().facts().availability());
            OwModel.CrosshairRow crosshair = old.crosshair();
            if (crosshair != null && p.crosshair() != null) {
                OverwriteWire.CrosshairStatus c = p.crosshair();
                crosshair = new OwModel.CrosshairRow(crosshair.kind(), crosshair.name(), crosshair.pos(), c.distance(),
                        crosshair.reach(), c.present(), crosshair.truth(), rowPending(c.pending()), null);
            }
            // the server renews the session on each accepted request and sends the new end with the update (v9)
            long expiresAt = p.expiresAt() > 0 ? p.expiresAt() : old.expiresAt();
            OwModel.Page page = new OwModel.Page(old.nonce(), expiresAt, old.openKind(), old.openRow(),
                    new ArrayList<>(marks.values()), new ArrayList<>(dead.values()), crosshair, p.ownRealm(),
                    old.selfName(), truth(p.self().snapshot()), p.replaceAuthored() ? ledger(p.authored()) : old.ledger(),
                    processes(p.processes()),
                    presets(p.presets()), armedSlot, p.souls(), assignments, stands);
            page = rebuild(page);
            WorldModel.acceptView(worldView(old.nonce(), p.world()));
            OwState.acceptPage(page, false);
            OwState.acceptPresets(page.presets(), latestDead(page));
            OwItems.acceptHeld(held(p.mainHand(), 0), held(p.offHand(), 1));
        });
    }

    /**
     * The page with each row's waiting tag and price from the latest assignments (overwrite_armed is the truth once it
     * came; before it, the row's own pending operation with its price unknown), and the front's from them alone.
     */
    private static OwModel.Page rebuild(OwModel.Page page) {
        List<OwModel.MarkRow> marks = new ArrayList<>();
        for (OwModel.MarkRow m : page.marks()) {
            marks.add(new OwModel.MarkRow(m.row(), m.entityId(), m.name(), m.type(), m.player(), m.distance(),
                    m.truth(), pending(TargetKind.MARK, m.row(), m.pending()), m.realmBound(), m.favourite(),
                    m.trace()));
        }
        List<OwModel.DeadRow> dead = new ArrayList<>();
        for (OwModel.DeadRow d : page.dead()) {
            dead.add(new OwModel.DeadRow(d.row(), d.name(), d.type(), d.category(), d.secondsAgo(), d.receivedAt(),
                    d.dimension(), d.pos(), d.record(), d.price(), d.state(), pending(TargetKind.DEAD, d.row(),
                            d.pending())));
        }
        OwModel.CrosshairRow c = page.crosshair();
        if (c != null) {
            c = new OwModel.CrosshairRow(c.kind(), c.name(), c.pos(), c.distance(), c.reach(), c.present(), c.truth(),
                    pending(TargetKind.CROSSHAIR, -1, c.pending()), pending(TargetKind.CROSSHAIR_FRONT, -1, null));
        }
        List<OwModel.StandRow> stands = new ArrayList<>();
        for (OwModel.StandRow s : page.stands()) {
            stands.add(new OwModel.StandRow(s.row(), s.standEntityId(), s.standId(), s.standName(), s.userName(),
                    s.resolveLevel(), s.maxResolveLevel(), s.summoned(), pending(TargetKind.STAND, s.row(),
                            s.pending()), s.states()));
        }
        return new OwModel.Page(page.nonce(), page.expiresAt(), page.openKind(), page.openRow(), marks, dead, c,
                page.insideOwnRealm(), page.selfName(), page.self(), page.ledger(), page.processes(), page.presets(),
                armedSlot, page.souls(), assignments, stands);
    }

    @Nullable
    private static OwModel.Pending pending(TargetKind kind, int row, @Nullable OwModel.Pending fromRow) {
        for (OwModel.Assignment a : assignments) {
            if (a.target() == kind && a.row() == row) {
                return new OwModel.Pending(a.opIndex(), a.cost());
            }
        }
        return assignmentsKnown ? null : fromRow;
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
                && TwohClientState.markRealmBound(m.entityId()), m.favorite(), trace);
    }

    private static OwModel.DeadRow dead(OverwriteWire.DeadRow d, long now) {
        DeadCategory category = switch (d.category()) {
            case FOLLOWER -> DeadCategory.FOLLOWER;
            case PLAYER -> DeadCategory.PLAYER;
            case ERASED -> DeadCategory.ERASED;
            case GENERAL -> DeadCategory.OTHER;
        };
        OverwriteWire.DeadSnapshot s = d.snapshot();
        OwModel.Truth record = new OwModel.Truth((float) s.health(), (float) s.maxHealth(), Float.NaN, Float.NaN,
                Float.NaN, effects(s.effects()), s.standName() != null ? Component.literal(s.standName()) : null,
                s.ownerName() != null ? Component.literal(s.ownerName()) : null, -1, List.of());
        return new OwModel.DeadRow(d.row(), d.name(), d.type(), category, d.secondsAgo(), now,
                d.deathDimension(), d.deathPosition(), record, d.revivePrice(), state(d.status()),
                rowPending(d.pending()));
    }

    private static OwModel.CrosshairRow crosshair(OverwriteWire.CrosshairRow c) {
        OwModel.Truth truth = new OwModel.Truth(Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, List.of(), null,
                null, -1, states(c.snapshot().states()));
        return new OwModel.CrosshairRow(CrosshairKind.valueOf(c.kind().name()), c.name(),
                c.position(), c.distance(), c.reachLimit(), c.present(), truth, rowPending(c.pending()), null);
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
                ? Component.literal(s.standId().toString()) : s.standName();
        return new OwModel.StandRow(s.row(), s.standEntityId(), s.standId(), name, s.userName(),
                Math.max(0, s.resolveLevel()), Math.max(0, s.maxResolveLevel()), s.summoned(),
                rowPending(s.assignment()), states(s.states()));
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
                s.ownerName() != null ? Component.literal(s.ownerName()) : null, s.soulValue(), states(s.states()));
    }

    private static List<OwModel.EffectView> effects(List<OverwriteWire.Effect> wire) {
        List<OwModel.EffectView> out = new ArrayList<>();
        for (OverwriteWire.Effect e : wire) {
            out.add(new OwModel.EffectView(e.id(), e.amplifier()));
        }
        return out;
    }

    /** The states written on a target; only one TWOH exists, so the author is never shown (owner, 2026-11-26). */
    private static List<OwModel.StateRecord> states(List<OverwriteWire.StateRow> rows) {
        List<OwModel.StateRecord> out = new ArrayList<>();
        for (OverwriteWire.StateRow r : rows) {
            int op = r.parameters().operationIndex() >= 0 ? r.parameters().operationIndex() : opIndex(r.operation());
            Component label = rotp.addons.twoh.client.overwrite.IndividualTime.is(r.operation())
                    ? rotp.addons.twoh.client.overwrite.IndividualTime.stateLabel(opName(r.operation()),
                            r.parameters().magnitude()) : opName(r.operation());
            out.add(new OwModel.StateRecord(r.index(), op, label, r.restorePrice(), r.realmBound(),
                    Math.max(0, r.expiresGameTime())));
        }
        return out;
    }

    private static List<OwModel.LedgerEntry> ledger(List<OverwriteWire.AuthoredState> wire) {
        List<OwModel.LedgerEntry> out = new ArrayList<>();
        for (OverwriteWire.AuthoredState a : wire) {
            BlockPos pos = a.target().position();
            out.add(new OwModel.LedgerEntry(a.id(), opIndex(a.operation()), a.target().name(),
                    pos != null ? Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()) : null,
                    false));
        }
        return out;
    }

    /**
     * A process: its operation's name, or its own key for one that is not an operation (the erasing fist); its upkeep
     * for the next second and how long it has run (the v7 wire's elapsedSeconds).
     */
    private static List<OwModel.ProcessEntry> processes(List<OverwriteWire.Process> wire) {
        List<OwModel.ProcessEntry> out = new ArrayList<>();
        for (OverwriteWire.Process p : wire) {
            Component name = opIndex(p.kind()) >= 0 ? opName(p.kind())
                    : Component.translatableWithFallback("overwrite.rotp_twoh.process." + p.kind().getNamespace() + "."
                            + p.kind().getPath(), p.kind().toString());
            out.add(new OwModel.ProcessEntry(p.id(), name, p.costPerSecond(), p.elapsedSeconds()));
        }
        return out;
    }

    private static List<OwModel.Preset> presets(List<OverwriteWire.Preset> wire) {
        List<OwModel.Preset> out = new ArrayList<>();
        for (int slot = 0; slot < OverwriteWire.PRESET_SLOTS; slot++) {
            OwModel.Preset found = new OwModel.Preset(slot, -1, 0, -1, -1);
            for (OverwriteWire.Preset p : wire) {
                if (p.slot() == slot) {
                    OverwriteWire.Operation op = p.operation();
                    found = new OwModel.Preset(slot, op.operationIndex(), op.magnitude(), op.optionIndex(), -1,
                            p.worldRule() != null ? order(p.worldRule()) : null, op.positionInput());
                }
            }
            out.add(found);
        }
        return out;
    }

    private static List<OwModel.Assignment> assignments(List<OverwriteWire.Assignment> wire) {
        List<OwModel.Assignment> out = new ArrayList<>();
        for (OverwriteWire.Assignment a : wire) {
            OverwriteWire.TargetDescriptor t = a.target();
            out.add(new OwModel.Assignment(kind(t.target().kind()), row(t.target()), t.name(),
                    a.operation().operationIndex(), a.cost(), a.worldRule() != null ? order(a.worldRule()) : null));
        }
        return out;
    }

    @Nullable
    private static OwState.LatestDead latestDead(OwModel.Page page) {
        OwModel.DeadRow latest = null;
        for (OwModel.DeadRow row : page.dead()) {
            if (row.category() != DeadCategory.ERASED && (latest == null || row.secondsAgo() < latest.secondsAgo())) {
                latest = row;
            }
        }
        return latest != null ? new OwState.LatestDead(latest.name(), latest.price()) : null;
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
                p.neverConsumed(), List.copyOf(p.neverUses()), p.neverConsumedBase(), p.neverCooldownSeconds());
        return new OwItems.Held(h.name(), h.type(), h.count(), h.damage(), h.maxDamage(),
                h.rarity(), enchantments, h.scarcity(), pending(TargetKind.HELD, hand, rowPending(h.pending())), props);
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

    /**
     * overwrite_quote_result v1: the server's prices for the rows asked, each with its echoed selection; OwQuotes keeps
     * only what answers this session's request in flight, entry by entry.
     */
    @Override
    public void overwriteQuotes(OverwriteQuotes.Reply r) {
        List<OverwriteQuotes.Selection> echoed = new ArrayList<>();
        List<StateCode> states = new ArrayList<>();
        List<Long> souls = new ArrayList<>();
        for (OverwriteQuotes.Quote q : r.quotes()) {
            echoed.add(q.selection());
            states.add(state(q.status(), kind(q.selection().target().kind()), q.selection().operation()
                    .operationIndex()));
            souls.add(q.souls());
        }
        onMain(() -> OwQuotes.accept(r.nonce(), r.requestId(), echoed, states, souls, now()));
    }

    /** The quote request on the wire: each key as the same TargetRef and Operation an Arm of it sends. */
    static List<OverwriteQuotes.Selection> selections(List<OwQuotes.Key> keys) {
        List<OverwriteQuotes.Selection> out = new ArrayList<>(keys.size());
        for (OwQuotes.Key k : keys) {
            out.add(new OverwriteQuotes.Selection(wireRef(k.target(), k.row()), operation(k.target(), k.row(),
                    k.opIndex(), k.magnitude(), k.shape(), k.option(), false, k.result() != null
                            ? formResult(k.result(), k.resultIndex(), k.resultCount()) : null, k.recordIndex(),
                    k.position(), k.secondRow())));
        }
        return out;
    }

    /** A form's result as the wire's ResultRef: a count only for an item (a block or an entity is one). */
    static OverwriteWire.ResultRef formResult(OwCodes.FormKind kind, int registryIndex, int count) {
        return new OverwriteWire.ResultRef(OverwriteWire.FormKind.valueOf(kind.name()), registryIndex,
                kind == OwCodes.FormKind.ITEM ? Math.max(1, count) : 1);
    }

    /**
     * Which rows the page asks the server to price (OVERWRITE-V3 per-row quotes): every row a selection names and every
     * operation whose whole order a selection carries. Not the world rules (the World tab prices its own), not a
     * form without its result (the picker asks with one), not the effect editor's grants (an ItemEdit rides only the
     * Arm), not a restore (each written state carries its own price) and not the time flow (its own channel).
     */
    static boolean quotable(OwQuotes.Key k) {
        if (k.target() == TargetKind.NONE || k.opIndex() < 0 || k.opIndex() >= definitions.size()) {
            return false;
        }
        if (k.target() == TargetKind.WORLD) {
            // only a world effect's row is quoted (cancel or alter it); rules and restores have their own prices
            var handler = definitions.get(k.opIndex()).handler();
            return k.row() >= 0 && (handler == OverwriteOperationDefinition.Handler.WORLD_EFFECT_CANCEL
                    || handler == OverwriteOperationDefinition.Handler.WORLD_EFFECT_ALTER);
        }
        return switch (definitions.get(k.opIndex()).handler()) {
            case FORM -> k.result() != null;
            case ITEM_AURA, ITEM_MEAL, ITEM_DURABILITY, ITEM_NEVER_CONSUMED, RESTORE_TRUTH, TIME_FLOW -> false;
            default -> k.result() == null;
        };
    }

    /**
     * A refusal code in its context: the server's SPECIAL reads as a creation's refusal or as stand_proof, and an
     * individual time's ALREADY_EXISTS as its same rate.
     */
    static StateCode state(@Nullable OverwriteAvailability.Code code, TargetKind target, int opIndex) {
        String path = opIndex >= 0 && opIndex < definitions.size() ? definitions.get(opIndex).id().getPath() : null;
        return OwCodes.inContext(state(code), target, path);
    }

    /** The optional quote channels (version 1): asked only of a server that has both. */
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
                PacketDistributor.sendToServer(new OverwriteQuotes.Request(nonce, requestId, selections));
                return selections;
            } catch (IllegalArgumentException e) {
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
     * The armed preset or the waiting assignments, with their total: the chip, and the page's waiting rows and prices
     * (the server sends it after the page opens and after every change). Entries it refused at arming flash as refusals.
     */
    @Override
    public void overwriteArmed(OverwriteArmedPayload p) {
        List<OwModel.Assignment> mapped = assignments(p.assignments());
        onMain(() -> {
            assignments = mapped;
            assignmentsKnown = true;
            armedSlot = p.presetSlot();
            boolean affordable = !TwohClientState.soulsKnown() || p.total() <= TwohClientState.souls();
            OwState.acceptArmed(new OwModel.Armed(p.armed() != null ? p.armed().operationIndex() : -1, p.presetSlot(),
                    -1, mapped.size(), p.total(), affordable, false));
            OwModel.Page page = OwState.page();
            if (page != null) {
                OwModel.Page rebuilt = rebuild(page);
                OwState.acceptPage(rebuilt, false);
                OwState.acceptPresets(rebuilt.presets(), latestDead(rebuilt));
            }
            OwState.acceptWorldPick(rotp.addons.twoh.client.overwrite.WorldPick.of(p.presetSlot(), p.total(),
                    OwState.presets(), mapped));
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
                }
                case END -> {
                    List<WriteReceipts.Line> results = new ArrayList<>();
                    for (OverwriteWire.ChargeResult r : p.results()) {
                        int op = -1;
                        for (OverwriteWire.ChargeEntry e : p.entries()) {
                            if (e.target().target().equals(r.target().target())) {
                                op = e.operationIndex();
                            }
                        }
                        String path = op >= 0 && op < definitions.size() ? definitions.get(op).id().getPath() : null;
                        ResultCode code = OwCodes.parse(ResultCode.class, r.code().name(), null);
                        if (OwCodes.sameRate(code, path)) {
                            code = null;
                        }
                        StateCode reason = code == null ? OwCodes.state(r.code().name()) : null;
                        if (reason != null) {
                            reason = OwCodes.inContext(reason, kind(r.target().target().kind()), path);
                        }
                        CorpseCaps.Need need = reason == StateCode.CORPSE_THRESHOLD && op >= 0
                                ? OwState.defs().op(op).map(def -> CorpseCaps.lock(CorpseCaps.of(def.id()),
                                        CorpsePower.mask(), List.of())).orElse(null)
                                : code == ResultCode.CLAMPED && op >= 0
                                ? OwState.defs().op(op).map(def -> CorpseCaps.raise(CorpseCaps.of(def.id()),
                                        CorpsePower.mask())).orElse(null) : null;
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
            int op = p.batch() ? assignedOp(kind, row(skip.target().target())) : armed != null ? armed.opIndex() : -1;
            results.add(StartRefusal.result(skip, kind, targetName(skip.target()), StartRefusal.Op.of(op), mask));
        }
        return results;
    }

    private static int assignedOp(OwCodes.TargetKind kind, int row) {
        for (OwModel.Assignment a : assignments) {
            if (a.target() == kind && a.row() == row) {
                return a.opIndex();
            }
        }
        return -1;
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
            int[] raiseOf = new int[p.targets().size()];
            java.util.Arrays.fill(opOf, -1);
            List<Integer> drops = new ArrayList<>();
            for (OverwriteFxPayload.OperationFx o : p.operations()) {
                opOf[o.targetIndex()] = opIndex(o.operationId());
                raiseOf[o.targetIndex()] = switch (o.attributeDelta()) {
                    case INCREASE -> 1;
                    case DECREASE -> -1;
                    case NONE -> 0;
                };
                drops.addAll(o.returningDropEntityIds());
            }
            List<OwFx.Spot> spots = new ArrayList<>();
            for (int i = 0; i < p.targets().size(); i++) {
                OverwriteWire.TargetDescriptor t = p.targets().get(i);
                boolean dead = t.target().kind() == OverwriteWire.TargetKind.DEAD;
                spots.add(new OwFx.Spot(t.entityId(), t.position(), dead, opOf[i], raiseOf[i]));
            }
            int held = p.startGameTime() > 0 ? (int) Math.max(0, Math.min(p.totalTicks(), now() - p.startGameTime()))
                    : 0;
            OwFx.accept(new OwFx.Event(phase, p.group(), p.casterEntityId(), spots, p.sizeHint(), p.totalTicks(), held,
                    drops.stream().mapToInt(Integer::intValue).toArray()));
        });
    }

    /** The Aura Armor flash on the body that was hit; the payload does not say where the hit came from yet. */
    @Override
    public void auraArmor(AuraArmorPayload p) {
        onMain(() -> OwFx.auraArmor(p.entityId(), p.blocked(), null));
    }

    /** The states written on this player (only another user's TWOH could) and his running processes' rate. */
    @Override
    public void overwrites(OverwritesPayload p) {
        onMain(() -> {
            List<OwModel.StateOnMe> onMe = new ArrayList<>();
            for (OverwriteWire.StateOnSelf s : p.onSelf()) {
                onMe.add(new OwModel.StateOnMe(opIndex(s.operation()), opName(s.operation()),
                        Component.literal(s.authorName()), false));
            }
            OwState.acceptStatesOnMe(onMe);
            long perSecond = 0;
            for (OverwriteWire.Process proc : p.processes()) {
                perSecond += proc.costPerSecond();
            }
            OwState.acceptProcesses(perSecond);
        });
    }

    /** One overtime line per kind (TwohOvertimePayload): it replaces that kind's line, or ends it. */
    @Override
    public void overtime(TwohOvertimePayload p) {
        onMain(() -> {
            OvertimeKind kind = OvertimeKind.valueOf(p.kind().name());
            List<OwModel.Overtime> lines = new ArrayList<>();
            for (OwModel.Overtime o : OwState.overtime()) {
                if (o.kind() != kind) {
                    lines.add(o);
                }
            }
            if (p.active()) {
                lines.add(new OwModel.Overtime(kind, p.costPerSecond(), p.secondsInOvertime(),
                        p.doublingPeriodSeconds(), p.secondsToDoubling(), secondsLeft(p.souls(), p.costPerSecond(),
                        p.doublingPeriodSeconds(), p.secondsToDoubling()), p.realmPrice(), now()));
            }
            OwState.acceptOvertime(lines);
        });
    }

    /** How long his souls pay this line at its rate, doubling on schedule; -1 when it costs nothing. */
    static int secondsLeft(long soulsNow, long rateNow, int period, int secondsToDoubling) {
        long souls = soulsNow;
        long rate = rateNow;
        if (rate <= 0) {
            return -1;
        }
        int toDoubling = secondsToDoubling > 0 ? secondsToDoubling : period;
        int seconds = 0;
        while (souls >= rate && seconds < 24 * 60 * 60) {
            souls -= rate;
            seconds++;
            if (period > 0 && --toDoubling <= 0) {
                rate = rate > Long.MAX_VALUE / 2 ? Long.MAX_VALUE : rate * 2;
                toDoubling = period;
            }
        }
        return seconds;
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

    /** A mark's first creation (the server never sends a refresh): the cracks where the touch landed. */
    @Override
    public void initialMarkFx(InitialMarkFxPayload payload) {
        onMain(() -> {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                MarkCrackFx.firstMark(level, payload.targetEntityId(), payload.hitPosition().x,
                        payload.hitPosition().y, payload.hitPosition().z);
            }
        });
    }

    // ---------------------------------------------------------------------------------------------- the black hole
    /**
     * The black hole's picture and sound belong to the effects lane (client/blackhole, BlackHoleState); the caster's
     * action-bar lines are the frontend's.
     */
    @Override
    public void blackHoleFx(BlackHoleFxPayload p) {
        onMain(() -> {
            switch (p.phase()) {
                case "REFUSED" -> BlackHoleText.refused(p.code(), p.number());
                case "OPEN" -> {
                    if (p.clamped()) {
                        BlackHoleText.clamped();
                    }
                }
                case "END" -> {
                    if ("FIZZLE".equals(p.endKind()) && BlackHoleFxPayload.UNPAID.equals(p.code())) {
                        BlackHoleText.fizzled();
                    }
                }
                default -> {}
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
     * bad order, so an operation without options sends -1 (its default). Enchanting and the single-skill seal pick
     * from lists of their own (the registry, the target's skills) and keep the index.
     */
    static int optionIndex(@Nullable OverwriteOperationDefinition def, int option) {
        if (def == null || def.handler() == OverwriteOperationDefinition.Handler.ITEM_ENCHANT
                || def.handler() == OverwriteOperationDefinition.Handler.SEAL_ABILITY) {
            return option;
        }
        return def.options().isEmpty() ? -1 : option;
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
        public void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape,
                int option, boolean permanent, int recordIndex, int presetSlot) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, magnitude, shape, option, permanent, null, recordIndex), presetSlot));
        }

        @Override
        public void armPosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
                int option, @Nullable rotp.addons.twoh.overwrite.position.PositionInput position, int secondRow,
                int presetSlot) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, magnitude, 0, option, false, null, -1, position, secondRow), presetSlot));
        }

        @Override
        public void pin(SessionNonce nonce, int opIndex, double magnitude, int option, int slot, boolean onSelf) {
            // the wheel names no target: the mode says whom it acts on, the tab it was pinned from (coordinator 12-03)
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(TargetKind.NONE, -1),
                    operation(onSelf ? TargetKind.SELF : TargetKind.NONE, -1, opIndex, magnitude, 0, option, false,
                            null, -1), slot));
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
                boolean permanent) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, List.copyOf(rows), operation(
                    TargetKind.MARK, -1, opIndex, magnitude, 0, option, permanent, null, -1), -1));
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
                OwCodes.FormKind kind, int registryIndex, int count) {
            OverwriteWire.ResultRef result = formResult(kind, registryIndex, count);
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, 0, shape, -1, false, result, -1), -1));
        }

        /** Canon 9: the editor's entry; the server answers DISABLED until its executor is wired (the handoff). */
        @Override
        public void armItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex, OwRequests.ItemEdit edit) {
            List<OverwriteWire.EffectChoice> effects = new ArrayList<>();
            for (OwItems.Effect e : edit.effects()) {
                effects.add(new OverwriteWire.EffectChoice(e.effect(), e.level()));
            }
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, wireRef(target, row), operation(target,
                    row, opIndex, 0, 0, -1, edit.permanent(), null, -1), -1, List.of(), new OverwriteWire.ItemEdit(
                            edit.mode(), effects, edit.ticks(), edit.permanent(), edit.removeGrant(),
                            edit.extraDurability(), edit.unbreakable(), edit.neverConsumed())));
        }

        /** The marks toggle rides along as it is now (the handoff: Prefs carries the current marksEnabled). */
        @Override
        public void prefs(boolean autoOvertime, boolean autoRealmOvertime, boolean realmPermanent) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Prefs(autoOvertime, autoRealmOvertime,
                    realmPermanent, MarkToggle.enabled()));
        }

        /** The marks switch rides on Prefs with the other three as they are now. */
        @Override
        public void marks(boolean enabled) {
            OwPrefs.Values now = OwPrefs.values();
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Prefs(now.autoOvertime(),
                    now.autoRealmOvertime(), now.realmPermanent(), enabled));
        }

        /**
         * His own written state, restored free and at once. Rides on EndProcess with the authored state's id until a
         * payload of its own exists: the server tries the id as his authored state after its processes.
         */
        @Override
        public void restoreOwn(long id) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.EndProcess(id));
        }

        /** A world rule: as an assignment on WORLD, or pinned to a quick-wheel slot with no target. */
        @Override
        public void armWorld(SessionNonce nonce, WorldModel.Order order, int presetSlot) {
            OverwriteWire.TargetRef target = presetSlot >= 0 ? OverwriteWire.TargetRef.NONE
                    : new OverwriteWire.TargetRef(OverwriteWire.TargetKind.WORLD, -1);
            OverwriteWire.Operation op = new OverwriteWire.Operation(-1, OverwriteWire.TargetMode.WORLD, 0, -1, -1,
                    false, null, -1);
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Arm(nonce, target, op, presetSlot, List.of(), null,
                    worldOrder(order)));
        }

        @Override
        public void endZone(SessionNonce nonce, long zoneId) {
            PacketDistributor.sendToServer(new OverwriteZoneStopPayload(nonce, zoneId));
        }

        /** ADDENDUM-57: the page's race request for its target row, as rotp_twoh:overwrite_race_request. */
        @Override
        public void race(SessionNonce nonce, OwCodes.TargetKind target, int row, RaceModel.Action action,
                @Nullable RaceModel.Edit edit, @Nullable ResourceLocation archive) {
            PacketDistributor.sendToServer(new RaceOverwritePayloads.Request(nonce, wireRef(target, row),
                    RaceOverwritePayloads.Action.valueOf(action.name()), edit == null ? null : raceEdit(edit), archive));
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

    private static WorldModel.View worldView(SessionNonce nonce, OverwriteWire.WorldView w) {
        worldPricing = w.pricing();
        List<WorldModel.Zone> zones = new ArrayList<>();
        for (int i = 0; i < w.zones().size(); i++) {
            OverwriteWire.WorldZone z = w.zones().get(i);
            zones.add(new WorldModel.Zone(i, z.id(), z.ruleIndex(), z.optionIndex(), scope(z.scope()), z.center(),
                    z.radius(), z.ownerName(), form(z.form()), z.integerValue()));
        }
        List<WorldModel.Availability> rules = new ArrayList<>();
        for (OverwriteWire.WorldRuleAvailability a : w.rules()) {
            rules.add(new WorldModel.Availability(a.ruleIndex(), scope(a.scope()), form(a.form()), state(a.status()),
                    a.currentValue()));
        }
        Map<Long, WorldModel.Restore> restores = new HashMap<>();
        for (WorldRuleViews.ZoneRestore r : w.restores()) {
            restores.put(r.zoneId(), new WorldModel.Restore(r.price(), state(r.status())));
        }
        List<WorldModel.Effect> effects = new ArrayList<>();
        for (int i = 0; i < w.effects().size(); i++) {
            WorldRuleViews.WorldEffect e = w.effects().get(i);
            effects.add(new WorldModel.Effect(i, i, e.type(), e.ownerName(), e.magnitude() != null
                    ? e.magnitude().value() : 0, e.magnitude() != null ? e.magnitude().unit() : "", e.alterable(),
                    e.bounds() != null ? e.bounds().min() : 0, e.bounds() != null ? e.bounds().max() : 0,
                    i < w.effectNames().size() ? w.effectNames().get(i) : null,
                    e.key().modId() + ":" + e.key().effectId()));
        }
        return new WorldModel.View(nonce, zones, rules, w.dimensionCount(), restores, effects, w.ownRules());
    }

    /** The world-rules lane's shared price (WorldRulePreview) with the synced definitions and settings. */
    private static final class WorldPricer implements WorldPricing.Pricer {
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
            try {
                WorldRulePreview.Quote q = WorldRulePreview.quote(def.baseCost(), price.globalBaseCost(),
                        price.handler(), option, scope, order.form() == WorldModel.Form.HELD
                                ? WorldRuleDefinition.Form.HELD : WorldRuleDefinition.Form.INSCRIBED,
                        scope == WorldRuleDefinition.Scope.AREA ? order.radius() : 0, dimensionCount,
                        worldPricing.realmCostFactor(), worldPricing.costMultiplier());
                return new WorldPricing.Quote(q.openingSouls(), q.soulsPerSecond(), q.ritualTicks());
            } catch (RuntimeException e) {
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
     * The operation lists' charge time (the synced tuning) and refusals (OverwriteAvailability on each row's synced
     * facts). A price shows once the server quotes it: per row through overwrite_quote (OwQuotes), else the waiting
     * assignment's cost, a trace's summon, a state's restore, a dead row's revive.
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
            return answer != null && answer.priced() ? answer.souls() : -1;
        }

        @Override
        public int chargeTicks(long total) {
            return cost.requiredTicks(total);
        }

        @Override
        public boolean switchedOff(int opIndex) {
            return opIndex >= 0 && opIndex < definitions.size() && OverwriteAvailability.checkEnabled(
                    definitions.get(opIndex), rules, definitions.get(opIndex).defaultMagnitude())
                    == OverwriteAvailability.Code.DISABLED;
        }

        @Override
        public StateCode availability(OwPricing.Query q) {
            int index = q.op().index();
            if (index < 0 || index >= definitions.size()) {
                return StateCode.OK;
            }
            OverwriteOperationDefinition def = definitions.get(index);
            OwQuotes.Answer answer = quoted(q);
            if (q.target() == TargetKind.STAND) {
                // no facts come with a Stand row: the server's quote says whether it can be written now
                return answer != null ? answer.state() : StateCode.OK;
            }
            // the server's own refusal of this very order wins over the synced facts' reading of it
            if (answer != null && answer.state() != StateCode.OK) {
                return answer.state();
            }
            if (q.target() == TargetKind.DEAD) {
                OwModel.Page page = OwState.page();
                OwModel.DeadRow row = page != null ? page.deadRow(q.row()).orElse(null) : null;
                if (row == null) {
                    return StateCode.OK;
                }
                // an erased player comes back by restoring his truth, never by a revive
                if (row.category() == DeadCategory.ERASED
                        && def.handler() != OverwriteOperationDefinition.Handler.RESTORE_TRUTH) {
                    return StateCode.WRONG_TARGET;
                }
                return row.state();
            }
            try {
                // a row without synced facts reads as OK: the server decides
                return state(OwRows.check(def, rules, q.target(), q.row(), q.magnitude(), q.option()));
            } catch (RuntimeException e) {
                return StateCode.OK;
            }
        }
    }
}
