package rotp.addons.killerqueen.btd;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.IntSupplier;

import javax.annotation.Nullable;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandSkillWalls;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.BitesTheDustDetonateEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.RewindStartEvent;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.api.entity.MobAiPause;
import rotp.core.client.ClientProxy;
import rotp.core.client.input.ClientsideAim;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetAim;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.subsystems.timestop.TimeStopState;
import com.mojang.logging.LogUtils;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.addons.killerqueen.KillerQueenPhase1Spec;
import rotp.addons.killerqueen.entity.KillerQueenGuardEntity;
import rotp.addons.killerqueen.network.BtdBlastPayload;
import rotp.addons.killerqueen.network.BtdCrackPayload;
import rotp.addons.killerqueen.network.BtdCrackSnapshotPayload;
import rotp.addons.killerqueen.network.BtdFlightPayload;
import rotp.addons.killerqueen.network.BtdHostHudPayload;
import rotp.addons.killerqueen.network.BtdPressPayload;
import rotp.addons.killerqueen.network.BtdSequencePayload;
import rotp.addons.killerqueen.network.BtdTargetCuePayload;
import rotp.addons.killerqueen.network.BtdTriggerCuePayload;
import rotp.addons.killerqueen.state.KillerQueenState;
import rotp.addons.killerqueen.state.KillerQueenStateService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Bites the Dust by the owner's rules of 2026-11-18 (DESIGN-btd.md section 3, DECISIONS G3-G6), on the core's
 * whole-world history. Three nodes: the mark ({@code time_mark}) opens a whole-world session; the lodge
 * ({@code put_dust}, 30 ticks) puts Killer Queen into a non-Stand host and rewinds the world to the mark for free, with
 * Killer Queen still in him; every detonation then rewinds to that landing, killed or not. The session's mark is both
 * nodes' moment: after a rewind the core starts the session's journal from the mark again.
 *
 * <p>Runs live in this server process only: a restart, the user's logout or death, his recall and every way out end
 * them. From each landing on the core's fate ledger records what befell creatures and players, and a detonation's
 * rewind brings it about again (DESIGN 3.9, 12); method 2 rewinds on the core's checkpoint chain with its blast
 * settled at the press (3.3, G6).</p>
 */
public final class BitesTheDustService {
    public static final ResourceLocation SOURCE = KillerQueenAddon.id("bites_the_dust");
    private static final AABB WHOLE_LEVEL = new AABB(-3.0E7, -4096.0, -3.0E7, 3.0E7, 4096.0, 3.0E7);
    private static final ResourceLocation RETURN_TO_ZERO = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
    private static final TicketType<UUID> HOST_TICKET = TicketType.create("rotp_kq_btd_host", Comparator.<UUID>naturalOrder());
    // Region distance 2 is ticket level 31, so only the centre chunk ticks entities.
    private static final int HOST_TICKET_DISTANCE = 2;
    public static final TagKey<EntityType<?>> HOSTILE_TAG =
            TagKey.create(Registries.ENTITY_TYPE, KillerQueenAddon.id("bites_the_dust_hostile"));
    public static final TagKey<EntityType<?>> SPARED_TAG =
            TagKey.create(Registries.ENTITY_TYPE, KillerQueenAddon.id("bites_the_dust_spared"));
    /** The harm from the world that Killer Queen, out over its host, blocks part of (owner G7, D2). */
    public static final TagKey<net.minecraft.world.damagesource.DamageType> SHIELDED_TAG =
            TagKey.create(Registries.DAMAGE_TYPE, KillerQueenAddon.id("bites_the_dust_shielded"));

    public static final int MARK_LIFETIME_TICKS = KillerQueenConfig.DEFAULT_MARK_LIFETIME_TICKS;
    public static final int LODGE_TICKS = 30;
    // owner G7 (D1): the lodge in reverse: the tiny Killer Queen works its way out of the host, leaps into the trigger's
    // eye, golden cracks spread over his whole body, then he bursts from within
    public static final int EMERGE_TICKS = LODGE_TICKS;
    public static final int LEAP_TICKS = 10;
    public static final int CRACK_TICKS = 20;
    /** The burst's own look, which the rewind waits out (G7 item 9). */
    public static final int BURST_TICKS = 20;
    public static final int TRIGGER_DELAY_TICKS = EMERGE_TICKS + LEAP_TICKS + CRACK_TICKS;
    public static final int USER_VOICE_TICK = 2;
    public static final int STAND_VOICE_TICK = TRIGGER_DELAY_TICKS - 1;
    public static final float LODGE_STAMINA = 500.0F;
    public static final int LODGE_COOLDOWN_TICKS = 2_000;
    public static final double LODGE_RANGE = 8.0D;
    public static final int HOLD_TICKS = 40;
    public static final int HELD_DEATH_RELEASE_TICKS = 60;
    public static final int HIT_RESET_TICKS = 600;
    public static final int HITS_TO_TRIGGER = 3;
    public static final int GAZE_TICKS = 140;
    public static final double GAZE_DISTANCE = 3.0D;
    public static final double GAZE_LOOK_DEGREES = 15.0D;
    public static final double GAZE_FACE_DEGREES = 35.0D;
    public static final int STAY_TICKS = 100;
    public static final double STAY_DISTANCE = 2.0D;
    public static final int GRACE_TICKS = 10;
    public static final int RETURN_FLIGHT_TICKS = 15;
    public static final double BLAST_VIEW_RANGE = 64.0D;
    public static final int PRESS_TICKS = 24;
    public static final float DESPAIR_HEALTH_SHARE = 0.25F;
    public static final double MANUAL_RESET_RADIUS = 100.0D;
    public static final double TRIGGER_RESET_RADIUS = 50.0D;
    public static final int MAX_PENDING_TRIGGERS = 128;
    public static final int PRESS_DEPTH_TICKS = 6_000;
    public static final int PRESS_STEP_TICKS = 500;
    public static final int PRESS_ENTER_TICKS = 8;
    public static final int AFTER_LANDING_PROTECTION_TICKS = 20;
    // owner G7: the rewind comes only once the bursts have played out: a detonation's after its blast, method 2's after
    // its cracks and bursts
    public static final int DETONATION_HOLD_TICKS = Math.max(HOLD_TICKS, BURST_TICKS);
    public static final int PRESS_REWIND_TICKS = Math.max(PRESS_ENTER_TICKS + HOLD_TICKS, CRACK_TICKS + BURST_TICKS);
    public static final ResourceLocation BLAST_SCENE = KillerQueenAddon.id("bites_the_dust_blast");
    public static final ResourceLocation BLAST_DAMAGE = KillerQueenAddon.id("bite_the_dust");
    public static final ResourceLocation BLAST_EXPLOSION_DAMAGE = KillerQueenAddon.id("bite_the_dust_explosion");

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Map<UUID, Run>> RUNS = new WeakHashMap<>();
    // the players and creatures the blast is striking right now: a killing hit then is held, not a death (DESIGN 3.7)
    private static final Set<UUID> BLASTING = new LinkedHashSet<>();
    private static final Map<MinecraftServer, Map<UUID, HeldDeath>> HELD = new WeakHashMap<>();
    private static final Map<MinecraftServer, ChainSession> CHAINS = new WeakHashMap<>();
    // method 2: the recording that follows everybody while the press charges (the clips' 20 ticks), then the press
    // between its fire and the chain's rewind
    private static final Map<MinecraftServer, Map<UUID, ChargeRecording>> PRESS_RECORDINGS = new WeakHashMap<>();
    private static final Map<MinecraftServer, Map<UUID, Press>> PRESSES = new WeakHashMap<>();
    // King Crimson's erasers by the server tick their running erase was last heard (TimeEraseRunningEvent)
    private static final Map<MinecraftServer, Map<UUID, Integer>> ERASING = new WeakHashMap<>();
    static final String BORN_TAG = "rotp_zkq_btd_born";
    // T9: the holds, by the user whose rewind each belongs to
    private static final Map<MinecraftServer, Map<UUID, Hold>> HOLDS = new WeakHashMap<>();

    private static final Map<Entity, CrackWindow> CRACK_WINDOWS = new WeakHashMap<>();

    private record CrackWindow(int duration, IntSupplier elapsed) {}

    private BitesTheDustService() {}

    public enum ResetResult {
        SUCCESS(""),
        NO_MARKER("killer_queen_btd_no_marker"),
        WRONG_OWNER("killer_queen_btd_wrong_owner"),
        HISTORY_NOT_READY("killer_queen_btd_history_not_ready"),
        HISTORY_BUDGET("killer_queen_btd_history_budget"),
        ENTITY_LIMIT("killer_queen_btd_entity_limit"),
        UNLOADED_TARGET("killer_queen_btd_unloaded_target"),
        COMMIT_FAILED("killer_queen_btd_commit_failed"),
        NO_GRAB("killer_queen_btd_needs_grab"),
        NO_DESPAIR("killer_queen_btd_needs_despair"),
        NO_CHECKPOINT("killer_queen_btd_no_checkpoint");

        private final String conditionKey;

        ResetResult(String conditionKey) {
            this.conditionKey = conditionKey;
        }

        public String conditionKey() {
            return conditionKey;
        }
    }

    /** Why a run ended (DESIGN 3.9, 3.10). */
    public enum EndCause {
        RECALL, REMOVE_MARK, LIFETIME, SESSION_CLOSED, OWNER_DEATH, OWNER_LOGOUT, STAND_LOST, HOST_LOST,
        RETURN_TO_ZERO, DISABLER, MANDOM, REWIND_FAILED, NEW_MARK
    }

    public enum Phase { MARKED, LODGING, HOLD_LODGE, LODGED, PENDING, HOLD_DETONATION }

    static final class Run {
        final UUID owner;
        WholeWorldSession session;
        long markGameTime;
        Phase phase = Phase.MARKED;
        @Nullable
        UUID host;
        @Nullable
        HostChunk hostChunk;
        @Nullable
        LivingEntity trackedHost;
        @Nullable
        LivingEntity joiningHost;
        int lodgeAge;
        int standId = -1;
        boolean standWasOut;
        boolean hostAtMark;
        int holdAge;
        int loops;
        // the one who set it off: a player, or for a creature host a creature (owner G7)
        @Nullable
        UUID triggerPlayer;
        int pendingAge;
        // owner G7: the damage other creatures' attacks on a creature host or its guard added up to, before the block
        float creatureDamage;
        long lastCreatureHitTick;
        // one blow that reaches the host and the guard together counts once
        @Nullable
        DamageSource lastCreatureSource;
        long pendingStartGameTime;
        @Nullable Blast queuedBlast;
        @Nullable Blast landed;
        long freeLodgeAt = -1;
        final Map<UUID, Hits> hits = new HashMap<>();
        // pass 4g: the flung bodies that crashed into the host or its guard: who threw each and when it last crashed
        final Map<UUID, Crash> crashes = new HashMap<>();
        final Map<UUID, int[]> gazes = new HashMap<>();
        final Map<UUID, int[]> stays = new HashMap<>();
        // owner G7 (A): who stood within the stay's 2 blocks at the last landing, by the ticks he has spent out of them
        // since; his stay counts again only once he has left them for longer than the grace
        final Map<UUID, Integer> stayDisarmed = new HashMap<>();
        final BitesTheDustGuard guard = new BitesTheDustGuard();
        // the targets who were erasing time at the blast: they escape it, its rewind and its fate even when their erase
        // ends during the hold (DECISIONS 5)
        final Set<UUID> escapedByErase = new LinkedHashSet<>();
        float sentGaze = -1.0F;
        float sentStay = -1.0F;
        @Nullable
        LedgerRecording recording;
        // A zero over a landing restarts the recording at the mark, partway through the earlier loop.
        int recordingLead;
        @Nullable
        LedgerSession fate;
        // owner G7: the fated blast results whose cracks were started, true while they still run, for fateCracksOf
        final Map<FateNode, Boolean> fateCracks = new java.util.IdentityHashMap<>();
        @Nullable
        LedgerSession fateCracksOf;
        int fateCracksFrom;
        // owner G3-5: who began to erase time while that fate ran, and so is out of what is left of it
        final Set<UUID> erasedOutOfFate = new LinkedHashSet<>();
        @Nullable
        LedgerSession erasedOutOf;
        // pass 4d (row 39): the players killed since the landing, what their deaths dropped, and every player's game mode
        // at the landing; the rewind brings them back as they were then
        final Set<UUID> diedInLoop = new LinkedHashSet<>();
        final Map<UUID, Set<UUID>> loopDrops = new HashMap<>();
        final Map<UUID, net.minecraft.world.level.GameType> landingModes = new HashMap<>();

        Run(UUID owner, WholeWorldSession session) {
            this.owner = owner;
            this.session = session;
        }

        boolean lodged() {
            return phase != Phase.MARKED && phase != Phase.LODGING;
        }

        @Nullable
        UUID pendingTrigger() {
            return queuedBlast == null ? triggerPlayer : queuedBlast.trigger();
        }
    }

    private record Blast(@Nullable UUID trigger, long landedAt, long recordedFrom) {}

    private record HostChunk(ServerLevel level, ChunkPos pos) {
        void release(UUID owner) {
            level.getChunkSource().removeRegionTicket(HOST_TICKET, pos, HOST_TICKET_DISTANCE, owner);
        }
    }

    record HeldDeath(UUID owner, long heldAt, LivingEntity body) {}

    /**
     * @param rewindPoint the game time the rewind goes back to
     * @param until       the last server tick of the hold
     */
    private record Hold(UUID owner, long rewindPoint, int until) {
        boolean isOn(MinecraftServer server) {
            return server.getTickCount() <= until;
        }

        /** Whether a rule of the core's TimeImmunities leaves them out of the rewind. */
        boolean spares(Entity entity) {
            return TimeImmunities.exemptFromRewind(entity, rewindPoint, new TimeImmunities.Rewinder(SOURCE, owner));
        }
    }

    record ChargeRecording(LedgerRecording recording, int startTick) {}

    // a fired press waiting for its hold, then the chain's rewind (DESIGN 3.3)
    static final class Press {
        final UUID owner;
        final UUID host;
        final Ledger settled;
        final int landingAge;
        final long fired;
        @Nullable StandPower payer;
        float staminaPaid;
        int cooldownSet = -1;
        // the ones its blast takes: they crack now and burst at CRACK_TICKS, a look only (G7)
        final List<UUID> cracked;
        int age;

        Press(UUID owner, UUID host, Ledger settled, int landingAge, List<UUID> cracked, long fired) {
            this.owner = owner;
            this.host = host;
            this.settled = settled;
            this.landingAge = landingAge;
            this.fired = fired;
            this.cracked = List.copyOf(cracked);
        }
    }

    // ---------------------------------------------------------------- registration

    /** The fate ledger's kinds of Bites the Dust: the press's settled explosion, and the blast's picture. */
    public static void registerFate() {
        FateLedger.registerSceneKind(BLAST_SCENE, (server, node) -> showSceneBlast(server, node));
        for (ResourceLocation cause : List.of(SOURCE, BLAST_DAMAGE, BLAST_EXPLOSION_DAMAGE)) {
            // owner G7: the fated result's burst, after the cracks tickFateCracks started; it ends them
            FateLedger.registerCauseVisual(cause, (subject, node) -> {
                if (subject.level() instanceof ServerLevel level) {
                    sendCracks(subject, 0);
                    sendBlast(level, List.of(subject.position().add(0.0D, subject.getBbHeight() * 0.5D, 0.0D)), true);
                }
            });
        }
    }

    private static void showSceneBlast(MinecraftServer server, FateNode node) {
        CompoundTag place = node.payload();
        ResourceLocation dimension = ResourceLocation.tryParse(place.getString("Dimension"));
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().equals(dimension)) {
                sendBlast(level, List.of(new Vec3(place.getDouble("X"), place.getDouble("Y"), place.getDouble("Z"))), true);
            }
        }
    }

    /** The golden cracks over {@code body} for everyone who sees it, himself included; 0 takes them off (G7). */
    static void sendCracks(Entity body, int ticks) {
        MinecraftServer server = body.getServer();
        if (server != null) {
            int started = server.getTickCount();
            sendCracks(body, ticks, () -> server.getTickCount() - started);
        }
    }

    private static void sendCracks(Entity body, int ticks, IntSupplier elapsed) {
        if (ticks > 0) {
            CRACK_WINDOWS.put(body, new CrackWindow(ticks, elapsed));
        }
        else {
            CRACK_WINDOWS.remove(body);
        }
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(body, new BtdCrackPayload(body.getId(), ticks));
    }

    public static void syncCracks(ServerPlayer viewer, Entity body) {
        CrackWindow window = CRACK_WINDOWS.get(body);
        if (window != null && body.isAlive() && viewer.level() == body.level() && viewer.connection != null
                && viewer.connection.hasChannel(BtdCrackSnapshotPayload.TYPE)) {
            int elapsed = window.elapsed().getAsInt();
            if (elapsed >= 0 && elapsed < window.duration()) {
                PacketDistributor.sendToPlayer(viewer,
                        new BtdCrackSnapshotPayload(body.getId(), elapsed, window.duration()));
            }
        }
    }

    private static void sendBlast(ServerLevel level, List<Vec3> places, boolean fated) {
        BtdBlastPayload blast = new BtdBlastPayload(places, 1.0F, fated);
        for (ServerPlayer viewer : level.players()) {
            if (places.stream().anyMatch(place -> place.distanceTo(viewer.position()) <= BLAST_VIEW_RANGE)) {
                PacketDistributor.sendToPlayer(viewer, blast);
            }
        }
    }

    /** The participant that carries Killer Queen in its host over every rewind of a Bites the Dust session. */
    public static void registerHistoryParticipant() {
        HistoryParticipants.register(new HistoryParticipant() {
            @Override
            public ResourceLocation id() {
                return SOURCE;
            }

            @Override
            public void afterPlayerRestored(ServerPlayer player, HistorySession session, RewindRequest request) {
                if (RETURN_TO_ZERO.equals(session.source()) && player.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)) {
                    // A defused or recalled bomb no longer has a session behind its saved marker.
                    KillerQueenState state = KillerQueenAddon.state(player);
                    Run active = run(player);
                    if (state.hasBitesTheDustMarker() && (active == null
                            || !active.session.id().equals(state.bitesTheDustMarkerEpoch()))) {
                        state.clearBitesTheDust();
                    }
                }
                if (!SOURCE.equals(session.source()) || player.getServer() == null) {
                    return;
                }
                Run run = runs(player.getServer()).get(player.getUUID());
                if (run != null && run.host != null) {
                    restoreLodgedVictim(player, run);
                    forceUnsummon(player);
                }
            }
        });
    }

    public static void registerWorldEffects() {
        WorldEffects.register(KillerQueenAddon.MOD_ID, BitesTheDustService::listWorldEffects);
    }

    private static List<WorldEffects.Effect> listWorldEffects(ServerLevel level) {
        MinecraftServer server = level.getServer();
        Map<UUID, Run> active;
        synchronized (RUNS) {
            active = RUNS.getOrDefault(server, Map.of());
        }
        List<WorldEffects.Effect> effects = new ArrayList<>();
        for (Run run : active.values()) {
            if (!run.lodged() || run.hostChunk == null || run.session.state() != HistorySession.State.OPEN) {
                continue;
            }
            // The anchor follows the host, whose ticket keeps its location while it loads.
            LivingEntity host = host(server, run);
            if (host != null ? !host.isAlive() || host.level() != level : run.hostChunk.level() != level) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
            if (owner == null || !owner.isAlive() || !KillerQueenAddon.isKillerQueenUser(owner)) {
                continue;
            }
            long elapsed = Math.max(0L, server.overworld().getGameTime() - run.markGameTime);
            effects.add(new WorldEffects.Effect(run.session.id().toString(), owner, WorldEffects.Type.REWIND_ANCHOR,
                    Component.translatable("rotp_zkq.ability.bite_the_dust"),
                    new WorldEffects.Magnitude(elapsed, "ticks"), null,
                    by -> cancelWorldEffect(server, run, owner), null));
        }
        return effects;
    }

    private static boolean cancelWorldEffect(MinecraftServer server, Run run, ServerPlayer owner) {
        if (WorldHistory.isApplying(server)) {
            return false;
        }
        end(server, run, EndCause.DISABLER, owner);
        return true;
    }

    // ---------------------------------------------------------------- queries

    @Nullable
    static Run run(ServerPlayer owner) {
        return owner.getServer() != null ? runs(owner.getServer()).get(owner.getUUID()) : null;
    }

    public static boolean isLodged(@Nullable Entity user) {
        if (!(user instanceof Player player)) {
            return false;
        }
        if (player.level().isClientSide()) {
            return player.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)
                    && KillerQueenAddon.state(player).hasBitesTheDustVictim();
        }
        Run run = player instanceof ServerPlayer serverPlayer ? run(serverPlayer) : null;
        return run != null && run.host != null;
    }

    /** The host is already bound, including the pauses before a rewind. */
    public static boolean hasLodgedHost(@Nullable Entity user) {
        if (user instanceof ServerPlayer owner) {
            Run run = run(owner);
            return run != null && run.host != null && run.lodged();
        }
        return isLodged(user);
    }

    @Nullable
    public static Phase phase(ServerPlayer owner) {
        Run run = run(owner);
        return run != null ? run.phase : null;
    }

    public static int loops(ServerPlayer owner) {
        Run run = run(owner);
        return run != null ? run.loops : 0;
    }

    @Nullable
    public static UUID hostOf(ServerPlayer owner) {
        Run run = run(owner);
        return run != null ? run.host : null;
    }

    @Nullable
    public static KillerQueenGuardEntity guardOf(ServerPlayer owner) {
        Run run = run(owner);
        LivingEntity host = run != null ? host(owner.getServer(), run) : null;
        return host != null && host.level() instanceof ServerLevel level ? run.guard.entity(level) : null;
    }

    @Nullable
    public static HistorySession sessionOf(ServerPlayer owner) {
        Run run = run(owner);
        return run != null ? run.session : null;
    }

    public static boolean isHeldDead(LivingEntity entity) {
        MinecraftServer server = entity.getServer();
        return server != null && HELD.getOrDefault(server, Map.of()).containsKey(entity.getUUID());
    }

    // ---------------------------------------------------------------- the mark (3.1)

    public static boolean markTime(ServerPlayer owner) {
        return markTimeResult(owner) == HistoryRefusal.NONE;
    }

    /** Opens the whole-world session; a refusal changes nothing and costs nothing. */
    public static HistoryRefusal markTimeResult(ServerPlayer owner) {
        if (!KillerQueenAddon.isKillerQueenUser(owner)) {
            return HistoryRefusal.SERVER_UNAVAILABLE;
        }
        MinecraftServer server = owner.getServer();
        if (runs(server).containsKey(owner.getUUID())) {
            return HistoryRefusal.SESSION_LIMIT;
        }
        OpenResult<WholeWorldSession> opened = WorldHistory.openWholeWorld(server,
                WholeWorldRequest.of(SOURCE, owner.getUUID())
                        .withRange(WholeWorldRequest.Range.NEAR_PLAYERS)
                        .keepSavedData(BitesTheDustVictimIndex.FILE_NAME));
        if (!opened.opened()) {
            return opened.refusal();
        }
        Run run = new Run(owner.getUUID(), opened.session());
        run.markGameTime = owner.serverLevel().getGameTime();
        noteLanding(server, run);
        runs(server).put(owner.getUUID(), run);
        // the safe point of this tick comes after the mark's sample; each committed rewind of the session then starts
        // the recording again at its landing
        WorldHistory.runAtSafePoint(server, () -> startRecording(server, run));
        KillerQueenState state = KillerQueenAddon.state(owner);
        state.setBitesTheDustMarker(
                owner.serverLevel().getDayTime(),
                run.markGameTime,
                owner.serverLevel().dimension().location(),
                run.session.id(),
                List.of());
        BitesTheDustVictimIndex.get(server).releaseOwner(owner.getUUID());
        KillerQueenAddon.syncState(owner);
        return HistoryRefusal.NONE;
    }

    /** {@code remov_mark}: the mark ends before a lodge. */
    public static boolean removeTimeMarker(ServerPlayer owner) {
        if (owner.getServer() != null && WorldHistory.isApplying(owner.getServer())) {
            return false;
        }
        Run run = run(owner);
        if (run != null) {
            end(owner.getServer(), run, EndCause.REMOVE_MARK, owner);
            return true;
        }
        return clearPersistent(owner);
    }

    // ---------------------------------------------------------------- the lodge (3.2)

    public static boolean selectVictim(ServerPlayer owner, LivingEntity victim) {
        return startLodge(owner, victim);
    }

    /** {@code put_dust}: Killer Queen goes to the host over 30 ticks; nothing is paid if it is interrupted. */
    public static boolean startLodge(ServerPlayer owner, LivingEntity host) {
        Run run = run(owner);
        StandPower power = StandPower.get(owner);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        if (run == null
                || run.phase != Phase.MARKED
                // a mark of this tick is still OPENING; its sample is in long before the lodge lands
                || run.session.state() == HistorySession.State.CLOSED
                || stand == null
                || !validVictim(owner, host)
                || isOtherUsersVictim(owner, host)
                || stand.distanceTo(host) > LODGE_RANGE * StandUserSize.stand(owner).reachScale()
                || power.isAbilityOnCooldown(KillerQueenAddon.PUT_DUST_NAME)
                || power.usesStamina() && !power.isStaminaInfinite() && power.getStamina() < LODGE_STAMINA) {
            return false;
        }
        run.phase = Phase.LODGING;
        run.host = host.getUUID();
        run.lodgeAge = 0;
        run.standId = stand.getId();
        run.standWasOut = true;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner,
                new BtdFlightPayload(BtdFlightPayload.LODGE, stand.getId(), host.getId(), LODGE_TICKS));
        return true;
    }

    private static void tickLodging(MinecraftServer server, ServerPlayer owner, Run run) {
        LivingEntity host = host(server, run);
        StandPower power = StandPower.get(owner);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        if (host == null
                || !host.isAlive()
                || stand == null
                || stand.getId() != run.standId
                || stand.distanceTo(host) > LODGE_RANGE * StandUserSize.stand(owner).reachScale()
                || TimeStopState.shouldFreezeOnServer(owner)
                || rotp.core.init.ModStatusEffects.isStunned(stand)) {
            run.phase = Phase.MARKED;
            run.host = null;
            // a lodge flight of 0 ticks tells the clients it was interrupted: the Stand is drawn whole again
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner,
                    new BtdFlightPayload(BtdFlightPayload.LODGE, run.standId, host != null ? host.getId() : -1, 0));
            return;
        }
        if (++run.lodgeAge < LODGE_TICKS) {
            return;
        }
        run.freeLodgeAt = host.level().getGameTime();
        announce(server, owner, host);
        if (power.usesStamina() && !power.isStaminaInfinite()) {
            power.consumeStamina(LODGE_STAMINA);
        }
        power.setAbilityCooldown(KillerQueenAddon.PUT_DUST_NAME, LODGE_COOLDOWN_TICKS);
        long age = server.overworld().getGameTime() - run.markGameTime;
        run.hostAtMark = !bornAfter(host, run.markGameTime, age);
        bindHost(owner, run, host);
        // 3.11: one bomb at a time
        KillerQueenStateService.clearPrimaryBomb(owner);
        KillerQueenStateService.clearBlockBomb(owner);
        KillerQueenStateService.recallSheerHeart(owner);
        if (host instanceof ServerPlayer playerHost) {
            PacketDistributor.sendToPlayer(playerHost,
                    new BtdHostHudPayload(true, 0.0F, 0.0F, owner.getGameProfile().getName()));
        }
        PacketDistributor.sendToPlayer(owner, new BtdSequencePayload(BtdSequencePayload.ACTIVATION, HOLD_TICKS,
                owner.serverLevel().getDayTime(), dayTimeAtMark(owner)));
        run.phase = Phase.HOLD_LODGE;
        run.holdAge = 0;
        holdStill(server, run.owner, run.session.markGameTime(), HOLD_TICKS + AFTER_LANDING_PROTECTION_TICKS);
    }

    private static void bindHost(ServerPlayer owner, Run run, LivingEntity host) {
        run.host = host.getUUID();
        LOGGER.info("Bites the Dust of {} lodged in {} {} (entity {}) at {} in {}", run.owner,
                EntityType.getKey(host.getType()), host.getUUID(), host.getId(), host.blockPosition(),
                host.level().dimension().location());
        BitesTheDustVictimIndex.get(owner.getServer()).reconcile(
                owner.getUUID(),
                host.getUUID(),
                host.level().dimension().location(),
                run.session.id(),
                owner.serverLevel().dimension().location(),
                run.markGameTime);
        KillerQueenAddon.state(owner).selectBitesTheDustVictim(
                host.getUUID(), host.level().dimension().location());
        keepHostChunk(run, host);
        forceUnsummon(owner);
        KillerQueenAddon.syncState(owner);
    }

    /**
     * A compatibility path for callers that already hold a host: marks and lodges at once, with no free rewind
     * (the lodge node is the mark).
     */
    public static boolean armBitesTheDust(
            ServerPlayer owner, UUID victimUuid, long legacyMarkerGameTime, ResourceLocation victimDimension) {
        if (run(owner) == null && !markTime(owner)) {
            return false;
        }
        Run run = run(owner);
        LivingEntity host = findLiving(owner.getServer(), victimUuid);
        if (run == null || host == null || !validVictim(owner, host)) {
            return false;
        }
        run.standWasOut = StandUtil.getSummonedStand(owner) != null;
        run.hostAtMark = true;
        bindHost(owner, run, host);
        run.phase = Phase.LODGED;
        return true;
    }

    // ---------------------------------------------------------------- method 2 (3.3)

    /** {@code kq_reset}, method 2's press: checked at the press and at the fire. */
    public static ResetResult checkPress(ServerPlayer owner) {
        if (!KillerQueenAddon.isKillerQueenUser(owner)) {
            return ResetResult.WRONG_OWNER;
        }
        if (isLodged(owner)) {
            return ResetResult.COMMIT_FAILED;
        }
        StandEntity stand = StandUtil.getSummonedStand(owner);
        LivingEntity grabbed = stand != null ? LivingComponentGrab.getEntityGrabbedBy(stand) : null;
        if (grabbed == null || !validVictim(owner, grabbed)) {
            return ResetResult.NO_GRAB;
        }
        if (owner.getHealth() >= owner.getMaxHealth() * DESPAIR_HEALTH_SHARE) {
            return ResetResult.NO_DESPAIR;
        }
        return ResetResult.SUCCESS;
    }

    /**
     * The press fired: its blast is settled now, nobody hurt, and comes due when its moment comes round again after the
     * chain's rewind (G6); Killer Queen enters the grabbed creature, the hold, then the rewind ({@link #tickPresses}).
     */
    public static ResetResult resetDay(ServerPlayer owner) {
        ResetResult check = checkPress(owner);
        MinecraftServer server = owner.getServer();
        ChainSession chain = server != null ? chain(server) : null;
        if (check == ResetResult.SUCCESS && (chain == null || !chain.canRewind())) {
            check = pressFailure(HistoryRuntime.checkpointRefusal(chain));
        } else if (check == ResetResult.SUCCESS && PRESSES.getOrDefault(server, Map.of()).containsKey(owner.getUUID())) {
            check = ResetResult.COMMIT_FAILED;
        } else if (check == ResetResult.SUCCESS) {
            HistoryRefusal refusal = HistoryRuntime.rewindRefusal(chain);
            if (refusal != HistoryRefusal.NONE) {
                check = pressFailure(refusal);
            }
        }
        if (check != ResetResult.SUCCESS) {
            pressStopped(owner);
            return check;
        }
        announce(server, owner, owner);
        StandEntity stand = StandUtil.getSummonedStand(owner);
        LivingEntity host = LivingComponentGrab.getEntityGrabbedBy(stand);
        int age = chain.landingAge();
        ServerLevel level = owner.serverLevel();
        Vec3 fist = stand.position().add(0.0D, stand.getBbHeight() * 0.6D, 0.0D);
        FateCause cause = FateCause.ofDamageType(BLAST_DAMAGE, SOURCE).withAttacker(owner);
        List<SettledNode> nodes = new ArrayList<>();
        List<UUID> cracked = new ArrayList<>();
        for (LivingEntity target : targets(level, fist, host, owner.getUUID())) {
            BitesTheDustBlast.Settled settled = BitesTheDustBlast.settle(target, owner);
            if (settled == null) {
                continue;
            }
            nodes.add(settled.dies()
                    ? SettledNode.death(target.getUUID(), age, cause, true)
                    : SettledNode.injury(target.getUUID(), age, settled.healthAfter(), target.getMaxHealth(), cause, true));
            // owner G7: each one it takes cracks and bursts now, a look only; the harm comes at its moment
            cracked.add(target.getUUID());
            sendCracks(target, CRACK_TICKS);
        }
        // with nobody in range the fist's fireball stands for the blast, now and at its moment
        if (cracked.isEmpty()) {
            CompoundTag place = new CompoundTag();
            place.putDouble("X", fist.x);
            place.putDouble("Y", fist.y);
            place.putDouble("Z", fist.z);
            place.putString("Dimension", level.dimension().location().toString());
            nodes.add(SettledNode.scene(BLAST_SCENE, age, place, cause));
        }
        Ledger settledBlast = FateLedger.settled(server, SOURCE, nodes);
        pressStopped(owner);
        if (cracked.isEmpty()) {
            sendBlast(level, List.of(fist), false);
        }
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner,
                new BtdFlightPayload(BtdFlightPayload.PRESS_ENTER, stand.getId(), host.getId(), PRESS_ENTER_TICKS));
        PacketDistributor.sendToPlayer(owner, new BtdSequencePayload(BtdSequencePayload.ACTIVATION,
                PRESS_REWIND_TICKS, level.getDayTime(), level.getDayTime() - age));
        PRESSES.computeIfAbsent(server, ignored -> new HashMap<>()).put(owner.getUUID(),
                new Press(owner.getUUID(), host.getUUID(), settledBlast, age, cracked, level.getGameTime()));
        holdStill(server, owner.getUUID(), chain.landingGameTime(),
                PRESS_REWIND_TICKS + AFTER_LANDING_PROTECTION_TICKS);
        return ResetResult.SUCCESS;
    }

    // ---------------------------------------------------------------- the recall and the ends (3.9, 3.10)

    /** {@code quit_dust}: Killer Queen comes back; Bites the Dust ends. */
    public static boolean removeVictim(ServerPlayer owner) {
        Run run = run(owner);
        if (run == null || run.host == null) {
            // a victim the state kept with no lodged run behind it (an old save, a lost run) still goes
            if (owner.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)
                    && KillerQueenAddon.state(owner).clearBitesTheDustVictim()) {
                KillerQueenAddon.syncState(owner);
                return true;
            }
            return false;
        }
        end(owner.getServer(), run, EndCause.RECALL, owner);
        return true;
    }

    public static void end(ServerPlayer owner, EndCause cause) {
        Run run = run(owner);
        if (run != null) {
            end(owner.getServer(), run, cause, owner);
        }
    }

    static void end(MinecraftServer server, Run run, EndCause cause) {
        end(server, run, cause, null);
    }

    // known: the owner the caller holds; a player added straight to a level is not in the player list
    private static void end(MinecraftServer server, Run run, EndCause cause, @Nullable ServerPlayer known) {
        if (!runs(server).remove(run.owner, run)) {
            return;
        }
        HostChunk previousChunk = run.hostChunk;
        releaseHostChunk(run);
        LivingEntity host = host(server, run);
        if (host != null && host.level() instanceof ServerLevel level) {
            run.guard.discard(level);
        } else if (previousChunk != null) {
            run.guard.discard(previousChunk.level());
        }
        releaseHeldDeaths(server, run.owner);
        if (run.recording != null) {
            run.recording.close();
        }
        if (run.fate != null) {
            run.fate.end(KillerQueenAddon.id("bites_the_dust/" + cause.name().toLowerCase(Locale.ROOT)));
        }
        // G4 item 5: an ended fate brings nothing about, so no cracks run ahead of it either
        stopFateCracks(server, run);
        if (run.session.state() != HistorySession.State.CLOSED) {
            run.session.close();
        }
        ServerPlayer owner = known != null && known.getUUID().equals(run.owner)
                ? known
                : server.getPlayerList().getPlayer(run.owner);
        UUID pending = run.pendingTrigger();
        LivingEntity trigger = pending != null ? findLiving(server, pending) : null;
        if (trigger != null) {
            if (trigger instanceof ServerPlayer player) {
                clearTriggerPresentation(player);
            }
            sendCracks(trigger, 0);
        }
        if (host instanceof ServerPlayer playerHost) {
            PacketDistributor.sendToPlayer(playerHost, new BtdHostHudPayload(false, 0.0F, 0.0F, null));
        }
        BitesTheDustVictimIndex.get(server).releaseOwner(run.owner);
        if (owner != null) {
            // pass 4d: his client is told even when the server's copy was already clear, or his slot stays on the recall
            if (!clearPersistent(owner) && owner.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)) {
                KillerQueenAddon.syncState(owner);
            }
            if (host != null && run.host != null) {
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner, run.phase == Phase.LODGING
                        ? new BtdFlightPayload(BtdFlightPayload.LODGE, run.standId, host.getId(), 0)
                        : new BtdFlightPayload(BtdFlightPayload.RETURN, host.getId(), owner.getId(),
                                RETURN_FLIGHT_TICKS, skinOf(owner)));
            }
            StandPower power = StandPower.get(owner);
            // during the lodge's flight Killer Queen is still the user's own summon
            if (run.host != null
                    && run.phase != Phase.LODGING
                    && run.standWasOut
                    && owner.isAlive()
                    && cause != EndCause.STAND_LOST
                    && power != null
                    && power.getPowerType() == KillerQueenAddon.KILLER_QUEEN.get()
                    && !power.isSummoned()) {
                power.getPowerType().summon(owner, power);
            }
            if (cause == EndCause.SESSION_CLOSED) {
                HistoryCloseReason reason = run.session.closeReason();
                if (reason == HistoryCloseReason.BUDGET) {
                    owner.displayClientMessage(Component.translatable("rotp_zkq.bites_the_dust.mark_closed_budget"), false);
                } else if (reason == HistoryCloseReason.FAILED || reason == HistoryCloseReason.LEVEL_UNLOADED
                        || reason == HistoryCloseReason.BARRIER || reason == HistoryCloseReason.MARK_UNDONE) {
                    owner.displayClientMessage(Component.translatable("rotp_zkq.bites_the_dust.mark_closed"), false);
                }
            }
        }
        LOGGER.info("Bites the Dust of {} ended: {}", run.owner, cause);
    }

    private static boolean clearPersistent(ServerPlayer owner) {
        if (!owner.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)) {
            return false;
        }
        boolean changed = KillerQueenAddon.state(owner).clearBitesTheDust();
        if (changed) {
            KillerQueenAddon.syncState(owner);
        }
        return changed;
    }

    // ---------------------------------------------------------------- protection, the guard, hit triggers (3.4, 3.5a)

    public static void handleIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        MinecraftServer server = victim.getServer();
        if (victim.level().isClientSide() || server == null || event.getAmount() <= 0.0F) {
            return;
        }
        if (isHeldDead(victim)) {
            event.setCanceled(true);
            return;
        }
        if (victim instanceof Player && isHeldStill(server) && !FateLedger.isFate(event.getSource())
                && !FateLedger.isApplying()
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            return;
        }
        Run run = victim instanceof KillerQueenGuardEntity guard
                ? runForGuard(server, guard)
                : runForHost(server, victim);
        if (run == null) {
            return;
        }
        LivingEntity attacker = resolveAttacker(blowSource(event.getSource()));
        if (!(victim instanceof KillerQueenGuardEntity)
                && (attacker == null || attacker.getUUID().equals(victim.getUUID()))) {
            // owner G7 (D2): the world's harm, or the host's own: Killer Queen comes out over him and blocks part of what
            // a guard can block; the rest lands in full
            if (event.getSource().is(SHIELDED_TAG)) {
                run.guard.shield(victim, run.owner);
                event.setAmount(shieldedDamage(event.getAmount()));
            }
            return;
        }
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            // it lands (an operator's /kill, Gold Experience Requiem's attacks); someone's blow still counts (row 35)
            if (event.getSource().getEntity() != null) {
                attempted(server, run, event.getSource(), event.getAmount());
            }
            return;
        }
        event.setCanceled(true);
        blockedAttempt(server, run, event.getSource(), event.getAmount());
    }

    /** What Killer Queen lets through of {@code amount} when it blocks for its host: the core's Stand block, whole. */
    public static float shieldedDamage(float amount) {
        return amount * (1.0F - StandStatFormulas.getPhysicalResistance(
                KillerQueenPhase1Spec.DURABILITY, KillerQueenPhase1Spec.POWER, 1.0F, amount));
    }

    /**
     * The guard is invulnerable, so {@code LivingEntity.hurt} returns before it posts the incoming-damage event: the
     * guard's own hurt hands every attempt on it here (owner G4 Q1: an attack on Killer Queen counts as one on the host).
     * The world's harm to the guard itself (the lava it stands in over its host) is no attempt.
     */
    public static void guardAttacked(KillerQueenGuardEntity guard, DamageSource damage, float amount) {
        MinecraftServer server = guard.getServer();
        Run run = server != null ? runForGuard(server, guard) : null;
        if (run != null && run.lodged() && blowSource(damage) != null) {
            blockedAttempt(server, run, damage, amount);
        }
    }

    private static void blockedAttempt(MinecraftServer server, Run run, DamageSource damage, float amount) {
        boolean armed = run.phase == Phase.LODGED;
        attempted(server, run, damage, amount);
        // A shot that reached the normal block can still start the countdown when the early catch missed its chance.
        if (armed && run.phase == Phase.PENDING && damage.getDirectEntity() instanceof Projectile shot
                && shot.level() instanceof ServerLevel level
                && BitesTheDustGuard.canThrowBack(shot, run.guard.entity(level))) {
            shot.discard();
        }
    }

    /**
     * Owner G11 (「…奪取投射物再扔回來」): a projectile shot at the host, or at Killer Queen over him, is by chance
     * ({@link KillerQueenConfig#guardThrowBackChance}) caught before it lands and thrown back at its shooter. Star
     * Platinum has no such skill in the core or in 1.16; this is the core's deflection turned on the shooter. The shot
     * still counts as his attack (owner G8). The trigger shot and any catch during the countdown are stopped.
     */
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        net.minecraft.world.entity.projectile.Projectile projectile = event.getProjectile();
        MinecraftServer server = projectile.getServer();
        if (server == null || projectile.level().isClientSide()
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)) {
            return;
        }
        Entity struck = hit.getEntity();
        Run run = struck instanceof KillerQueenGuardEntity guard ? runForGuard(server, guard)
                : struck instanceof LivingEntity living ? runForHost(server, living) : null;
        LivingEntity host = run != null ? host(server, run) : null;
        LivingEntity shooter = resolveAttacker(projectile.getOwner());
        if (host == null || StoppedTime.holds(host) || shooter == null || shooter.getUUID().equals(host.getUUID())
                || shooter.getUUID().equals(run.owner) || shooter.level() != projectile.level()
                || !BitesTheDustGuard.canThrowBack(projectile, run.guard.entity((ServerLevel) host.level()))
                || projectile.getRandom().nextDouble() >= KillerQueenConfig.guardThrowBackChance()) {
            return;
        }
        event.setCanceled(true);
        DamageSource shot = projectile instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow
                ? projectile.damageSources().arrow(arrow, shooter)
                : projectile.damageSources().thrown(projectile, shooter);
        attempted(server, run, shot, wouldDeal(projectile));
        if (run.phase == Phase.PENDING) {
            projectile.discard();
        } else {
            run.guard.throwBack(host, projectile, shooter, run.owner);
        }
    }

    // what the shot would have dealt, for a creature host's count: an arrow's as AbstractArrow.onHitEntity reckons it;
    // another projectile's damage is its own business, and it counts as an attack of none
    private static float wouldDeal(net.minecraft.world.entity.projectile.Projectile projectile) {
        if (projectile instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow) {
            return net.minecraft.util.Mth.ceil(net.minecraft.util.Mth.clamp(
                    arrow.getDeltaMovement().length() * arrow.getBaseDamage(), 0.0D, Integer.MAX_VALUE));
        }
        return 0.0F;
    }

    private static void attempted(MinecraftServer server, Run run, DamageSource damage, float amount) {
        LivingEntity host = host(server, run);
        if (host == null) {
            return;
        }
        Entity source = blowSource(damage);
        LivingEntity attacker = resolveAttacker(source);
        // owner G7 (D2): what the host does himself never sets his bomb off, and the guard never takes him for a threat
        if (attacker != null && attacker.getUUID().equals(host.getUUID())) {
            return;
        }
        run.guard.onAttempt(host, attacker != null ? attacker : source, run.owner);
        if (isSameFlightsCrash(server, run, damage, source)) {
            return;
        }
        // owner G8: an attacker's count has no distance; whoever reaches his threshold sets it off wherever he is
        if (attacker instanceof ServerPlayer player
                && canSetItOff(player)
                && !FateLedger.isFate(damage)
                && !FateLedger.isApplying()
                && !player.getUUID().equals(run.owner)
                && run.phase == Phase.LODGED) {
            long now = server.getTickCount();
            Hits hits = run.hits.computeIfAbsent(player.getUUID(), ignored -> new Hits());
            // one blow that reaches the host and the guard together (a sweep, a blast) is one attack
            if (hits.lastSource == damage) {
                return;
            }
            boolean startedAgain = hits.count > 0 && now - hits.lastTick > HIT_RESET_TICKS;
            if (startedAgain) {
                hits.count = 0;
            }
            hits.count++;
            hits.lastTick = now;
            hits.lastSource = damage;
            LOGGER.info("Bites the Dust of {}: attack {} of {} by {} ({}){}", run.owner, hits.count, HITS_TO_TRIGGER,
                    player.getGameProfile().getName(), describe(damage, player),
                    startedAgain ? ", counted from 1 again after more than " + HIT_RESET_TICKS / 20 + " s" : "");
            if (hits.count >= HITS_TO_TRIGGER) {
                trigger(server, run, player, "attacks");
            }
        }
        else if (!(host instanceof Player)
                && attacker != null
                && !(attacker instanceof Player)
                && !FateLedger.isFate(damage)
                && !FateLedger.isApplying()
                && run.phase == Phase.LODGED
                && damage != run.lastCreatureSource
                && creatureMayCount(run, source, attacker)) {
            // owner G7 (D5): for a creature host, every other creature's attack adds its damage, before the guard's
            // block, to one count; the one whose blow brings it to the host's share sets it off
            long now = server.getTickCount();
            if (run.creatureDamage > 0.0F && now - run.lastCreatureHitTick > HIT_RESET_TICKS) {
                run.creatureDamage = 0.0F;
            }
            run.creatureDamage += amount;
            run.lastCreatureHitTick = now;
            run.lastCreatureSource = damage;
            float threshold = host.getMaxHealth() * KillerQueenConfig.creatureTriggerShare();
            LOGGER.info("Bites the Dust of {}: creatures' damage {} of {} after {} ({})", run.owner, run.creatureDamage,
                    threshold, EntityType.getKey(attacker.getType()), describe(damage, attacker));
            if (run.creatureDamage >= threshold) {
                trigger(server, run, attacker, "creatures' damage");
            }
        }
    }

    /** A flung body's crashes within this many ticks of its last are the same flight (pass 4g). */
    public static final int CRASH_FLIGHT_TICKS = 20;

    private record Crash(@Nullable UUID thrower, long tick) {}

    /**
     * Pass 4g: the core's crash knocks the host on along the body's flight, so the body hits it again in the next ticks;
     * one flight (the body, thrown by one blow) is one attack, as one shot is, however many ticks it hits in.
     */
    private static boolean isSameFlightsCrash(MinecraftServer server, Run run, DamageSource damage,
            @Nullable Entity thrower) {
        if (!damage.is(rotp.core.init.ModDamageTypes.ENTITY_FLEW_INTO) || damage.getEntity() == null) {
            return false;
        }
        long now = server.getTickCount();
        UUID by = thrower != null ? thrower.getUUID() : null;
        Crash last = run.crashes.put(damage.getEntity().getUUID(), new Crash(by, now));
        return last != null && java.util.Objects.equals(last.thrower(), by) && now - last.tick() <= CRASH_FLIGHT_TICKS;
    }

    // not a Stand, not the user's own tamed animal, and not a creature whose Bites the Dust death is fated already
    private static boolean creatureMayCount(Run run, @Nullable Entity source, LivingEntity attacker) {
        if (source instanceof StandEntity || attacker instanceof StandEntity
                || attacker instanceof KillerQueenGuardEntity
                || attacker instanceof net.minecraft.world.entity.OwnableEntity ownable
                        && run.owner.equals(ownable.getOwnerUUID())) {
            return false;
        }
        return run.fate == null || run.fate.ledger().nodes().stream().noneMatch(node ->
                node.kind().equals(FateKinds.DEATH) && attacker.getUUID().equals(node.subject()) && isBlastResult(node));
    }

    private static final class Hits {
        int count;
        long lastTick;
        @Nullable
        DamageSource lastSource;
    }

    public static void hostTargeted(LivingEntity hunter, @Nullable LivingEntity target) {
        MinecraftServer server = hunter.getServer();
        if (server == null || target == null) {
            return;
        }
        Run run = runForHost(server, target);
        if (run != null) {
            run.guard.onTargeted(target, hunter, run.owner);
        }
    }

    @Nullable
    private static Run runForHost(MinecraftServer server, LivingEntity entity) {
        for (Run run : runs(server).values()) {
            if (entity.getUUID().equals(run.host) && run.lodged()) {
                return run;
            }
        }
        return null;
    }

    @Nullable
    private static Run runForGuard(MinecraftServer server, KillerQueenGuardEntity guard) {
        UUID owner = guard.ownerUuid();
        return owner != null ? runs(server).get(owner) : null;
    }

    // ---------------------------------------------------------------- the tick

    public static void tick(MinecraftServer server) {
        tickHeldDeaths(server);
        tickPresses(server);
        if (WorldHistory.isApplying(server)) {
            return;
        }
        for (Run run : new ArrayList<>(runs(server).values())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
            if (owner == null) {
                end(server, run, EndCause.OWNER_LOGOUT);
                continue;
            }
            if (!KillerQueenAddon.isKillerQueenUser(owner)) {
                end(server, run, EndCause.STAND_LOST);
                continue;
            }
            if (run.session.state() == HistorySession.State.CLOSED) {
                end(server, run, EndCause.SESSION_CLOSED);
                continue;
            }
            if (server.overworld().getGameTime() - run.markGameTime >= KillerQueenConfig.markLifetimeTicks()) {
                end(server, run, EndCause.LIFETIME);
                continue;
            }
            tickFateCracks(server, run);
            LivingEntity host = null;
            if (run.lodged()) {
                forceUnsummon(owner);
                host = tickHostChunk(server, owner, run);
                if (host == null) {
                    continue;
                }
            }
            switch (run.phase) {
                case MARKED -> {}
                case LODGING -> tickLodging(server, owner, run);
                case HOLD_LODGE -> {
                    if (++run.holdAge >= HOLD_TICKS) {
                        rewind(server, owner, run, false);
                    }
                }
                case LODGED -> tickLodged(server, run, host);
                case PENDING -> tickPending(server, owner, run, host);
                case HOLD_DETONATION -> {
                    if (++run.holdAge >= DETONATION_HOLD_TICKS) {
                        rewind(server, owner, run, true);
                    }
                }
            }
        }
    }

    private static void tickLodged(MinecraftServer server, Run run, LivingEntity host) {
        run.guard.tick(host, run.owner, null);
        float bestGaze = 0.0F;
        float bestStay = 0.0F;
        Set<UUID> seen = new LinkedHashSet<>();
        for (Player candidate : host.level().players()) {
            if (!(candidate instanceof ServerPlayer player)
                    || player == host
                    || player.getUUID().equals(run.owner)
                    || !canSetItOff(player)
                    || !player.isAlive()) {
                continue;
            }
            seen.add(player.getUUID());
            int gaze = advance(run.gazes, player.getUUID(), eyeContact(player, host));
            boolean inside = player.position().distanceTo(host.position()) <= STAY_DISTANCE;
            int stay = advance(run.stays, player.getUUID(), stayArmed(run, player.getUUID(), inside) && inside);
            bestGaze = Math.max(bestGaze, gaze / (float) GAZE_TICKS);
            bestStay = Math.max(bestStay, stay / (float) STAY_TICKS);
            if (gaze >= GAZE_TICKS || stay >= STAY_TICKS) {
                trigger(server, run, player, gaze >= GAZE_TICKS ? "eye contact" : "stay");
                return;
            }
        }
        run.gazes.keySet().retainAll(seen);
        run.stays.keySet().retainAll(seen);
        run.stayDisarmed.keySet().retainAll(seen);
        if (host instanceof ServerPlayer playerHost
                && (Math.abs(bestGaze - run.sentGaze) > 0.05F || Math.abs(bestStay - run.sentStay) > 0.05F)) {
            run.sentGaze = bestGaze;
            run.sentStay = bestStay;
            PacketDistributor.sendToPlayer(playerHost, new BtdHostHudPayload(true, bestGaze, bestStay, null));
        }
    }

    // the loop starts again here: nobody has died in it yet, and every player's game mode is the one he comes back to
    private static void noteLanding(MinecraftServer server, Run run) {
        run.diedInLoop.clear();
        run.loopDrops.clear();
        run.landingModes.clear();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            run.landingModes.put(player.getUUID(), player.gameMode.getGameModeForPlayer());
        }
    }

    private static boolean stayArmed(Run run, UUID player, boolean inside) {
        Integer outside = run.stayDisarmed.get(player);
        if (outside == null) {
            return true;
        }
        if (inside) {
            run.stayDisarmed.put(player, 0);
            return false;
        }
        if (outside + 1 > GRACE_TICKS) {
            run.stayDisarmed.remove(player);
            return true;
        }
        run.stayDisarmed.put(player, outside + 1);
        return false;
    }

    /** At a landing: every player then within the stay's 2 blocks of the host must leave them before it counts again. */
    private static void disarmStays(MinecraftServer server, Run run) {
        run.stayDisarmed.clear();
        LivingEntity host = host(server, run);
        if (host == null) {
            return;
        }
        for (Player player : host.level().players()) {
            if (player != host && !player.getUUID().equals(run.owner)
                    && player.position().distanceTo(host.position()) <= STAY_DISTANCE) {
                run.stayDisarmed.put(player.getUUID(), 0);
            }
        }
    }

    // {count, ticks since last true}: a break up to the grace pauses the count, a longer one resets it
    private static int advance(Map<UUID, int[]> timers, UUID player, boolean now) {
        int[] timer = timers.computeIfAbsent(player, ignored -> new int[] {0, 0});
        if (now) {
            timer[0]++;
            timer[1] = 0;
        } else if (++timer[1] > GRACE_TICKS) {
            timer[0] = 0;
        }
        return timer[0];
    }

    static boolean eyeContact(Player player, LivingEntity host) {
        Vec3 eyes = player.getEyePosition();
        Vec3 hostEyes = host.getEyePosition();
        if (eyes.distanceTo(hostEyes) > GAZE_DISTANCE || !player.hasLineOfSight(host)) {
            return false;
        }
        Vec3 toHost = hostEyes.subtract(eyes).normalize();
        Vec3 toPlayer = toHost.scale(-1.0D);
        return angle(player.getLookAngle(), toHost) <= GAZE_LOOK_DEGREES
                && angle(host.getLookAngle(), toPlayer) <= GAZE_FACE_DEGREES;
    }

    private static double angle(Vec3 a, Vec3 b) {
        double dot = Math.max(-1.0D, Math.min(1.0D, a.normalize().dot(b.normalize())));
        return Math.toDegrees(Math.acos(dot));
    }

    // ---------------------------------------------------------------- trigger, delay, blast (3.5-3.7)

    private static void announce(MinecraftServer server, @Nullable ServerPlayer owner, LivingEntity origin) {
        for (ServerLevel level : server.getAllLevels()) {
            RewindStartEvent.post(owner, level, WHOLE_LEVEL, SOURCE, level == origin.level() ? origin.position() : null);
        }
    }

    // the trigger: a player, or for a creature host a creature whose attacks reached its share (owner G7)
    private static void trigger(MinecraftServer server, Run run, LivingEntity trigger, String reason) {
        if (run.phase != Phase.LODGED || FateLedger.isApplying() || trigger.getUUID().equals(run.host)
                || trigger.getUUID().equals(run.owner) || trigger instanceof Player player && !canSetItOff(player)) {
            return;
        }
        LOGGER.info("Bites the Dust of {} set off by {} ({})", run.owner, trigger.getName().getString(), reason);
        ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
        announce(server, owner, trigger);
        LivingEntity host = host(server, run);
        run.phase = Phase.PENDING;
        run.triggerPlayer = trigger.getUUID();
        run.pendingAge = 0;
        run.pendingStartGameTime = trigger.level().getGameTime();
        run.hits.clear();
        run.crashes.clear();
        run.gazes.clear();
        run.stays.clear();
        run.creatureDamage = 0.0F;
        if (owner != null && trigger instanceof ServerPlayer player) {
            syncTriggerPresentation(player, run.owner, run.host, 0);
        }
        if (host != null) {
            BtdTriggerCuePayload cue = new BtdTriggerCuePayload(host.getId(), trigger.getId(), EMERGE_TICKS + LEAP_TICKS,
                    skinOf(owner));
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(trigger, cue);
            PacketDistributor.sendToPlayersTrackingEntity(host, cue);
        }
        if (trigger instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new BtdTargetCuePayload(TRIGGER_DELAY_TICKS));
        }
    }

    /** G7 (D3): a player out of the game, in Creative or Spectator, sets nothing off. */
    static boolean canSetItOff(Player player) {
        return !player.isCreative() && !player.isSpectator();
    }

    private static void tickPending(MinecraftServer server, ServerPlayer owner, Run run, LivingEntity host) {
        LivingEntity trigger = run.triggerPlayer != null ? findLiving(server, run.triggerPlayer) : null;
        run.guard.tick(host, run.owner, run.triggerPlayer);
        if (trigger == null || !trigger.isAlive()) {
            if (trigger != null) {
                if (trigger instanceof ServerPlayer player) {
                    clearTriggerPresentation(player);
                }
                sendCracks(trigger, 0);
            }
            run.phase = Phase.LODGED;
            run.triggerPlayer = null;
            return;
        }
        // rule T3-07: a time stop holds the countdown of a frozen trigger
        if (TimeStopState.shouldFreezeOnServer(trigger)) {
            return;
        }
        // G10: one going through a portal cannot be hurt until his client is there: the burst waits for him to arrive
        if (trigger instanceof ServerPlayer traveller && traveller.isChangingDimension()) {
            return;
        }
        int age = ++run.pendingAge;
        if (trigger instanceof ServerPlayer player) {
            syncTriggerPresentation(player, run.owner, run.host, Math.min(age, TRIGGER_DELAY_TICKS));
        }
        if (age == USER_VOICE_TICK) {
            trigger.level().playSound(null, trigger.blockPosition(),
                    KillerQueenAddon.USER_BITES_THE_DUST.get(), SoundSource.VOICE, 1.0F, 1.0F);
        }
        if (age == STAND_VOICE_TICK) {
            trigger.level().playSound(null, trigger.blockPosition(),
                    KillerQueenAddon.BITES_THE_DUST.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        // Killer Queen is in his eye: the cracks spread over him until the burst
        if (age == EMERGE_TICKS + LEAP_TICKS) {
            sendCracks(trigger, CRACK_TICKS, () -> run.pendingAge - (EMERGE_TICKS + LEAP_TICKS));
        }
        if (age < TRIGGER_DELAY_TICKS) {
            return;
        }
        if (trigger instanceof ServerPlayer player) {
            clearTriggerPresentation(player);
        }
        detonate(server, owner, run, host, trigger);
    }

    /**
     * Method 2's press (G6): every player and hostile creature in the blast's range of the centre, the host and the user
     * excepted (3.6). The lodge's bomb takes its trigger alone (G7).
     */
    public static List<LivingEntity> targets(ServerLevel level, Vec3 centre, @Nullable Entity host, UUID owner) {
        double range = KillerQueenConfig.blastRange()
                * StandUserSize.stand(level.getPlayerByUUID(owner)).moveSizeScale();
        List<LivingEntity> found = new ArrayList<>(level.getEntitiesOfClass(
                LivingEntity.class,
                new AABB(centre, centre).inflate(range),
                living -> living != host
                        && !living.getUUID().equals(owner)
                        && living.isAlive()
                        && living.position().distanceTo(centre) <= range
                        && isBlastTarget(living)));
        found.sort(Comparator.comparingDouble(living -> living.position().distanceToSqr(centre)));
        int cap = KillerQueenConfig.maxTargets();
        return found.size() > cap ? new ArrayList<>(found.subList(0, cap)) : found;
    }

    public static boolean isBlastTarget(LivingEntity living) {
        if (living instanceof StandEntity
                || living instanceof KillerQueenGuardEntity
                || living.getType().is(SPARED_TAG)) {
            return false;
        }
        if (living instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        if (living.getType().is(HOSTILE_TAG)) {
            return true;
        }
        if (living instanceof NeutralMob neutral) {
            return neutral.isAngry();
        }
        return living instanceof Enemy;
    }

    private static void detonate(
            MinecraftServer server, ServerPlayer owner, Run run, LivingEntity host, LivingEntity trigger) {
        ServerLevel level = (ServerLevel) host.level();
        // owner G7 (D1): the lodge's bomb takes the one who set it off and nothing around him; method 2's press keeps
        // its area (resetDay). G10: the bomb is inside him, so it goes off in whatever dimension he went to meanwhile
        List<LivingEntity> targets = trigger != host ? List.of(trigger) : List.of();
        List<LivingEntity> hit = new ArrayList<>();
        Set<UUID> erasing = erasers(server);
        run.escapedByErase.clear();
        for (LivingEntity target : targets) {
            // the blast's piercing part would pass the erase, kill the eraser and end his erase before the rewind
            if (erasing.contains(target.getUUID())) {
                run.escapedByErase.add(target.getUUID());
                run.guard.release(target.getUUID());
                continue;
            }
            switch (BitesTheDustDetonateEvent.postOutcome(owner, target, trigger)) {
                case DEFUSED -> {
                    end(server, run, EndCause.RETURN_TO_ZERO);
                    return;
                }
                case HELD -> {}
                case DETONATE -> hit.add(target);
            }
        }
        if (hit.isEmpty()) {
            run.triggerPlayer = null;
            sendCracks(trigger, 0);
            run.phase = Phase.LODGED;
            return;
        }
        List<Vec3> places = new ArrayList<>();
        for (LivingEntity target : hit) {
            Vec3 middle = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
            BLASTING.add(target.getUUID());
            boolean reachable = !BitesTheDustBlast.outOfReach(target);
            boolean struck;
            try {
                struck = BitesTheDustBlast.strike(target, owner);
            }
            finally {
                BLASTING.remove(target.getUUID());
            }
            // pass 4d (row 38's intent): an erase begun by the blast's own hit (King Crimson's last chance or reflex) takes
            // its user out of reach before the rest lands; he escapes the blast, its rewind and its fate
            if (struck && reachable && target.isAlive() && !isHeldDead(target) && BitesTheDustBlast.outOfReach(target)) {
                run.escapedByErase.add(target.getUUID());
                run.guard.release(target.getUUID());
                LOGGER.info("Bites the Dust of {}: {} escaped the blast by an erase it began", run.owner,
                        target.getName().getString());
                continue;
            }
            if (struck) {
                places.add(middle);
            }
        }
        // the cracks end where the explosion comes out of him
        sendCracks(trigger, 0);
        // G7 (D3): a blast that struck nobody (a target gone Creative meanwhile) rewinds nothing
        if (places.isEmpty()) {
            run.triggerPlayer = null;
            run.phase = Phase.LODGED;
            return;
        }
        BtdBlastPayload blast = new BtdBlastPayload(places, 1.0F, false);
        for (ServerPlayer viewer : ((ServerLevel) trigger.level()).players()) {
            if (places.stream().anyMatch(place -> place.distanceTo(viewer.position()) <= BLAST_VIEW_RANGE)) {
                PacketDistributor.sendToPlayer(viewer, blast);
            }
        }
        if (host instanceof ServerPlayer playerHost) {
            PacketDistributor.sendToPlayer(playerHost, new BtdSequencePayload(
                    BtdSequencePayload.DETONATION_HOST, DETONATION_HOLD_TICKS, level.getDayTime(), dayTimeAtMark(owner)));
        }
        for (UUID held : HELD.getOrDefault(server, Map.of()).keySet()) {
            ServerPlayer dead = server.getPlayerList().getPlayer(held);
            if (dead != null) {
                PacketDistributor.sendToPlayer(dead, new BtdSequencePayload(
                        BtdSequencePayload.DEATH_PICTURE, DETONATION_HOLD_TICKS, level.getDayTime(), dayTimeAtMark(owner)));
            }
        }
        run.guard.discard(level);
        run.phase = Phase.HOLD_DETONATION;
        run.holdAge = 0;
        holdStill(server, run.owner, run.session.markGameTime(),
                DETONATION_HOLD_TICKS + AFTER_LANDING_PROTECTION_TICKS);
    }

    // ---------------------------------------------------------------- held death (3.7)

    /**
     * At {@code LivingDamageEvent.Pre}, lowest priority (HELD-DEATH-RUNS-DEATH-EFFECTS): the blast's killing hit is held
     * before it is a death, so nothing the game and the core do at a death (the soul and "Separated Soul", the Stand
     * disc, the Stand-user effects) happens for it. A hit that an erase begun by the blast escapes never comes here; a
     * totem in hand answers the hit as it answers any other.
     */
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        if (!BLASTING.contains(victim.getUUID()) || victim.level().isClientSide()) {
            return;
        }
        if (isHeldDead(victim)) {
            event.setNewDamage(0.0F);
            return;
        }
        float left = victim.getHealth() - Math.max(0.0F, event.getNewDamage() - victim.getAbsorptionAmount());
        // fate resolved the blow at LOW (EP3-02); a fated death is answered by no totem (EP3-03), so the hold takes it
        if (left > 0.0F || BitesTheDustBlast.totemsInHands(victim) > 0 && !FateLedger.carriesDeath(victim)) {
            return;
        }
        event.setNewDamage(0.0F);
        hold(victim, event.getSource());
    }

    /**
     * At {@code LivingDeathEvent}, highest priority: the hold behind the first, for a hit that turned killing after it
     * (a later listener's change, a mod that kills its own way). The death listeners before this one have run by then.
     */
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!BLASTING.contains(victim.getUUID())) {
            return;
        }
        event.setCanceled(true);
        if (isHeldDead(victim)) {
            victim.setHealth(1.0F);
            return;
        }
        UUID owner = hold(victim, event.getSource());
        LOGGER.warn("Bites the Dust of {}: the blast's killing hit on {} reached the death event, so it is held there,"
                + " after the death listeners before this one", owner, victim.getName().getString());
    }

    // a player or creature the blast kills is held, not killed (3.7): its death written into the ledger (the ledger's
    // own hook never sees it), at 1 health, unseen and unhurt until the rewind takes it back. Returns the run's owner.
    @Nullable
    private static UUID hold(LivingEntity victim, DamageSource source) {
        MinecraftServer server = victim.getServer();
        Run run = null;
        for (Run candidate : runs(server).values()) {
            if (candidate.phase == Phase.PENDING) {
                run = candidate;
            }
        }
        FateLedger.node(server, FateKinds.DEATH, victim.getUUID(), new CompoundTag(), FateCause.of(source, SOURCE));
        // a result fate carried on this blow happened, as this held death
        FateLedger.resultHeld(victim);
        victim.setHealth(1.0F);
        victim.setInvisible(true);
        victim.setInvulnerable(true);
        UUID owner = run != null ? run.owner : null;
        HELD.computeIfAbsent(server, ignored -> new LinkedHashMap<>()).put(victim.getUUID(),
                new HeldDeath(owner, victim.level().getGameTime(), victim));
        return owner;
    }

    private static void tickHeldDeaths(MinecraftServer server) {
        Map<UUID, HeldDeath> held = HELD.get(server);
        if (held == null || held.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        for (Map.Entry<UUID, HeldDeath> entry : new ArrayList<>(held.entrySet())) {
            if (now - entry.getValue().heldAt() >= HELD_DEATH_RELEASE_TICKS) {
                release(server, entry.getKey());
            }
        }
    }

    private static void releaseHeldDeaths(MinecraftServer server, UUID owner) {
        Map<UUID, HeldDeath> held = HELD.get(server);
        if (held == null) {
            return;
        }
        for (Map.Entry<UUID, HeldDeath> entry : new ArrayList<>(held.entrySet())) {
            if (owner.equals(entry.getValue().owner())) {
                release(server, entry.getKey());
            }
        }
    }

    // no rewind came: the held death happens for real
    private static void release(MinecraftServer server, UUID uuid) {
        Map<UUID, HeldDeath> held = HELD.get(server);
        if (held == null || held.remove(uuid) == null) {
            return;
        }
        LivingEntity body = findLiving(server, uuid);
        if (body != null && body.isAlive()) {
            body.setInvulnerable(false);
            body.setInvisible(false);
            body.hurt(SaintCorpseHolders.asAttack(body.damageSources().genericKill()), Float.MAX_VALUE);
        }
    }

    // at the landing the rewind has put a new body in each held one's place; one it left (out of its range) is let go
    // as it is, and its death comes due with the rest of the fate. One whom a rule spares has no fate to come and stays
    // held
    private static void forgetHeldDeaths(MinecraftServer server, UUID owner, Set<UUID> spared) {
        Map<UUID, HeldDeath> held = HELD.get(server);
        if (held == null) {
            return;
        }
        held.entrySet().removeIf(entry -> {
            HeldDeath death = entry.getValue();
            if (!owner.equals(death.owner()) || spared.contains(entry.getKey())) {
                return false;
            }
            if (!death.body().isRemoved()) {
                death.body().setInvulnerable(false);
                death.body().setInvisible(false);
            }
            return true;
        });
    }

    // ---------------------------------------------------------------- the rewind (3.2, 3.7, 3.8)

    private static void rewind(MinecraftServer server, ServerPlayer owner, Run run, boolean detonation) {
        LivingEntity host = host(server, run);
        Set<UUID> untouched = new LinkedHashSet<>(erasers(server));
        Set<UUID> escaped = detonation ? Set.copyOf(run.escapedByErase) : Set.of();
        run.escapedByErase.clear();
        untouched.addAll(escaped);
        if (host != null && !run.hostAtMark) {
            untouched.add(host.getUUID());
        }
        if (host != null && host.level() instanceof ServerLevel level) {
            run.guard.discard(level);
        }
        RewindRequest asked = new RewindRequest(untouched, run.owner).respectingTimeImmunities();
        // The hold ends at this tick's queueing. A zero before the safe point can still take back this landing.
        long now = server.overworld().getGameTime();
        int lead = run.recordingLead;
        Blast blast = new Blast(run.triggerPlayer, now, run.recording == null ? now : now - run.recording.offset() - lead);
        run.queuedBlast = blast;
        run.triggerPlayer = null;
        run.phase = Phase.LODGED;
        boolean queued = WorldHistory.runAtSafePoint(server, () -> {
            if (runs(server).get(run.owner) != run || run.queuedBlast != blast) {
                return;
            }
            run.queuedBlast = null;
            // DESIGN 12.6: cut, the rewind, then the fate, in this one safe point
            Ledger ledger = detonation && run.recording != null && run.recording.open() ? run.recording.cut() : null;
            // Stage against the dead players. The core's own inverse then also sees the real pre-rewind state.
            RewindTransaction transaction = run.session.prepareRewind(asked);
            RewindRequest request = transaction.request();
            Set<UUID> spared = sparedByARule(asked, request);
            boolean done = transaction.ready() && applyRewind(server, run, request, transaction);
            if (!done) {
                if (ledger != null) {
                    run.recording.resume();
                }
                if (!transaction.ready()) {
                    LOGGER.warn("Bites the Dust rewind of {} was refused: {}", run.owner, transaction.refusal());
                }
                end(server, run, EndCause.REWIND_FAILED);
                return;
            }
            if (detonation) {
                run.loops++;
                run.landed = blast;
            }
            run.recordingLead = 0;
            LivingEntity restoredHost = host(server, run);
            if (restoredHost != null && restoredHost.isAlive()) {
                keepHostChunk(run, restoredHost);
            }
            pauseAfterLanding(server,
                    protect(server, run.owner, run.session.markGameTime(), AFTER_LANDING_PROTECTION_TICKS));
            bringBackTheLoopsDead(server, run.diedInLoop, run.landingModes, run.loopDrops, request.untouched());
            if (ledger != null) {
                if (lead > 0) {
                    List<FateNode> later = ledger.nodes().stream().map(node -> node.at(node.offset() + lead)).toList();
                    ledger = Ledger.of(ledger.source(), later, ledger.length() + lead, ledger.truncated());
                }
                Set<UUID> exempt = new LinkedHashSet<>(erasers(server));
                exempt.addAll(escaped);
                exempt.addAll(spared);
                applyFate(server, run, ledger, exempt);
            }
            forgetHeldDeaths(server, run.owner, spared);
            ServerPlayer restored = server.getPlayerList().getPlayer(run.owner);
            if (restored != null) {
                KillerQueenState state = KillerQueenAddon.state(restored);
                state.bitesTheDustLoops(run.loops);
                if (run.host != null && !state.hasBitesTheDustVictim()) {
                    restoreLodgedVictim(restored, run);
                }
                forceUnsummon(restored);
                if (!detonation) {
                    // the free rewind is free of fate, not of its cost: the mark's data had not paid it yet
                    StandPower power = StandPower.get(restored);
                    if (power != null) {
                        if (power.usesStamina() && !power.isStaminaInfinite()) {
                            power.consumeStamina(LODGE_STAMINA);
                        }
                        power.setAbilityCooldown(KillerQueenAddon.PUT_DUST_NAME, LODGE_COOLDOWN_TICKS);
                    }
                    KillerQueenStateService.clearPrimaryBomb(restored);
                    KillerQueenStateService.clearBlockBomb(restored);
                    KillerQueenStateService.recallSheerHeart(restored);
                }
                KillerQueenAddon.syncState(restored);
            }
            run.hits.clear();
            run.crashes.clear();
            run.gazes.clear();
            run.stays.clear();
            run.creatureDamage = 0.0F;
            disarmStays(server, run);
            noteLanding(server, run);
            // the blast has killed those a rule spares: they die here, in the loop that has just begun
            releaseHeldDeaths(server, run.owner);
        });
        if (!queued) {
            end(server, run, EndCause.REWIND_FAILED);
        }
    }

    /**
     * Whom a rule of the core's TimeImmunities keeps out of the rewind, beside those we asked to leave: the fate after
     * it passes them by too. A host born after the mark, whom we ask to leave, has it to bear.
     */
    private static Set<UUID> sparedByARule(RewindRequest asked, RewindRequest effective) {
        Set<UUID> spared = new LinkedHashSet<>(effective.untouched());
        spared.removeAll(asked.untouched());
        return spared;
    }

    /**
     * Pass 4d (the coordinator's ruling on row 39, owner G2 「預設全部嘗試倒流」): a player killed inside the loop comes back
     * with it. One still on his death screen is first respawned as the game respawns a dead player; the history's own
     * restore keeps the respawned player's synced data, so his client, given the dead body's, would stay on that screen.
     */
    private static boolean applyRewind(MinecraftServer server, Run run, RewindRequest request,
            RewindTransaction transaction) {
        List<AtomicRollbackJournal.Entry> revivals = new ArrayList<>();
        for (UUID uuid : run.diedInLoop) {
            ServerPlayer dead = server.getPlayerList().getPlayer(uuid);
            if (dead == null || !dead.isDeadOrDying() || dead.hasDisconnected() || request.untouched().contains(uuid)) {
                continue;
            }
            // A participant can fail before the core reaches its first player. Give each respawn its own inverse.
            CompoundTag before = dead.saveWithoutId(new CompoundTag());
            // as ServerPlayer.die showed it: with the rule off his death screen had no message
            Component message = dead.level().getGameRules().getBoolean(GameRules.RULE_SHOWDEATHMESSAGES)
                    ? dead.getCombatTracker().getDeathMessage() : CommonComponents.EMPTY;
            SpawnCharge charge = SpawnCharge.of(server, dead);
            revivals.add(AtomicRollbackJournal.entry("btd.revive." + uuid, () -> {
                try {
                    ServerPlayer fresh = server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
                    fresh.connection.player = fresh;
                } finally {
                    // the rewind takes the death back, so also the anchor charge its respawn used
                    if (charge != null) {
                        charge.giveBack();
                    }
                }
            }, () -> undoRevival(server, dead, before, message)));
        }
        // One journal step for the whole group. A respawn can throw after replacing the player, so count the attempt
        // before it starts and leave the remaining players alone.
        List<Runnable> attempted = new ArrayList<>(revivals.size());
        AtomicRollbackJournal.Entry revive = AtomicRollbackJournal.entry("btd.revive", () -> {
            for (AtomicRollbackJournal.Entry revival : revivals) {
                attempted.add(revival.inverse());
                revival.apply().run();
            }
        }, () -> undoRevivals(attempted));
        AtomicRollbackJournal.Outcome outcome = AtomicRollbackJournal.apply(
                List.of(revive, transaction.asJournalEntry("btd.rewind")));
        if (!outcome.applied()) {
            if (outcome.fullyRestored()) {
                LOGGER.warn("Bites the Dust rewind of {} was rolled back", run.owner, outcome.failure());
            } else {
                LOGGER.error("Bites the Dust rewind of {} failed to roll back", run.owner, outcome.failure());
            }
            return false;
        }
        transaction.commit();
        return transaction.committed();
    }

    private record SpawnCharge(ServerLevel level, BlockPos pos, BlockState state) {
        @Nullable
        static SpawnCharge of(MinecraftServer server, ServerPlayer player) {
            BlockPos pos = player.getRespawnPosition();
            ServerLevel level = pos != null ? server.getLevel(player.getRespawnDimension()) : null;
            if (level == null) {
                return null;
            }
            BlockState state = level.getBlockState(pos);
            return state.getBlock() instanceof RespawnAnchorBlock ? new SpawnCharge(level, pos.immutable(), state) : null;
        }

        void giveBack() {
            BlockState now = level.getBlockState(pos);
            if (now != state && now.getBlock() instanceof RespawnAnchorBlock) {
                level.setBlock(pos, state, Block.UPDATE_ALL);
            }
        }
    }

    private static void undoRevivals(List<Runnable> attempted) {
        RuntimeException failure = null;
        for (Runnable inverse : attempted.reversed()) {
            try {
                inverse.run();
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else if (failure != exception) {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    // Restore the death without killing the player again. A second death would run death hooks and drop items twice.
    private static void undoRevival(MinecraftServer server, ServerPlayer dead, CompoundTag before, Component message) {
        ServerPlayer current = server.getPlayerList().getPlayer(dead.getUUID());
        if (current == dead) {
            return;
        }
        if (current == null) {
            throw new IllegalStateException("Lost player while undoing a Bites the Dust respawn: " + dead.getUUID());
        }
        current.connection.player = current;
        // PlayerList.respawn teleports through the old connection before it is rebound. Even the
        // removed player object can now be at spawn. Send the same position the saved data restores.
        var pos = before.getList("Pos", Tag.TAG_DOUBLE);
        var rotation = before.getList("Rotation", Tag.TAG_FLOAT);
        current.teleportTo(dead.serverLevel(), pos.getDouble(0), pos.getDouble(1), pos.getDouble(2),
                rotation.getFloat(0), rotation.getFloat(1));
        current.load(before);
        current.inventoryMenu.broadcastFullState();
        current.resetSentInfo();
        current.connection.send(new ClientboundSetHealthPacket(current.getHealth(), current.getFoodData().getFoodLevel(),
                current.getFoodData().getSaturationLevel()));
        current.connection.send(new ClientboundPlayerCombatKillPacket(current.getId(), message));
    }

    // after the rewind put them back as they were at the landing: the game mode they had then (the history leaves
    // every player's as it is), and remove ordinary death drops to avoid duplicating restored items. One the rewind
    // left as he is (erasing, escaped) was not put back: his game mode and what his death dropped stay his.
    static void bringBackTheLoopsDead(MinecraftServer server, Set<UUID> diedInLoop,
            Map<UUID, net.minecraft.world.level.GameType> landingModes, Map<UUID, Set<UUID>> loopDrops,
            Set<UUID> untouched) {
        for (UUID uuid : diedInLoop) {
            if (untouched.contains(uuid)) {
                continue;
            }
            ServerPlayer back = server.getPlayerList().getPlayer(uuid);
            net.minecraft.world.level.GameType mode = landingModes.get(uuid);
            if (back != null && mode != null && back.gameMode.getGameModeForPlayer() != mode) {
                back.setGameMode(mode);
            }
            for (UUID drop : loopDrops.getOrDefault(uuid, Set.of())) {
                for (ServerLevel level : server.getAllLevels()) {
                    Entity entity = level.getEntity(drop);
                    if (entity != null
                            && !(entity instanceof ItemEntity item && item.getItem().is(KillerQueenAddon.STAND_PROOF))) {
                        entity.discard();
                    }
                }
            }
        }
    }

    // pass 4d (row 39): a death inside the loop is undone with it; only the blast's deaths come due again
    private static Ledger loopDeathsUndone(MinecraftServer server, Ledger ledger) {
        List<FateNode> kept = ledger.nodes().stream()
                .filter(node -> !(FateKinds.DEATH.equals(node.kind()) && node.subject() != null
                        && server.getPlayerList().getPlayer(node.subject()) != null && !isBlastResult(node)))
                .toList();
        return kept.size() == ledger.nodes().size()
                ? ledger
                : Ledger.of(ledger.source(), kept, ledger.length(), ledger.truncated());
    }

    /**
     * Owner G7: a fated result of the blast comes with its cracks again. They start {@link #CRACK_TICKS} before its
     * moment; the cause visual's burst ends them as it comes due. One that does not come (the fate ended, its subject
     * exempt) has its cracks taken off.
     */
    private static void tickFateCracks(MinecraftServer server, Run run) {
        LedgerSession fate = run.fate;
        if (fate != run.fateCracksOf) {
            stopFateCracks(server, run);
            run.fateCracksOf = fate;
            run.fateCracksFrom = 0;
        }
        if (fate == null || !fate.running()) {
            stopFateCracks(server, run);
            return;
        }
        int offset = fate.offset();
        List<FateNode> nodes = fate.ledger().nodes();
        // the fate brings a node about at the end of the tick its offset is reached: one below the offset is past
        while (run.fateCracksFrom < nodes.size() && nodes.get(run.fateCracksFrom).offset() < offset) {
            FateNode past = nodes.get(run.fateCracksFrom++);
            if (Boolean.TRUE.equals(run.fateCracks.get(past))) {
                run.fateCracks.put(past, false);
                LivingEntity subject = findLiving(server, past.subject());
                if (subject != null && subject.isAlive()) {
                    sendCracks(subject, 0);
                }
            }
        }
        for (int index = run.fateCracksFrom; index < nodes.size(); index++) {
            FateNode node = nodes.get(index);
            if (node.offset() > offset + CRACK_TICKS) {
                break;
            }
            if (node.subject() == null || run.fateCracks.containsKey(node) || !isBlastResult(node)
                    || fate.isExempt(node.subject())) {
                continue;
            }
            LivingEntity subject = findLiving(server, node.subject());
            boolean cracking = subject != null && subject.isAlive();
            run.fateCracks.put(node, cracking);
            if (cracking) {
                sendCracks(subject, Math.max(1, node.offset() - offset), () -> fate.offset() - offset);
            }
        }
    }

    private static void stopFateCracks(MinecraftServer server, Run run) {
        for (Map.Entry<FateNode, Boolean> entry : run.fateCracks.entrySet()) {
            if (entry.getValue()) {
                LivingEntity subject = findLiving(server, entry.getKey().subject());
                if (subject != null) {
                    sendCracks(subject, 0);
                }
            }
        }
        run.fateCracks.clear();
    }

    private static void stopFateCracksOf(MinecraftServer server, Run run, UUID subject) {
        for (Map.Entry<FateNode, Boolean> entry : run.fateCracks.entrySet()) {
            if (entry.getValue() && subject.equals(entry.getKey().subject())) {
                entry.setValue(false);
                LivingEntity body = findLiving(server, subject);
                if (body != null) {
                    sendCracks(body, 0);
                }
            }
        }
    }

    // a death or an injury the blast dealt, by its own hand or settled at method 2's press
    static boolean isBlastResult(FateNode node) {
        FateCause cause = node.cause();
        return (node.kind().equals(FateKinds.DEATH) || node.kind().equals(FateKinds.INJURY))
                && (BLAST_DAMAGE.equals(cause.damageType()) || BLAST_EXPLOSION_DAMAGE.equals(cause.damageType()));
    }

    static LedgerSession fateForTests(MinecraftServer server, UUID owner) {
        Run run = runs(server).get(owner);
        return run != null ? run.fate : null;
    }

    /** The fate of a loop that cut this ledger, as the detonation brings it about (nobody erasing at the landing). */
    static LedgerSession applyFateForTests(MinecraftServer server, UUID owner, Ledger cut) {
        Run run = runs(server).get(owner);
        if (run == null) {
            return null;
        }
        applyFate(server, run, cut, Set.of());
        return run.fate;
    }

    private static void startRecording(MinecraftServer server, Run run) {
        if (run.recording == null && runs(server).get(run.owner) == run
                && run.session.state() != HistorySession.State.CLOSED) {
            run.recording = FateLedger.record(server, new LedgerRequest(SOURCE, run.owner, run.session)).orElse(null);
        }
    }

    // the loop before is spliced on: what it fated later stays fated; a player host remembers (4.5 B)
    private static void applyFate(MinecraftServer server, Run run, Ledger cut, Set<UUID> exempt) {
        Ledger ledger = loopDeathsUndone(server, cut);
        Ledger tail = null;
        if (run.fate != null) {
            tail = leftOfTheLoopBefore(run, run.fate);
            run.fate.end(KillerQueenAddon.id("bites_the_dust/next_loop"));
        }
        ApplyRequest request = ApplyRequest.plain().withTail(tail).exempting(exempt.toArray(UUID[]::new));
        if (host(server, run) instanceof ServerPlayer playerHost) {
            request = request.rememberedBy(playerHost.getUUID());
        }
        run.fate = FateLedger.apply(server, ledger, request).orElse(null);
    }

    /**
     * What the loop before fated, to be carried on by the next: without the nodes of those who began to erase time inside
     * it (owner G3-5), for what was left of their fate is void in every loop that carries it on.
     */
    private static Ledger leftOfTheLoopBefore(Run run, LedgerSession before) {
        Ledger left = before.ledger();
        if (run.erasedOutOf != before || run.erasedOutOfFate.isEmpty()) {
            return left;
        }
        List<FateNode> kept = left.nodes().stream().filter(node -> !run.erasedOutOfFate.contains(node.subject())).toList();
        return Ledger.of(left.source(), kept, left.length(), left.truncated());
    }

    /** Method 2's chain of checkpoints, opened when the server starts; it holds nothing while nobody can press. */
    public static void openChain(MinecraftServer server) {
        openChain(server, PRESS_DEPTH_TICKS, PRESS_STEP_TICKS);
    }

    static void openChain(MinecraftServer server, int depthTicks, int stepTicks) {
        ChainSession old = CHAINS.remove(server);
        if (old != null && old.state() != HistorySession.State.CLOSED) {
            old.close();
        }
        OpenResult<ChainSession> opened = WorldHistory.openChain(server,
                ChainRequest.of(SOURCE, depthTicks, stepTicks).neededBy(BitesTheDustAwakening::isUnlocked)
                        .keepSavedData(BitesTheDustVictimIndex.FILE_NAME));
        if (opened.opened()) {
            CHAINS.put(server, opened.session());
        } else {
            LOGGER.warn("Bites the Dust's checkpoint chain could not open: {}", opened.refusal());
        }
    }

    @Nullable
    static ChainSession chain(MinecraftServer server) {
        ChainSession chain = CHAINS.get(server);
        return chain != null && chain.state() != HistorySession.State.CLOSED ? chain : null;
    }

    /** Method 2's charge began: a recording follows everybody, so that the press's settled nodes get their clips. */
    public static void pressCharging(ServerPlayer owner, @Nullable StandEntity stand) {
        MinecraftServer server = owner.getServer();
        pressStopped(owner);
        FateLedger.record(server, new LedgerRequest(SOURCE, owner.getUUID(), null)).ifPresent(recording ->
                PRESS_RECORDINGS.computeIfAbsent(server, ignored -> new HashMap<>()).put(owner.getUUID(),
                        new ChargeRecording(recording, server.getTickCount())));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner,
                new BtdPressPayload(stand != null ? stand.getId() : -1, owner.getId(), PRESS_TICKS));
    }

    /** Method 2's charge ended, by its fire or its release. */
    public static void pressStopped(ServerPlayer owner) {
        Map<UUID, ChargeRecording> recordings = PRESS_RECORDINGS.get(owner.getServer());
        ChargeRecording charge = recordings != null ? recordings.remove(owner.getUUID()) : null;
        if (charge != null) {
            charge.recording().close();
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner, new BtdPressPayload(-1, owner.getId(), 0));
        }
    }

    private static void tickPresses(MinecraftServer server) {
        Map<UUID, ChargeRecording> charges = PRESS_RECORDINGS.get(server);
        if (charges != null) {
            charges.values().removeIf(charge -> {
                boolean stale = server.getTickCount() - charge.startTick() > PRESS_TICKS + HOLD_TICKS;
                if (stale) {
                    charge.recording().close();
                }
                return stale;
            });
        }
        Map<UUID, Press> presses = PRESSES.get(server);
        if (presses == null || presses.isEmpty()) {
            return;
        }
        for (Press press : new ArrayList<>(presses.values())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(press.owner);
            if (owner == null || !owner.isAlive() || !KillerQueenAddon.isKillerQueenUser(owner)) {
                presses.remove(press.owner);
                if (press.age < CRACK_TICKS) {
                    for (UUID uuid : press.cracked) {
                        LivingEntity body = findLiving(server, uuid);
                        if (body != null) {
                            sendCracks(body, 0);
                        }
                    }
                }
                continue;
            }
            if (++press.age == PRESS_ENTER_TICKS) {
                forceUnsummon(owner);
            }
            if (press.age == CRACK_TICKS) {
                for (UUID uuid : press.cracked) {
                    LivingEntity body = findLiving(server, uuid);
                    if (body != null && body.level() instanceof ServerLevel level) {
                        sendCracks(body, 0);
                        sendBlast(level, List.of(body.position().add(0.0D, body.getBbHeight() * 0.5D, 0.0D)), false);
                    }
                }
            }
            if (press.age >= PRESS_REWIND_TICKS) {
                pressRewind(server, owner, press);
            }
        }
    }

    private static ResetResult pressFailure(HistoryRefusal refusal) {
        return switch (refusal) {
            case BUDGET -> ResetResult.HISTORY_BUDGET;
            case ENTITY_LIMIT -> ResetResult.ENTITY_LIMIT;
            case NO_CHECKPOINT -> ResetResult.NO_CHECKPOINT;
            default -> ResetResult.COMMIT_FAILED;
        };
    }

    // Only the actual action pays. Its cost may be scaled or capped by the remaining stamina.
    public static void pressPaid(ServerPlayer owner, StandPower power, float staminaBefore, int previousSet) {
        Press press = PRESSES.getOrDefault(owner.getServer(), Map.of()).get(owner.getUUID());
        if (press != null && press.payer == null) {
            press.payer = power;
            press.staminaPaid = Math.max(0.0F, staminaBefore - power.getStamina());
            int currentSet = power.getAbilityCooldownSets(KillerQueenAddon.RESET_DAY_NAME);
            if (currentSet != previousSet) {
                press.cooldownSet = currentSet;
            }
        }
    }

    private static void failedPress(MinecraftServer server, Press press, ResetResult failure) {
        ServerPlayer owner = server.getPlayerList().getPlayer(press.owner);
        if (owner == null) {
            return;
        }
        StandPower power = StandPower.get(owner);
        if (power != null && press.payer == power && power.getPowerType() == KillerQueenAddon.KILLER_QUEEN.get()) {
            press.payer = null;
            if (press.staminaPaid > 0.0F) {
                power.setStamina(power.getStamina() + press.staminaPaid);
            }
            if (press.cooldownSet == power.getAbilityCooldownSets(KillerQueenAddon.RESET_DAY_NAME)) {
                power.restoreAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME, 0);
            }
        }
        // The press sent the Stand away for the flight, but there is no lodge to bring it back from.
        if (owner.isAlive() && !isLodged(owner) && power != null
                && power.getPowerType() == KillerQueenAddon.KILLER_QUEEN.get() && !power.isSummoned()) {
            power.getPowerType().summon(owner, power);
        }
        owner.displayClientMessage(ConditionCheck.message(failure.conditionKey()), true);
    }

    // the world goes back to the chain's checkpoint; its landing is the bomb's node, with the grabbed creature the host
    private static void pressRewind(MinecraftServer server, ServerPlayer owner, Press press) {
        ChainSession chain = chain(server);
        if (chain == null) {
            PRESSES.get(server).remove(press.owner);
            failedPress(server, press, ResetResult.NO_CHECKPOINT);
            return;
        }
        LivingEntity grabbed = findLiving(server, press.host);
        Set<UUID> untouched = new LinkedHashSet<>(erasers(server));
        // Erasure only spares this landing. A host born after the checkpoint needs protection on every loop.
        long landingGameTime = chain.landingGameTime();
        boolean bornAfterMark = grabbed != null && landingGameTime >= 0L
                && bornAfter(grabbed, landingGameTime, server.overworld().getGameTime() - landingGameTime);
        if (bornAfterMark) {
            untouched.add(press.host);
        }
        RewindRequest request = new RewindRequest(untouched, press.owner).respectingTimeImmunities();
        boolean queued = WorldHistory.runAtSafePoint(server, () -> {
            if (!PRESSES.get(server).remove(press.owner, press)) return;
            RewindTransaction transaction = chain.prepareRewind(request);
            if (!(transaction.ready() && transaction.run())) {
                HistoryRefusal reason = transaction.refusal();
                if (reason == HistoryRefusal.NO_CHECKPOINT) {
                    reason = HistoryRuntime.checkpointRefusal(chain);
                }
                LOGGER.warn("Bites the Dust's press rewind of {} was refused: {}", press.owner, reason);
                failedPress(server, press, pressFailure(reason));
                return;
            }
            WholeWorldSession landing = chain.takeLanding();
            // the hold of the press runs over this second too
            if (landing == null) {
                return;
            }
            pauseAfterLanding(server,
                    protect(server, press.owner, landing.markGameTime(), AFTER_LANDING_PROTECTION_TICKS));
            ServerPlayer restored = server.getPlayerList().getPlayer(press.owner);
            LivingEntity host = findLiving(server, press.host);
            if (restored == null || host == null || !validVictim(restored, host)) {
                landing.close();
                return;
            }
            Run before = runs(server).get(press.owner);
            if (before != null) {
                end(server, before, EndCause.NEW_MARK, restored);
            }
            Run run = new Run(press.owner, landing);
            run.markGameTime = restored.serverLevel().getGameTime();
            run.standWasOut = true;
            run.hostAtMark = !bornAfterMark;
            runs(server).put(press.owner, run);
            KillerQueenAddon.state(restored).setBitesTheDustMarker(restored.serverLevel().getDayTime(),
                    run.markGameTime, restored.serverLevel().dimension().location(), landing.id(), List.of());
            bindHost(restored, run, host);
            run.phase = Phase.LODGED;
            disarmStays(server, run);
            noteLanding(server, run);
            // the user's state is his state then; the press is paid all the same
            StandPower power = StandPower.get(restored);
            if (power != null) {
                if (power.usesStamina() && !power.isStaminaInfinite()) {
                    power.consumeStamina(KillerQueenPhase1Spec.BTD_RESET_STAMINA);
                }
                power.setAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME,
                        rotp.addons.killerqueen.ability.BitesTheDustAbility.RESET_COOLDOWN_TICKS);
            }
            KillerQueenStateService.clearPrimaryBomb(restored);
            KillerQueenStateService.clearBlockBomb(restored);
            KillerQueenStateService.recallSheerHeart(restored);
            KillerQueenAddon.syncState(restored);
            run.recording = FateLedger.record(server, new LedgerRequest(SOURCE, press.owner, landing)).orElse(null);
            Set<UUID> exempt = new LinkedHashSet<>(erasers(server));
            exempt.addAll(sparedByARule(request, transaction.request()));
            run.fate = FateLedger.apply(server, press.settled, ApplyRequest.plain().rememberedBy(press.owner)
                    .exempting(exempt.toArray(UUID[]::new))).orElse(null);
        });
        if (!queued) {
            PRESSES.get(server).remove(press.owner);
            failedPress(server, press, ResetResult.COMMIT_FAILED);
        }
    }

    /** A running erase of King Crimson, the key, the reflex or the last chance, heard in this tick. */
    public static void onTimeEraseRunning(TimeEraseRunningEvent event) {
        MinecraftServer server = event.getLevel().getServer();
        if (event.getEraser() instanceof ServerPlayer player && server != null) {
            ERASING.computeIfAbsent(server, ignored -> new HashMap<>()).put(player.getUUID(), server.getTickCount());
            exemptFromRunningFates(server, player.getUUID());
        }
    }

    /**
     * Owner G3-5: an erase that begins while a loop's fate runs takes its eraser out of what is left of it, as one who
     * erased at the landing is out of it from the start. His cracks come off with it.
     */
    private static void exemptFromRunningFates(MinecraftServer server, UUID eraser) {
        for (Run run : new ArrayList<>(runs(server).values())) {
            LedgerSession fate = run.fate;
            if (fate == null || !fate.running()) {
                continue;
            }
            exemptFromFate(server, run, fate, eraser, KillerQueenAddon.id("time_erase"));
        }
    }

    private static void exemptFromFate(MinecraftServer server, Run run, LedgerSession fate, UUID subject,
            ResourceLocation cause) {
        if (run.erasedOutOf != fate) {
            run.erasedOutOfFate.clear();
            run.erasedOutOf = fate;
        }
        if (run.erasedOutOfFate.add(subject)) {
            fate.exempt(subject, cause);
            stopFateCracksOf(server, run, subject);
        }
    }

    /**
     * The players erasing time now (owner G3: an erase keeps its eraser out of the rewind and of the fate after it,
     * and the world still rewinds). The core posts the erase's event in each of its ticks; the rewind runs at the end of
     * the tick, after the levels and the players, where the erase was heard if it still runs.
     */
    public static Set<UUID> erasers(MinecraftServer server) {
        Map<UUID, Integer> heard = ERASING.get(server);
        if (heard == null || heard.isEmpty()) {
            return Set.of();
        }
        int now = server.getTickCount();
        heard.values().removeIf(tick -> tick != now);
        return Set.copyOf(heard.keySet());
    }

    /**
     * A creature that joins a level while a Bites the Dust history runs carries the world's game time of that moment
     * with it, through unloads, portals and restarts; tickCount starts again with each new object of it. One loaded from
     * disk or generated with its terrain is as the history sampled it.
     */
    public static void creatureJoined(ServerLevel level, LivingEntity creature, boolean fromDisk) {
        if (fromDisk || creature instanceof Player || creature.getPersistentData().contains(BORN_TAG)) {
            return;
        }
        MinecraftServer server = level.getServer();
        ChainSession chain = chain(server);
        if (chain != null && chain.running() || !runs(server).isEmpty()) {
            creature.getPersistentData().putLong(BORN_TAG, server.overworld().getGameTime());
        }
    }

    /**
     * Whether a creature came into the world after a history's mark, so that the rewind would take it away: never a
     * player (the history restores one it marked and leaves the rest), nor one that has lived as this object since the
     * mark.
     */
    static boolean bornAfter(LivingEntity creature, long markGameTime, long age) {
        if (creature instanceof Player || creature.tickCount >= age) {
            return false;
        }
        CompoundTag data = creature.getPersistentData();
        return data.contains(BORN_TAG, Tag.TAG_LONG) && data.getLong(BORN_TAG) > markGameTime;
    }

    // ---------------------------------------------------------------- the hold and the protection (T9)

    /**
     * The hold before a rewind (DESIGN 3.12, T9): every creature's thinking pauses, every player is protected and the
     * server takes no interaction from him, for the hold and the protection that follows the landing. Whom a rule of
     * the core's TimeImmunities leaves out of the rewind is protected with the others, but goes on freely.
     */
    private static void holdStill(MinecraftServer server, UUID owner, long rewindPoint, int ticks) {
        Hold hold = protect(server, owner, rewindPoint, ticks + 2);
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof Mob mob && !(entity instanceof StandEntity)
                        && !(entity instanceof KillerQueenGuardEntity) && !hold.spares(mob)) {
                    MobAiPause.pause(mob, ticks + 2);
                }
            }
        }
    }

    /**
     * Row 39: for the second after a landing every creature still stands still, as during the hold. The rewind puts some
     * back as new creatures, and a pause is never saved, so it is given again here to all.
     */
    private static void pauseAfterLanding(MinecraftServer server, Hold hold) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof Mob mob && !(entity instanceof StandEntity)
                        && !(entity instanceof KillerQueenGuardEntity) && !hold.spares(mob)) {
                    MobAiPause.pause(mob, AFTER_LANDING_PROTECTION_TICKS);
                }
            }
        }
    }

    private static Hold protect(MinecraftServer server, UUID owner, long rewindPoint, int ticks) {
        Map<UUID, Hold> holds = HOLDS.computeIfAbsent(server, ignored -> new HashMap<>());
        holds.values().removeIf(hold -> !hold.isOn(server));
        Hold before = holds.get(owner);
        int until = server.getTickCount() + ticks;
        Hold hold = new Hold(owner, rewindPoint, before != null ? Math.max(before.until(), until) : until);
        holds.put(owner, hold);
        return hold;
    }

    /** Whether a Bites the Dust hold, or the second after its landing, is on: players take no harm. */
    public static boolean isHeldStill(@Nullable MinecraftServer server) {
        return server != null
                && HOLDS.getOrDefault(server, Map.of()).values().stream().anyMatch(hold -> hold.isOn(server));
    }

    /** Whether they do nothing now: a hold is on that does not spare them. Always false on a client. */
    public static boolean isHeldStill(Entity entity) {
        MinecraftServer server = entity.getServer();
        return server != null && HOLDS.getOrDefault(server, Map.of()).values().stream()
                .anyMatch(hold -> hold.isOn(server) && !hold.spares(entity));
    }

    // ---------------------------------------------------------------- ways out from outside

    /** Rule G1 follows the bomb in the trigger's eye, including the hold after the blast and travel between levels. */
    public static void onRewindApplied(RewindAppliedEvent event) {
        if (SOURCE.equals(event.getSource()) || event.getLevel().getServer() == null) {
            return;
        }
        MinecraftServer server = event.getLevel().getServer();
        boolean toZero = RETURN_TO_ZERO.equals(event.getSource());
        if (toZero) {
            for (Press press : List.copyOf(PRESSES.getOrDefault(server, Map.of()).values())) {
                if (press.fired >= event.getRewindPoint() && reached(findLiving(server, press.owner), event)) {
                    PRESSES.get(server).remove(press.owner);
                    forgetHold(server, press.owner);
                    if (press.age < CRACK_TICKS) {
                        for (UUID id : press.cracked) {
                            LivingEntity target = findLiving(server, id);
                            if (target != null) sendCracks(target, 0);
                        }
                    }
                }
            }
        }
        for (Run run : new ArrayList<>(runs(server).values())) {
            if (toZero && run.lodged() && isBackBeforeTheLodge(server, run)) {
                forgetHold(server, run.owner);
                end(server, run, EndCause.RETURN_TO_ZERO);
            } else if (toZero && run.lodged()) {
                zeroBlast(server, run, event);
            } else if ((run.phase == Phase.PENDING || run.phase == Phase.HOLD_DETONATION || run.queuedBlast != null)
                    && run.pendingStartGameTime > event.getRewindPoint() && reachesTrigger(server, run, run.pendingTrigger(), event)) {
                end(server, run, EndCause.MANDOM);
            }
        }
    }

    private static void forgetHold(MinecraftServer server, UUID owner) {
        Map<UUID, Hold> holds = HOLDS.get(server);
        if (holds != null) holds.remove(owner);
        forgetHeldDeaths(server, owner, Set.of());
    }

    // The automatic mark is of the trigger tick itself. The landing has already cleared the live trigger.
    private static void zeroBlast(MinecraftServer server, Run run, RewindAppliedEvent event) {
        long point = event.getRewindPoint();
        UUID pendingTrigger = run.pendingTrigger();
        boolean pending = pendingTrigger != null && run.pendingStartGameTime >= point
                && reachesTrigger(server, run, pendingTrigger, event);
        boolean crossed = run.landed != null && run.landed.landedAt() >= point;
        boolean landed = crossed && reachesTrigger(server, run, run.landed.trigger(), event);
        LedgerSession fate = run.fate;
        if (crossed && !landed && fate != null && fate.running()) {
            // The trigger stayed outside. Those the zero did put back have already paid what this loop would take.
            fate.ledger().nodes().stream().map(FateNode::subject).filter(java.util.Objects::nonNull).distinct()
                    .filter(id -> reached(findLiving(server, id), event))
                    .forEach(id -> exemptFromFate(server, run, fate, id, RETURN_TO_ZERO));
        }
        boolean lodge = run.freeLodgeAt >= point && reachesTrigger(server, run, run.host, event);
        if (!pending && !landed && !lodge) return;

        run.queuedBlast = null;
        if (pending) {
            LivingEntity trigger = findLiving(server, pendingTrigger);
            if (trigger instanceof ServerPlayer player) clearTriggerPresentation(player);
            if (trigger != null) sendCracks(trigger, 0);
        }
        forgetHold(server, run.owner);
        ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
        if (landed) {
            if (run.fate != null) run.fate.end(RETURN_TO_ZERO);
            stopFateCracks(server, run);
            run.fate = null;
            run.fateCracksOf = null;
            run.fateCracksFrom = 0;
            run.erasedOutOf = null;
            run.erasedOutOfFate.clear();
            run.recordingLead = (int) Math.max(0L, point - run.landed.recordedFrom());
            run.landed = null;
            run.loops = owner != null && reached(owner, event)
                    ? KillerQueenAddon.state(owner).bitesTheDustLoops() : run.loops - 1;
        }
        if (lodge) {
            run.freeLodgeAt = -1;
            run.recordingLead = (int) Math.max(0L, point - run.markGameTime);
        }
        if (landed || lodge) {
            if (run.recording != null && run.recording.open()) run.recording.restart();
            noteLanding(server, run);
        }
        run.phase = Phase.LODGED;
        run.triggerPlayer = null;
        run.pendingStartGameTime = 0;
        run.pendingAge = run.holdAge = 0;
        run.escapedByErase.clear();
        run.hits.clear();
        run.crashes.clear();
        run.gazes.clear();
        run.stays.clear();
        run.creatureDamage = 0.0F;
        run.lastCreatureSource = null;
        run.sentGaze = run.sentStay = -1.0F;
        disarmStays(server, run);
        LivingEntity host = host(server, run);
        if (host != null) {
            keepHostChunk(run, host);
            run.guard.discard((ServerLevel) host.level());
            if (owner != null) {
                KillerQueenState state = KillerQueenAddon.state(owner);
                state.bitesTheDustLoops(run.loops);
                restoreLodgedVictim(owner, run);
                BitesTheDustVictimIndex.get(server).reconcile(run.owner, run.host, host.level().dimension().location(),
                        run.session.id(), state.bitesTheDustMarkerDimension(), run.markGameTime);
                KillerQueenAddon.syncState(owner);
            }
        }
    }

    // runs live in memory and stay through somebody else's rewind; the owner's own state, taken back, knows of no host
    private static boolean isBackBeforeTheLodge(MinecraftServer server, Run run) {
        ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
        return owner != null && (!run.session.id().equals(KillerQueenAddon.state(owner).bitesTheDustMarkerEpoch())
                || !run.host.equals(KillerQueenAddon.state(owner).bitesTheDustVictimUuid()));
    }

    private static boolean reachesTrigger(MinecraftServer server, Run run, @Nullable UUID id, RewindAppliedEvent event) {
        if (RETURN_TO_ZERO.equals(event.getSource()) && event.getRewinder() != null
                && event.getRewinder().getUUID().equals(id)) return true;
        ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
        if (owner != null && (event.isExcluded(owner) || event.sparesTimeAbilityOf(owner))) {
            return false;
        }
        return id != null && reached(findLiving(server, id), event);
    }

    private static boolean reached(@Nullable LivingEntity trigger, RewindAppliedEvent event) {
        return trigger != null && trigger.level() == event.getLevel()
                && event.getRegion().intersects(trigger.getBoundingBox())
                && !event.isExcluded(trigger) && !event.sparesTimeAbilityOf(trigger);
    }

    /** The Disabler's time phase (row KQ6): another owner's bomb whose host, guard or target is in range ends. */
    public static void onNullificationTime(rotp.core.api.stand.StandNullificationEvent.Time event) {
        MinecraftServer server = event.getLevel().getServer();
        for (Run run : new ArrayList<>(runs(server).values())) {
            if (event.isCaster(run.owner)) {
                continue;
            }
            LivingEntity host = host(server, run);
            ServerPlayer owner = server.getPlayerList().getPlayer(run.owner);
            LivingEntity trigger = run.triggerPlayer != null ? findLiving(server, run.triggerPlayer) : null;
            KillerQueenGuardEntity guard = host != null && host.level() instanceof ServerLevel level
                    ? run.guard.entity(level) : null;
            boolean inRange = event.isInRange(host)
                    || event.isInRange(guard)
                    || event.isInRange(trigger)
                    || run.host == null && event.isInRange(owner);
            if (inRange) {
                end(server, run, EndCause.DISABLER);
            }
        }
    }

    public static void entityDied(LivingEntity entity) {
        MinecraftServer server = entity.getServer();
        if (server == null || WorldHistory.isApplying(server)) {
            return;
        }
        for (Run run : new ArrayList<>(runs(server).values())) {
            if (entity.getUUID().equals(run.owner)) {
                end(server, run, EndCause.OWNER_DEATH, entity instanceof ServerPlayer player ? player : null);
            } else if (entity.getUUID().equals(run.host) && run.lodged()) {
                end(server, run, EndCause.HOST_LOST);
            } else if (entity instanceof ServerPlayer) {
                run.diedInLoop.add(entity.getUUID());
            }
        }
        BitesTheDustVictimIndex.get(server).revokeVictim(entity.getUUID());
    }

    /** What a player killed inside a loop dropped: the rewind gives him back what he had, so these go with it. */
    public static void playerDropped(ServerPlayer player, java.util.Collection<ItemEntity> drops) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        for (Run run : runs(server).values()) {
            if (run.diedInLoop.contains(player.getUUID())) {
                Set<UUID> his = run.loopDrops.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashSet<>());
                drops.forEach(drop -> his.add(drop.getUUID()));
            }
        }
    }

    public static void hostRemoved(Entity entity) {
        MinecraftServer server = entity.getServer();
        if (server == null || WorldHistory.isApplying(server) || entity instanceof Player) {
            return;
        }
        for (Run run : new ArrayList<>(runs(server).values())) {
            if (entity.getUUID().equals(run.host) && run.lodged()
                    && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
                end(server, run, EndCause.HOST_LOST);
            }
        }
    }

    /** Portals and history can recreate the same host UUID in a chunk that is still loading. */
    public static void hostJoined(ServerLevel level, LivingEntity host) {
        Run run = runForHost(level.getServer(), host);
        if (run != null) {
            run.joiningHost = host;
        }
    }

    public static void playerLoggedOut(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || WorldHistory.isApplying(server)) {
            return;
        }
        for (Run run : new ArrayList<>(runs(server).values())) {
            if (player.getUUID().equals(run.owner)) {
                end(server, run, EndCause.OWNER_LOGOUT, player);
            } else if (player.getUUID().equals(run.host)) {
                end(server, run, EndCause.HOST_LOST);
            } else {
                // a logout ends his part in the loop: he logs in again as the game left him, his drops where they lie
                run.diedInLoop.remove(player.getUUID());
                run.loopDrops.remove(player.getUUID());
            }
        }
        release(server, player.getUUID());
        clearTriggerPresentation(player);
    }

    /** No run outlives the server process: a login finds the mark of a run that is gone and clears it. */
    public static void reconnectOwner(ServerPlayer owner) {
        if (owner.getServer() != null
                && !WorldHistory.isApplying(owner.getServer())
                && run(owner) == null) {
            clearPersistent(owner);
            clearTriggerPresentation(owner);
        }
    }

    public static void trackPlayerAcrossMarkers(ServerPlayer player) {}

    public static void playerChangedDimension(ServerPlayer player) {}

    public static void levelUnloaded(ServerLevel level) {
        CRACK_WINDOWS.keySet().removeIf(entity -> entity.level() == level);
    }

    public static void cancelForOwner(MinecraftServer server, UUID ownerUuid) {}

    public static void clear(MinecraftServer server) {
        CRACK_WINDOWS.keySet().removeIf(entity -> entity.getServer() == server);

        Map<UUID, Run> removed;
        synchronized (RUNS) {
            removed = RUNS.remove(server);
        }
        if (removed != null) {
            removed.values().forEach(BitesTheDustService::releaseHostChunk);
        }
        HELD.remove(server);
        BLASTING.clear();
        CHAINS.remove(server);
        PRESSES.remove(server);
        ERASING.remove(server);
        HOLDS.remove(server);
        Map<UUID, ChargeRecording> recordings = PRESS_RECORDINGS.remove(server);
        if (recordings != null) {
            recordings.values().forEach(charge -> charge.recording().close());
        }
    }

    // ---------------------------------------------------------------- the aim (1.16 SelectHayato)

    /**
     * 1.16's mouse target, which RemoveTimeMarker.replaceAction read to offer put_dust and SelectHayato checked and
     * performed on: the vanilla pick and, when that met nothing and the Stand is out, the Stand's precision ray from
     * the camera; with the Stand away nothing past the vanilla pick. On the server an aimed entity the server cannot
     * find is no target.
     */
    public static ActionTarget aimedTarget(Player owner) {
        if (owner == null) {
            return ActionTarget.EMPTY;
        }
        Level level = owner.level();
        ActionTargetAim aim = userAim(owner);
        if (aim != null && !level.isClientSide() && aim.isClientEntityMissing()) {
            return ActionTarget.EMPTY;
        }
        ActionTarget target = aim != null && aim.getTarget() != null
                ? aim.getTarget().copy().resolveEntityId(level)
                : ActionTarget.EMPTY;
        StandEntity stand = StandUtil.getSummonedStand(owner);
        if (target.getType() == ActionTarget.TargetType.EMPTY && stand != null) {
            LivingEntity camera = stand.isManuallyControlled() ? stand : owner;
            double reach = camera == stand
                    ? stand.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE)
                    : StandPrecisionRay.reach(owner, stand);
            boolean wallsHideEntities = StandSkillWalls.wallsHideEntities(level, putDust(owner));
            target = StandEntityPunchAbility.aimAssist(owner)
                    ? StandPrecisionRay.trace(camera, stand, reach, 0.0D, true, wallsHideEntities)
                    : StandPrecisionRay.crosshair(camera, stand, reach, true, wallsHideEntities);
        }
        return target;
    }

    // The aims only go from the user's client to the server, so that client reads the aim it sends
    @Nullable
    private static ActionTargetAim userAim(Player owner) {
        ActionTargetAim aim = owner.level().isClientSide() && owner == ClientProxy.getClientPlayer()
                ? ClientsideAim.playerAim
                : LivingComponentAction.getAim(owner);
        return aim;
    }

    @Nullable
    private static Ability putDust(Player owner) {
        StandPower power = StandPower.get(owner);
        return power != null && power.hasPower()
                ? power.getMoveset().getAbility(KillerQueenAddon.PUT_DUST_NAME)
                : null;
    }

    @Nullable
    public static LivingEntity aimedLiving(Player owner) {
        return aimedLiving(owner, aimedTarget(owner));
    }

    @Nullable
    private static LivingEntity aimedLiving(Player owner, @Nullable ActionTarget target) {
        if (owner == null || target == null) {
            return null;
        }
        Entity entity = target.resolveEntityId(owner.level()).getMainEntity();
        // 1.16 Action.checkRangeAndTarget (PowerBaseImpl.checkTarget): 8 blocks from the summoned Stand, else the
        // user, to the target's box, 4 out of the performer's sight; farther, the target emptied
        return entity instanceof LivingEntity living
                && living != owner
                && ActionTargetRange.isEntityWithinRange(
                        ActionTargetRange.standPerformer(owner),
                        living,
                        ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ
                                * Mth.square(StandUserSize.stand(owner).reachScale()))
                ? living
                : null;
    }

    @Nullable
    public static LivingEntity targetedVictim(Player owner) {
        return targetedVictim(owner, aimedTarget(owner));
    }

    @Nullable
    public static LivingEntity targetedVictim(Player owner, @Nullable ActionTarget target) {
        LivingEntity living = aimedLiving(owner, target);
        return living != null && validVictim(owner, living) ? living : null;
    }

    // 1.16 SelectHayato :70-72 'bites_za_has': another user already chose the entity
    public static boolean isOtherUsersVictim(Player owner, LivingEntity entity) {
        MinecraftServer server = entity.getServer();
        if (entity.level().isClientSide() || server == null) {
            return false;
        }
        for (Run run : runs(server).values()) {
            if (entity.getUUID().equals(run.host) && !run.owner.equals(owner.getUUID())) {
                return true;
            }
        }
        return false;
    }

    // 1.16 SelectHayato :73-77 'is_stand_user': IStandPower.hadAnyStand
    public static boolean isStandUser(LivingEntity entity) {
        StandPower power = StandPower.get(entity);
        return power != null && (power.hasPower() || power.userStandAwakeningState.hadStandBefore);
    }

    /** A host (3.4): a living creature or player with no Stand now or before, not a Stand, not in Creative. */
    public static boolean validVictim(Player owner, LivingEntity victim) {
        return victim != null
                && victim != owner
                && victim.isAlive()
                && !(victim instanceof StandEntity)
                && !(victim instanceof KillerQueenGuardEntity)
                && !(victim instanceof Player player && (player.isCreative() || player.isSpectator()))
                && !isStandUser(victim);
    }

    // ---------------------------------------------------------------- helpers

    private static Map<UUID, Run> runs(MinecraftServer server) {
        synchronized (RUNS) {
            return RUNS.computeIfAbsent(server, ignored -> new LinkedHashMap<>());
        }
    }

    @Nullable
    private static LivingEntity host(MinecraftServer server, Run run) {
        return run.host != null ? findLiving(server, run.host) : null;
    }

    private static void restoreLodgedVictim(ServerPlayer owner, Run run) {
        LivingEntity host = host(owner.getServer(), run);
        Level level = host != null ? host.level()
                : run.hostChunk != null ? run.hostChunk.level() : owner.serverLevel();
        KillerQueenAddon.state(owner).selectBitesTheDustVictim(run.host, level.dimension().location());
    }

    @Nullable
    private static LivingEntity tickHostChunk(MinecraftServer server, ServerPlayer owner, Run run) {
        LivingEntity visible = host(server, run);
        if (visible != null && !visible.isRemoved()) {
            run.trackedHost = visible;
        } else {
            visible = null;
            if ((run.trackedHost == null || run.trackedHost.isRemoved())
                    && run.joiningHost != null && run.joiningHost.isAddedToLevel()) {
                run.trackedHost = run.joiningHost;
            }
        }
        run.joiningHost = null;
        LivingEntity tracked = run.trackedHost;
        if (tracked != null) {
            Entity.RemovalReason removal = tracked.getRemovalReason();
            if (removal != null ? removal.shouldDestroy() : !tracked.isAlive()) {
                end(server, run, EndCause.HOST_LOST);
                return null;
            }
            // The last position still identifies the chunk while a tracked mob is hidden or saved there.
            if (removal == null || removal == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
                keepHostChunk(run, tracked);
                if (KillerQueenAddon.state(owner).updateBitesTheDustVictimDimension(run.host,
                        tracked.level().dimension().location())) {
                    KillerQueenAddon.syncState(owner);
                }
            }
        }
        if (run.hostChunk != null) {
            // Vanilla idles the entity loop of a playerless dimension after 300 ticks.
            run.hostChunk.level().resetEmptyTime();
        }
        return visible;
    }

    private static void keepHostChunk(Run run, LivingEntity host) {
        run.trackedHost = host;
        ServerLevel level = (ServerLevel) host.level();
        ChunkPos pos = host.chunkPosition();
        HostChunk old = run.hostChunk;
        if (old != null && old.level() == level && old.pos().equals(pos)) {
            return;
        }
        level.getChunkSource().addRegionTicket(HOST_TICKET, pos, HOST_TICKET_DISTANCE, run.owner);
        run.hostChunk = new HostChunk(level, pos);
        if (old != null) {
            old.release(run.owner);
            if (old.level() != level) {
                run.guard.discard(old.level());
                BitesTheDustVictimIndex.get(level.getServer()).observeVictimDimension(run.host, level.dimension().location());
            }
        }
    }

    private static void releaseHostChunk(Run run) {
        if (run.hostChunk != null) {
            run.hostChunk.release(run.owner);
            run.hostChunk = null;
        }
    }

    @Nullable
    static LivingEntity findLiving(MinecraftServer server, UUID uuid) {
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player != null) {
            return player;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(uuid) instanceof LivingEntity living) {
                return living;
            }
        }
        return null;
    }

    /**
     * Whose blow it is (pass 4f): a body a punch flung (the core's entity_flew_into, credited to the body itself) is its
     * thrower's, as a shot is its shooter's; a creature flung into the host never attacked it. With no thrower known (an
     * impact brought back by a rewind or loaded from a save keeps none) it is nobody's: the world's harm.
     */
    @Nullable
    static Entity blowSource(DamageSource damage) {
        if (damage.is(rotp.core.init.ModDamageTypes.ENTITY_FLEW_INTO)) {
            rotp.core.mechanics.KnockbackCollisionImpact impact = damage.getEntity() != null
                    ? rotp.core.mechanics.KnockbackCollisionImpact.getExistingHandler(damage.getEntity())
                    : null;
            return impact != null ? ((rotp.addons.killerqueen.mixin.KnockbackImpactAccessor) impact).killerQueen$thrower()
                    : null;
        }
        return damage.getEntity();
    }

    @Nullable
    private static LivingEntity resolveAttacker(@Nullable Entity source) {
        if (source instanceof StandEntity stand) {
            // a Stand with no user is still an attacker, not the world's harm
            return stand.getUser() != null ? stand.getUser() : stand;
        }
        return source instanceof LivingEntity living ? living : null;
    }

    private static long dayTimeAtMark(ServerPlayer owner) {
        KillerQueenState state = KillerQueenAddon.state(owner);
        return state.hasBitesTheDustMarker() ? state.bitesTheDustMarkerTime() : owner.serverLevel().getDayTime();
    }

    /** The user's Killer Queen skin as the guard and the tiny Killer Queen read it: "" for the default. */
    public static String skinOf(@Nullable ServerPlayer owner) {
        StandPower power = owner != null ? StandPower.get(owner) : null;
        return power != null ? power.getSelectedSkin().map(ResourceLocation::toString).orElse("") : "";
    }

    static void forceUnsummon(ServerPlayer owner) {
        StandPower power = StandPower.get(owner);
        if (power != null
                && power.getPowerType() == KillerQueenAddon.KILLER_QUEEN.get()
                && power.getSummonedStandEntity() != null) {
            power.getPowerType().forceUnsummon(owner, power);
        }
    }

    private static void syncTriggerPresentation(ServerPlayer trigger, UUID owner, @Nullable UUID host, int ticks) {
        if (host != null && KillerQueenAddon.state(trigger).setBitesTheDustTrigger(owner, host, ticks)) {
            KillerQueenAddon.syncState(trigger);
        }
    }

    private static void clearTriggerPresentation(ServerPlayer player) {
        if (player.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)
                && KillerQueenAddon.state(player).clearBitesTheDustTrigger()) {
            KillerQueenAddon.syncState(player);
        }
    }

    static int pendingAgeForTests(MinecraftServer server, UUID owner) {
        Run run = runs(server).get(owner);
        return run != null && run.phase == Phase.PENDING ? run.pendingAge : -1;
    }

    @Nullable
    static UUID pendingTriggerForTests(MinecraftServer server, UUID owner) {
        Run run = runs(server).get(owner);
        return run != null && run.phase == Phase.PENDING ? run.triggerPlayer : null;
    }

    static void triggerForTests(ServerPlayer owner, LivingEntity trigger) {
        Run run = run(owner);
        if (run != null) {
            trigger(owner.getServer(), run, trigger, "test");
        }
    }

    // what a blow was, for the log: its damage type's id (a message id is shared: a Stand's attack has "player", as a
    // hand's does), and what carried it when that is not the one it counts for (the core's punch has the Stand for its
    // own entity: "jojo_ripples:stand_attack through rotp_kingcrimson:kingcrimson")
    private static String describe(DamageSource damage, LivingEntity counted) {
        String type = damage.typeHolder().unwrapKey().map(key -> key.location().toString()).orElseGet(damage::getMsgId);
        Entity carrier = damage.getDirectEntity() != null ? damage.getDirectEntity() : damage.getEntity();
        return carrier != null && carrier != counted ? type + " through " + EntityType.getKey(carrier.getType()) : type;
    }
}
