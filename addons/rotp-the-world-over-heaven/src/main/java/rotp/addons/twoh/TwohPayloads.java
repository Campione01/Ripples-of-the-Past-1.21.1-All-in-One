package rotp.addons.twoh;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.twoh.net.*;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.conversion.abilities.MorphAbilityService;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;

public final class TwohPayloads {
    static final double OVERWRITE_FX_RANGE_SQR = 64 * 64;

    private static final Map<Connection, OverwriteListPayload.Receiver> LISTS = new WeakHashMap<>();

    private TwohPayloads() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.versioned("24").playToClient(OverwriteListPayload.TYPE, OverwriteListPayload.STREAM_CODEC, (part, context) -> {
            var receiver = LISTS.computeIfAbsent(context.connection(), ignored -> new OverwriteListPayload.Receiver());
            var payload = receiver.accept(part);
            if (payload != null) dispatchList(payload);
        });
        registrar.versioned("3").playToClient(SoulEnergyPayload.TYPE, SoulEnergyPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().soulEnergy(payload));
        registrar.versioned("2").playToClient(AscensionFxPayload.TYPE, AscensionFxPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().ascensionFx(payload));
        registrar.playToClient(DiaryCuePayload.TYPE, DiaryCuePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().diaryCue(payload));
        registrar.playToClient(DiaryStatusPayload.TYPE, DiaryStatusPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().diaryStatus(payload));
        registrar.versioned("3").playToClient(CorpsePowerPayload.TYPE, CorpsePowerPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().corpsePower(payload));
        registrar.playToClient(MayAbsorbPayload.TYPE, MayAbsorbPayload.STREAM_CODEC,
                (payload, context) -> CorpsePower.acceptAvailability(context.player(), payload.available()));
        registrar.playToClient(StandFullPowerPayload.TYPE, StandFullPowerPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().standFullPower(payload));

        registrar.versioned("2").playToClient(AnnihilationPayload.TYPE, AnnihilationPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().annihilation(payload));
        registrar.versioned("2").playToClient(ArmamentPayload.TYPE, ArmamentPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().armament(payload));
        registrar.playToClient(TrueHitPayload.TYPE, TrueHitPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().trueHit(payload));
        registrar.playToClient(GrabBlinkPositionPayload.TYPE, GrabBlinkPositionPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().grabBlinkPosition(payload));
        registrar.playToClient(GrabInPlacePayload.TYPE, GrabInPlacePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().grabInPlace(payload));
        registrar.optional().playToClient(ConversionCarrierPayload.TYPE, ConversionCarrierPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().conversionCarrier(context.player(), payload));

        var morph = registrar.optional();
        morph.playToServer(MorphAbilityPayload.Use.TYPE, MorphAbilityPayload.Use.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        MorphAbilityService.cast(player, payload.slot());
                    }
                });
        morph.playToClient(MorphAbilityPayload.State.TYPE, MorphAbilityPayload.State.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().morphAbilityState(payload));
        morph.playToClient(MorphAbilityPayload.Effect.TYPE, MorphAbilityPayload.Effect.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().morphAbilityEffect(payload));

        var radius = registrar.optional();
        radius.playToServer(RealmRadiusPayload.SetPreference.TYPE, RealmRadiusPayload.SetPreference.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        rotp.addons.twoh.realm.RealmRadius.setPreference(player, payload.preferredRadius());
                    }
                });
        radius.versioned("2").playToClient(RealmRadiusPayload.TYPE, RealmRadiusPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().realmRadius(payload));

        var overwrite = registrar.versioned("4");
        overwrite.playToClient(rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesPayload.TYPE,
                rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().morphSpecies(payload));
        overwrite.playToClient(ProjectileStasisPayload.TYPE, ProjectileStasisPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().projectileStasis(payload));
        overwrite.versioned("5").playToClient(CorpseLimitsPayload.TYPE, CorpseLimitsPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().corpseLimits(payload));
        overwrite.versioned("5").playToClient(RaceOverwritePayloads.Status.TYPE, RaceOverwritePayloads.Status.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().raceStatus(payload));
        overwrite.versioned("race-details-3").playToClient(RaceOverwritePayloads.Details.TYPE, RaceOverwritePayloads.Details.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().raceDetails(payload));
        overwrite.versioned("6").playToServer(RaceOverwritePayloads.Request.TYPE, RaceOverwritePayloads.Request.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && (switch (payload.action()) {
                        case VIEW, PREVIEW -> TwohOverwriteSession.acceptQuestion(player, payload.nonce());
                        case ARM -> TwohOverwriteSession.acceptWrite(player, payload);
                        case DISARM, DISCARD -> TwohOverwriteSession.acceptRequest(player, payload.nonce());
                    })) {
                        TwohRaceRuntime.request(player, payload);
                    }
                });
        overwrite.playToClient(BlackHoleFxPayload.TYPE, BlackHoleFxPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().blackHoleFx(payload));
        registrar.versioned(BlackHoleDebrisPayload.NETWORK_VERSION).optional()
                .playToClient(BlackHoleDebrisPayload.TYPE, BlackHoleDebrisPayload.STREAM_CODEC,
                        (payload, context) -> TwohClientHooks.get().blackHoleDebris(payload));
        overwrite.versioned("6").playToClient(TouchMarksV2Payload.TYPE, TouchMarksV2Payload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().touchMarks(payload));
        overwrite.versioned("17").playToClient(OverwriteChargeV2Payload.TYPE, OverwriteChargeV2Payload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteCharge(payload));
        var quotes = registrar.versioned("7").optional();
        quotes.playToServer(OverwriteQuotes.Request.TYPE, OverwriteQuotes.Request.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.connection != null
                    && player.connection.hasChannel(OverwriteQuotes.Reply.TYPE)
                    && TwohOverwriteSession.acceptQuestion(player, payload.nonce())) {
                TwohOverwriteChecks.quoteOperations(player, payload);
            }
        });
        quotes.versioned("11").playToClient(OverwriteQuotes.Reply.TYPE, OverwriteQuotes.Reply.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteQuotes(payload));
        var cells = registrar.versioned("2").optional();
        cells.playToServer(OverwriteCellPayloads.Watch.TYPE, OverwriteCellPayloads.Watch.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) TwohOverwriteSession.watchCells(player, payload);
        });
        cells.versioned("4").playToClient(OverwriteCellPayloads.Held.TYPE, OverwriteCellPayloads.Held.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteCells(payload));
        var attributes = registrar.versioned("1").optional();
        attributes.playToServer(AttributeEditorPayloads.Query.TYPE, AttributeEditorPayloads.Query.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && AttributeEditorPayloads.negotiated(player, AttributeEditorPayloads.Catalogue.TYPE)
                    && TwohOverwriteSession.acceptQuestion(player, payload.nonce())) {
                TwohOverwriteSession.queryAttributes(player, payload);
            }
        });
        attributes.versioned("2").playToClient(AttributeEditorPayloads.Catalogue.TYPE, AttributeEditorPayloads.Catalogue.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteAttributeCatalogue(payload));
        attributes.playToClient(AttributeEditorPayloads.Change.TYPE, AttributeEditorPayloads.Change.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteAttributeChange(payload));
        var past = registrar.versioned("1").optional();
        past.playToServer(PastPayloads.Query.TYPE, PastPayloads.Query.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && AttributeEditorPayloads.negotiated(player, PastPayloads.Past.TYPE)
                    && TwohOverwriteSession.acceptQuestion(player, payload.nonce())) {
                TwohOverwriteSession.queryPast(player, payload);
            }
        });
        past.playToClient(PastPayloads.Past.TYPE, PastPayloads.Past.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwritePast(payload));
        registrar.versioned(rotp.addons.twoh.net.IndividualTimePayload.NETWORK_VERSION).optional()
                .playToClient(rotp.addons.twoh.net.IndividualTimePayload.TYPE,
                        rotp.addons.twoh.net.IndividualTimePayload.STREAM_CODEC,
                        (payload, context) -> TwohClientHooks.get().individualTimeState(payload));
        var wire = registrar.versioned("5");
        wire.versioned("18").playToClient(OverwriteDefsPayload.TYPE, OverwriteDefsPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteDefs(payload));
        overwrite.versioned("1").playToClient(FormKindsPayload.TYPE, FormKindsPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().formKinds(payload));
        overwrite.playToClient(ScarcityPayload.TYPE, ScarcityPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().scarcity(payload));
        wire.versioned("33").playToClient(OverwritePagePayload.TYPE, OverwritePagePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwritePage(payload));
        overwrite.playToClient(OverwriteCreatablePayload.TYPE, OverwriteCreatablePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteCreatable(payload));
        wire.versioned("33").playToClient(OverwritePageUpdatePayload.TYPE, OverwritePageUpdatePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwritePageUpdate(payload));
        wire.versioned("9").playToClient(WorldZonesPayload.TYPE, WorldZonesPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().worldZones(payload));
        overwrite.versioned("18").playToClient(OverwriteArmedPayload.TYPE, OverwriteArmedPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteArmed(payload));
        overwrite.versioned("9").playToClient(OverwriteFxPayload.TYPE, OverwriteFxPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwriteFx(payload));
        overwrite.versioned("1").playToClient(SelfOverwritePayload.TYPE, SelfOverwritePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().selfOverwrite(payload));
        overwrite.versioned("5").playToClient(InitialMarkFxPayload.TYPE, InitialMarkFxPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().initialMarkFx(payload));
        wire.versioned("13").playToClient(OverwritesPayload.TYPE, OverwritesPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwrites(payload));
        overwrite.playToClient(AuraArmorPayload.TYPE, AuraArmorPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().auraArmor(payload));
        var seamless = registrar.optional();
        seamless.playToClient(RealmSeamlessPayload.Before.TYPE, RealmSeamlessPayload.Before.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().realmTransferBefore(payload));
        seamless.playToClient(RealmSeamlessPayload.Ready.TYPE, RealmSeamlessPayload.Ready.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().realmTransferReady(payload));

        // the realm's cues and the environment rules' snapshots, to the realm FX lane's receivers
        overwrite.playToClient(RealmFxPayload.TYPE, RealmFxPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().realmFx(payload));
        overwrite.playToClient(rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload.TYPE,
                rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().worldEnvironment(payload));

        var timeFlow = registrar.versioned("time-flow-6").optional();
        timeFlow.versioned("time-flow-7").playToClient(TimeFlowPayloads.StatePart.TYPE, TimeFlowPayloads.StatePart.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().timeFlow(payload));
        timeFlow.playToServer(TimeFlowPayloads.Edit.TYPE, TimeFlowPayloads.Edit.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player
                            && (payload.purpose() == TimeFlowPayloads.Purpose.PREVIEW
                                    ? TwohOverwriteSession.acceptQuestion(player, payload.nonce())
                                    : TwohOverwriteSession.acceptRequest(player, payload.nonce()))) {
                        TwohOverwriteSession.editTimeFlow(player, payload);
                    }
                });
        timeFlow.playToServer(TimeFlowPayloads.Stop.TYPE, TimeFlowPayloads.Stop.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player, payload.nonce())) {
                        TwohOverwriteSession.stopTimeFlow(player, payload);
                    }
                });

        wire.versioned("13").playToServer(OverwriteClientPayloads.Arm.TYPE, OverwriteClientPayloads.Arm.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptWrite(player, payload)) {
                        TwohOverwriteWrites.arm(player, payload);
                    }
                });
        wire.playToServer(OverwriteZoneStopPayload.TYPE, OverwriteZoneStopPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player, payload.nonce())) {
                        TwohOverwriteSession.stopWorldRule(player, payload);
                    }
                });
        overwrite.playToServer(OverwriteClientPayloads.MarkForget.TYPE, OverwriteClientPayloads.MarkForget.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player, payload.nonce())) {
                        TwohOverwriteSession.forget(player, payload);
                    }
                });
        overwrite.playToServer(OverwriteClientPayloads.Favorite.TYPE, OverwriteClientPayloads.Favorite.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player, payload.nonce())) {
                        TwohOverwriteSession.favorite(player, payload);
                    }
                });
        overwrite.playToServer(OverwriteClientPayloads.PresetPick.TYPE, OverwriteClientPayloads.PresetPick.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player)) {
                        TwohOverwriteSession.pick(player, payload);
                    }
                });
        var press = registrar.versioned("1");
        press.playToServer(OverwriteClientPayloads.Press.TYPE, OverwriteClientPayloads.Press.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player)) {
                        TwohOverwriteInputs.press(player, payload.asPress());
                    }
                });
        press.playToServer(OverwriteClientPayloads.SlotPricesAsk.TYPE, OverwriteClientPayloads.SlotPricesAsk.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptQuestion(player)) {
                        TwohOverwriteChecks.slotPrices(player, payload);
                    }
                });
        press.playToServer(OverwriteClientPayloads.PageRest.TYPE, OverwriteClientPayloads.PageRest.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        TwohOverwriteSession.pageRest(player);
                    }
                });
        press.versioned("2").playToClient(SlotPricesPayload.TYPE, SlotPricesPayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().slotPrices(payload));
        overwrite.playToServer(OverwriteClientPayloads.EndProcess.TYPE, OverwriteClientPayloads.EndProcess.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player)) {
                        if (payload.processId() == TwohTimeStop.runningProcessId(player)) {
                            TwohTimeStop.endOvertime(player);
                        } else if (payload.processId() == BlackHoleRuntime.processId(player)) {
                            BlackHoleRuntime.collapse(player);
                        } else if (!TwohSelfOverwrites.end(player, payload.processId())) {
                            TwohOverwriteRuntime.restoreOwn(player, payload.processId());
                        }
                    }
                });
        overwrite.playToServer(OverwriteClientPayloads.PageClose.TYPE, OverwriteClientPayloads.PageClose.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        TwohOverwriteSession.close(player, payload);
                    }
                });
        registrar.playToServer(OverwriteClientPayloads.PageRenew.TYPE, OverwriteClientPayloads.PageRenew.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        TwohOverwriteSession.renewPage(player, payload);
                    }
                });
        overwrite.versioned("5").playToServer(OverwriteClientPayloads.Prefs.TYPE, OverwriteClientPayloads.Prefs.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player && TwohOverwriteSession.acceptRequest(player)) {
                        TwohOverwriteSession.setMarksEnabled(player, payload.marksEnabled());
                        TwohOvertimePreferences.update(player, payload.autoOvertime(), payload.autoRealmOvertime());
                    }
                });
        registrar.versioned("1").playToServer(OverwriteClientPayloads.SetHold.TYPE, OverwriteClientPayloads.SetHold.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        TwohOverwriteSession.setHold(player, payload);
                    }
                });
        overwrite.versioned("6").optional().playToClient(OverwritePrefsStatePayload.TYPE, OverwritePrefsStatePayload.STREAM_CODEC,
                (payload, context) -> TwohClientHooks.get().overwritePrefsState(payload));
    }

    static void sendSoul(ServerPlayer player, long value, long delta) {
        send(player, new SoulEnergyPayload(value, delta));
    }

    static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && !OverwriteListPayload.sendPages(payload,
                page -> PacketDistributor.sendToPlayer(player, page))) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static void dispatchList(CustomPacketPayload payload) {
        var hooks = TwohClientHooks.get();
        switch (payload) {
            case OverwriteDefsPayload definitions -> hooks.overwriteDefs(definitions);
            case OverwriteQuotes.Reply quotes -> hooks.overwriteQuotes(quotes);
            case OverwritePrefsStatePayload prefs -> hooks.overwritePrefsState(prefs);
            case OverwritePagePayload open -> hooks.overwritePage(open);
            case OverwritePageUpdatePayload update -> hooks.overwritePageUpdate(update);
            case OverwritesPayload ledger -> hooks.overwrites(ledger);
            case OverwriteArmedPayload armed -> hooks.overwriteArmed(armed);
            case OverwriteChargeV2Payload charge -> hooks.overwriteCharge(charge);
            case WorldZonesPayload zones -> hooks.worldZones(zones);
            case TouchMarksV2Payload marks -> hooks.touchMarks(marks);
            case OverwriteFxPayload fx -> hooks.overwriteFx(fx);
            default -> throw new IllegalArgumentException("Unexpected overwrite list " + payload.type());
        }
    }

    static void sendTimeFlow(ServerPlayer player, TimeFlowPayloads.State payload) {
        if (player.connection != null && player.connection.hasChannel(TimeFlowPayloads.StatePart.TYPE)) {
            TimeFlowPayloads.sendState(payload, part -> send(player, part));
        }
    }

    static void sendMorph(ServerPlayer player, CustomPacketPayload payload) {
        if (player.getServer() != null && player.getServer().getPlayerList().getPlayer(player.getUUID()) == player
                && player.connection != null && player.connection.getConnection().isConnected()
                && player.connection.hasChannel(payload.type())) {
            send(player, payload);
        }
    }

    static void broadcast(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, payload);
        }
    }

    /** A new mark's cracks: one payload, with a seed of its own, to the caster and everyone tracking the target. */
    public static void initialMark(ServerPlayer caster, LivingEntity target, Vec3 hitPosition) {
        var recipients = new LinkedHashSet<ServerPlayer>();
        recipients.add(caster);
        addTrackingPlayers(caster.serverLevel(), target, recipients);
        var payload = new InitialMarkFxPayload(caster.getId(), target.getId(), hitPosition,
                RandomSupport.generateUniqueSeed());
        recipients.forEach(player -> send(player, payload));
    }

    static void addTrackingPlayers(ServerLevel level, Entity target, Set<ServerPlayer> recipients) {
        recipients.addAll(level.getChunkSource().chunkMap.getPlayersWatching(target));
        if (target instanceof ServerPlayer player) {
            recipients.add(player);
        }
    }

    static void addNearbyFxPlayers(ServerLevel level, Vec3 position, Set<ServerPlayer> recipients) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(position) <= OVERWRITE_FX_RANGE_SQR) {
                recipients.add(player);
            }
        }
    }

    static void syncDefinitions(OnDatapackSyncEvent event) {
        boolean reloaded = event.getPlayer() == null;
        var server = event.getPlayerList().getServer();
        if (reloaded) {
            OverwriteDefinitions.commitReload();
            TwohItemScarcity.reloaded(server);
            rotp.addons.twoh.worldrules.WorldRuleCatalog.commitReload();
        }
        var payload = definitionsPayload(server);
        var kinds = formKinds(server);
        var players = event.getRelevantPlayers().toList();
        players.forEach(player -> {
            send(player, payload);
            send(player, kinds);
            TwohItemScarcity.sendWhenReady(player);
            if (TheWorldOverHeavenAddon.isTwoh(player)) {
                send(player, CorpseLimitsPayload.forPlayer(player));
            }
        });
        if (reloaded) finishWorldRuleSync(server, players);
    }

    static void sendWorldRuleDefinitions(net.minecraft.server.MinecraftServer server) {
        var players = List.copyOf(server.getPlayerList().getPlayers());
        var payload = definitionsPayload(server);
        players.forEach(player -> send(player, payload));
        finishWorldRuleSync(server, players);
    }

    private static void finishWorldRuleSync(net.minecraft.server.MinecraftServer server, List<ServerPlayer> players) {
        rotp.addons.twoh.worldrules.TwohWorldRules.reconcileGamerules(server);
        rotp.addons.twoh.worldrules.TwohWorldRules.resync(server);
        players.forEach(TwohOverwriteSession::worldCatalogueChanged);
    }

    private static OverwriteDefsPayload definitionsPayload(net.minecraft.server.MinecraftServer server) {
        var definitions = OverwriteDefinitions.current();
        return new OverwriteDefsPayload(definitions.operations(), rotp.addons.twoh.worldrules.WorldRuleViews.definitions(),
                TwohOverwriteView.rules(),
                rotp.addons.twoh.worldrules.WorldRuleViews.priceDefinitions(),
                TwohItemWireViews.rules(), rotp.addons.twoh.worldrules.WorldRuleCatalog.revision());
    }

    static void syncFormKinds(net.minecraft.server.MinecraftServer server) {
        var kinds = formKinds(server);
        server.getPlayerList().getPlayers().forEach(player -> send(player, kinds));
    }

    static FormKindsPayload formKinds(net.minecraft.server.MinecraftServer server) {
        var level = server.overworld();
        return new FormKindsPayload(FormTrials.leftOut(server, BuiltInRegistries.BLOCK), FormTrials.leftOut(server, BuiltInRegistries.ITEM),
                OverwriteEntityCatalogue.excludedKinds(level), OverwriteEntityCatalogue.offered(level, true),
                OverwriteEntityCatalogue.offered(level, false));
    }

    static void syncOverwrites(ServerPlayer player) {
        var states = rotp.addons.twoh.overwrite.OverwriteStates.visibleRecords(player).stream().map(state ->
                new OverwriteWire.StateOnSelf(state.operation(), state.option(), state.authorName())).toList();
        send(player, new OverwritesPayload(states));
    }

    public static void sendAscension(ServerPlayer player, int standId, boolean rite) {
        broadcast(player, new AscensionFxPayload(player.getId(), standId, player.level().getGameTime(),
                TwohAscension.DURATION_TICKS, rite));
    }
}
