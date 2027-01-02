package rotp.addons.kingcrimson.epitaph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonEpitaphForesightSpec;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFate;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipScope;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipSlowdown;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateLedger;
import net.minecraft.util.RandomSource;
import net.minecraft.network.chat.Component;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import rotp.addons.kingcrimson.epitaph.human.ForcedWalk;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.replay.ActionMirror;
import rotp.addons.kingcrimson.epitaph.replay.EpitaphProtectedItems;
import rotp.addons.kingcrimson.epitaph.replay.FateRules;
import rotp.addons.kingcrimson.epitaph.replay.OpExecutor;
import rotp.addons.kingcrimson.epitaph.replay.PuppetBinder;
import rotp.addons.kingcrimson.epitaph.replay.PuppetBinder.Binding;
import rotp.addons.kingcrimson.epitaph.replay.PuppetTick;
import rotp.addons.kingcrimson.epitaph.replay.ReleaseState;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.addons.kingcrimson.epitaph.sandbox.PhantomFactory;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxDriver;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.addons.kingcrimson.epitaph.view.PhantomStream;
import rotp.addons.kingcrimson.epitaph.window.PullBack;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal;
import rotp.addons.kingcrimson.network.EpitaphNoticePayload;
import rotp.addons.kingcrimson.network.EpitaphSessionPayload;
import rotp.addons.kingcrimson.network.EpitaphShortcutPayload;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.time.TimeImmunities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * One prediction: the room where the future is lived ahead, the record it leaves, and the bodies that then carry the
 * record out. Each server tick, before the level ticks, the clocks advance, the room is kept ahead of them, and for
 * every tick of the future the bodies pass they are placed on their tracks and the ops of that tick happen for real.
 */
public final class EpitaphSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final int id;
    private final ServerPlayer user;
    private final ServerLevel level;
    private final EpitaphMode mode;
    /** The timeline barriers the server had passed at the press (R3-09). */
    private final int barrierEpoch;
    private final EpitaphClock clock;
    private final EpitaphRecord record;
    private final SandboxRoom room;
    private final PhantomStream stream;
    private final PuppetBinder binder = new PuppetBinder();
    /** The real entities of the prediction by key: the bodies of the roots, and what was spawned for real since. */
    private final Map<Integer, Entity> bodies = new HashMap<>();
    /**
     * Humans whose phantoms are foreseen while their bodies are not carried: nothing foreseen of or for them happens.
     * The user from the press when he is not to be walked; any walked player from the moment his part is void.
     */
    private final Set<ActorKey> unwalked = new HashSet<>();
    /** The journal of the window, from the press to the pull-back of a prediction that has one; null at any other time. */
    @Nullable
    private WindowJournal window;
    private final boolean userWalkedFromPress;
    /** The players a rule exempted at the press: never walked, never pulled back, told instead. */
    private final Set<ServerPlayer> exempt = new HashSet<>();
    /** Those of them who are still told: their phantoms are shown, to the user and to themselves. */
    private final List<ServerPlayer> told = new ArrayList<>();
    private boolean userVoid;
    private boolean eraseNoted;
    private boolean timeEraseStarted;
    private final @Nullable EpitaphClipScope clipPressScope;
    private final @Nullable RandomSource clipRandom;
    private boolean clipDecided;
    /**
     * Whether the clip's playing slows the time of the server: at the press of the key it does; the prediction that comes
     * ahead of a fate (it has a script) only shows, and never takes the time of everyone on the server for that.
     */
    private boolean slowsTime = true;
    /** How long the decision of the last manga clip took (NH-14), for the profile. */
    public static volatile long lastDecisionNanos;
    /** What the manga clip was decided from: its events, the room's ticks, the moment, and the clip (none before it is). */
    @Nullable
    private Decision decision;
    /** The decided clip as the summary line tells it; null before the decision. */
    @Nullable
    private String clipSummary;

    public record Decision(List<EpitaphClipEvents.ClipEvent> events, int lived, int decidedAt, EpitaphClip clip) {}
    /** What the press costs him, paid once the vision is decided (NH-02); nothing if it never is. */
    @Nullable
    private Runnable payOnDecision;
    /**
     * The caster's own creatures (tamed by him, his horse) and a creature under his crosshair that is no foe of his: never
     * bound, nothing foreseen of or for them happens (R4-02), as for a friend under the crosshair.
     */
    private final Set<Entity> hisCreatures = new HashSet<>();
    /** What left its track early from outside (leftEarly): a creature, or a thing of its own such as a shot. */
    private final Set<ActorKey> leftEarly = new HashSet<>();
    /** What each creature of the prediction was set on at the press: what it is set on again when its track ends (NH-12). */
    private final Map<Integer, PressMind> pressMinds = new HashMap<>();

    /** A creature's target and anger at the press. */
    public record PressMind(@Nullable LivingEntity target, @Nullable java.util.UUID angryAt, int angerTime) {}

    /** Players under the crosshair at the press who are not hostile to him: never walked, never fought (NH-03, NH-06). */
    private final Set<ServerPlayer> friends = new HashSet<>();
    /** The mark of the face was handed to the vision that plays on (manga form). */
    private boolean markHandedOver;
    /** The deaths that are about to happen as they were foreseen, by body: their loot is the loot of the record. */
    private final Map<Integer, ForeseenDeath> foreseenDeaths = new HashMap<>();
    private final long budgetNanos;
    private final int leaksAtStart = EpitaphSandbox.leaks();
    private boolean phaseOverTold;
    private boolean roomDone;
    private boolean ended;
    @Nullable
    private EpitaphEnd endedAs;
    private boolean paused;
    private int passed;
    /** Whether the last server tick of the prediction carried the bodies past a whole tick of the future. */
    private boolean wholeTickPassed;
    /** The walk let the way out of the user through: until that comes to nothing or frees him, his time is his own. */
    private boolean ownTime;
    private long ownTimeJudgedFrom;
    /** Null for a prediction of Epitaph; for a vision of fate, what makes it one. */
    @Nullable
    private final FateSpec fate;
    /** The players of a vision of fate who are shown it besides the user, while they are. */
    private final List<ServerPlayer> fateViewers = new ArrayList<>();
    /** Players of a vision of fate who left it, by death, logout or level: they are shown it no more. */
    private final Set<ServerPlayer> fateDropped = new HashSet<>();
    /** Players other than the user whose erase began or who stepped in the middle of an op: looked at after it. */
    private final Set<ServerPlayer> erasesNoted = new HashSet<>();

    EpitaphSession(int id, ServerPlayer user, EpitaphMode mode, int foresightTicks, int phaseTicks, List<Entity> targets,
            @Nullable Entity crosshair) {
        this(id, user, mode, foresightTicks, phaseTicks, targets, crosshair, null);
    }

    /**
     * For a vision of fate the targets are every root, the user among them, and nobody is under a crosshair: all the
     * players of the cluster are walked but the exempt, and none has a way out beyond Time Erase and Return to Zero.
     */
    EpitaphSession(int id, ServerPlayer user, EpitaphMode mode, int foresightTicks, int phaseTicks, List<Entity> targets,
            @Nullable Entity crosshair, @Nullable FateSpec fate) {
        this.id = id;
        this.user = user;
        this.fate = fate;
        this.level = user.serverLevel();
        this.mode = mode;
        this.barrierEpoch = FateLedger.barrierEpoch(user.server);
        this.clock = new EpitaphClock(mode, foresightTicks, phaseTicks);
        this.record = new EpitaphRecord(foresightTicks);
        this.room = new SandboxRoom(level, record, KingCrimsonConfig.epitaphMaxChildren());
        EpitaphSessions.building(room);
        this.stream = new PhantomStream(user, id, foresightTicks);
        room.watch(stream);
        this.budgetNanos = KingCrimsonConfig.epitaphSimBudgetNanos();
        boolean manga = mode == EpitaphMode.MANGA_CLIP;
        if (manga) {
            room.clipFormFor(ActorKey.of(user));
        }
        // The caster of Epitaph keeps control of himself (NH-04, the owner's rule of 2026-11-22): nothing foreseen of or for
        // him happens. Only a vision of fate walks its players.
        this.userWalkedFromPress = !manga && fate != null && !fate.exempts(user) && !exemptFromSoloReplay(user);
        boolean inWindow = mode == EpitaphMode.MULTI_WINDOW;
        List<Entity> roots = new ArrayList<>(targets);
        roots.removeIf(target -> TargetContacts.owner(target) != target || EpitaphProtectedItems.protectsItself(target));
        if (manga || mode == EpitaphMode.SOLO_SLOW) {
            roots.removeIf(TimeImmunities::exemptFromSlow);
        } else if (fate == null) {
            roots.removeIf(target -> EpitaphTargeting.isExempt(target, user));
        }
        // The roots of a vision of fate are whole already: the user and his group are among them.
        if (manga && user.isPassenger()) {
            // The manga form carries nobody: one who rides is lived with all aboard, and keeps his seat and his mount.
            for (Entity member : EpitaphTargeting.aboardWith(user)) {
                if (!roots.contains(member)) {
                    roots.add(member);
                }
            }
        }
        if (fate == null && (manga || !user.isPassenger())) {
            roots.add(user);
        } else if (fate == null && userWalkedFromPress) {
            // A user who rides is one with what he rides (the owner, 2026-11-11), as a player he aims at is: both are
            // foreseen and he is walked on it. One who keeps control keeps his seat and his mount, and neither is
            // foreseen; so it is when what he rides cannot be foreseen.
            for (Entity member : EpitaphTargeting.groupOf(user)) {
                if (!roots.contains(member)) {
                    roots.add(member);
                }
            }
        }
        clipPressScope = manga ? EpitaphClipScope.atPress(user, roots, EpitaphTargeting.aimedAt(user, crosshair, roots)) : null;
        clipRandom = manga ? RandomSource.create(level.getRandom().nextLong()) : null;
        if (fate == null && crosshair instanceof ServerPlayer aimedPlayer && aimedPlayer != user
                && !rotp.addons.kingcrimson.epitaph.human.PlayerHostility.hostile(aimedPlayer, user)) {
            friends.add(aimedPlayer);
        }
        for (Entity target : manga ? List.<Entity>of() : roots) {
            // Asked once, at the press: what he is at the press is what he is for this prediction.
            if (target instanceof ServerPlayer human && (fate != null ? fate.exempts(human)
                    : human != user && EpitaphPredictions.isExempt(human))) {
                exempt.add(human);
            }
        }
        for (Entity root : manga ? List.<Entity>of() : roots) {
            if (!(root instanceof ServerPlayer human)) {
                continue;
            }
            if (exempt.contains(human)) {
                // Nothing of his ends, and his phantom is shown: it is what the mind guesses of him (EPITAPH-ARCH 3.7).
                continue;
            }
            if (!walked(human)) {
                // A human who is not walked: his part is void from the press. The phantom of the caster of Epitaph is
                // his foreseen self, foreseen and shown as in the manga form (NH-04), unless his setting has it stand;
                // any other one only stands, and is nobody to watch.
                if (!foreseesTheCaster(human)) {
                    room.hide(ActorKey.of(root));
                }
            } else if (!inWindow) {
                // What he was in the middle of ends before the copies are made: only what is walked from the press. In a
                // vision of fate every player is as one a prediction is aimed at: the copy of his Stand takes it over.
                EpitaphSessions.endActionsInProgress(human, human == user && fate == null);
            } else if (human == user) {
                // In a window nothing ends at the press. What the Stand of the user does is taken over by no copy all
                // the same: it ends when he is pulled back (EPITAPH-ARCH, rulings R4 point 3 and R12 point 5).
                room.leaveOut(ActorKey.of(root));
            }
        }
        List<Entity> made = PhantomFactory.build(room, roots);
        for (Entity real : made) {
            if (fate == null && real instanceof Mob mob) {
                pressMinds.put(mob.getId(), new PressMind(mob.getTarget(),
                        mob instanceof net.minecraft.world.entity.NeutralMob neutral ? neutral.getPersistentAngerTarget() : null,
                        mob instanceof net.minecraft.world.entity.NeutralMob neutral ? neutral.getRemainingPersistentAngerTime() : 0));
            }
        }
        for (Entity real : made) {
            bodies.put(real.getId(), real);
            if (manga) {
                continue;
            }
            if (exemptFromSoloReplay(real)) {
                unwalked.add(ActorKey.of(real));
                continue;
            }
            EntityTrack track = record.track(real.getId());
            if (real instanceof ServerPlayer human) {
                if (track == null || !walked(human)) {
                    unwalked.add(ActorKey.of(real));
                } else if (!inWindow) {
                    bind(real, track).walk = new ForcedWalk(human);
                }
            } else if (fate == null && isHisCreature(real, crosshair)) {
                // his own, or no foe of his under his crosshair: it stays its own, as a friend does (R4-02)
                hisCreatures.add(real);
                unwalked.add(ActorKey.of(real));
            } else if (!inWindow && track != null && !unwalked.contains(track.owner())) {
                // The Stand of a human who is not walked stays his own, as he does.
                ActionMirror.adopt(bind(real, track));
            }
        }
        if (!manga && (!walked(user) || record.track(user.getId()) == null)) {
            userVoid = true;
            unwalked.add(ActorKey.of(user));
        }
        if (inWindow) {
            openWindow(made);
        }
        giveMinds(crosshair);
    }

    // A creature of the caster's: tamed by him or his horse; or the one under his crosshair when it is no foe of his.
    private boolean isHisCreature(Entity real, @Nullable Entity crosshair) {
        if (real instanceof net.minecraft.world.entity.OwnableEntity owned && user.getUUID().equals(owned.getOwnerUUID())) {
            return true;
        }
        if (real != crosshair || !(real instanceof LivingEntity living) || real instanceof Player) {
            return false;
        }
        boolean hostile = living instanceof Enemy || living instanceof Mob mob && mob.getTarget() == user
                || living instanceof net.minecraft.world.entity.NeutralMob neutral && user.getUUID().equals(neutral.getPersistentAngerTarget());
        return !hostile;
    }

    /**
     * A replayed blast leaves slow-exempt bodies alone in a slow prediction. Epitaph also spares unbound players, the
     * caster's creatures and their Stands (a blow on a Stand is passed on to its user).
     */
    public boolean sparedByReplay(Entity entity) {
        if (exemptFromSoloReplay(entity)) {
            return true;
        }
        if (entity instanceof StandEntity stand && stand.getUser() != null && stand.getUser() != entity) {
            entity = stand.getUser();
        }
        return exemptFromSoloReplay(entity)
                || fate == null && (entity instanceof Player && binder.of(entity) == null || hisCreatures.contains(entity));
    }

    /** Whether this creature is the caster's own, or no foe of his under his crosshair (R4-02). */
    public boolean isHisCreature(Entity entity) {
        return hisCreatures.contains(entity);
    }

    /**
     * A creature left its track before its end, from outside (killed, taken away): in a prediction of Epitaph nothing more
     * foreseen of it happens (R4-01), as for a player whose part is void.
     */
    public void leftEarly(Entity body) {
        if (fate == null && binder.of(body) != null) {
            unwalked.add(ActorKey.of(body));
            leftEarly.add(ActorKey.of(body));
        }
    }

    // The caster of Epitaph is never walked (NH-04): his setting says whether his phantom acts as his foreseen self in the
    // vision (the default) or only stands.
    private boolean foreseesTheCaster(ServerPlayer human) {
        return human == user && fate == null && KingCrimsonConfig.epitaphUserFollowsPhantom();
    }

    // Whether this human is walked along what his phantom does: the user by his setting, a player the prediction is
    // aimed at always. From the press, or in a window from the pull-back.
    private boolean walked(ServerPlayer human) {
        return mode != EpitaphMode.MANGA_CLIP && (human == user ? userWalkedFromPress : !exempt.contains(human) && !friends.contains(human));
    }

    // The window opens (EPITAPH-ARCH 3.5): everybody who will be walked or carried is kept as he is now, and from here
    // to the pull-back what he does to the world is written down. Nobody is bound; the bodies wait at tick 0.
    private void openWindow(List<Entity> made) {
        window = WindowJournal.open(user, (gone, why) -> voidPart(gone));
        for (Entity real : made) {
            EntityTrack track = record.track(real.getId());
            if (track != null && !unwalked.contains(track.owner()) && !unwalked.contains(track.key())) {
                window.join(real, track.owner().equals(track.key()) ? null : bodies.get(track.owner().id()));
            }
        }
        for (Entity real : made) {
            // What he moves in a container cannot be put back blind.
            if (real instanceof ServerPlayer human && human.containerMenu != human.inventoryMenu) {
                WindowJournal.holeIfParticipant(human, "he had a container open at the press");
            }
        }
        clock.holdBodies();
    }

    // A walked human is led by what his phantom does. That of the user fights what hunts him, and what he aimed at if
    // that is a foe; that of a player he aimed at fights him back, with the same mind. A human who is not walked gets
    // none: his phantom stands for nobody to be led by.
    private void giveMinds(@Nullable Entity crosshair) {
        Entity own = room.phantom(user.getId());
        // a player he aimed at who is no foe of his is fought by nobody (NH-03, NH-06)
        Entity aimed = crosshair instanceof Enemy || crosshair instanceof Player && !friends.contains(crosshair)
                ? room.phantom(crosshair.getId()) : null;
        for (Entity body : List.copyOf(bodies.values())) {
            if (!(body instanceof ServerPlayer human)
                    || unwalked.contains(ActorKey.of(human)) && !exempt.contains(human) && !foreseesTheCaster(human)
                    || !(room.phantom(human.getId()) instanceof EpitaphPlayerPhantom copy)) {
                continue;
            }
            if (fate != null) {
                // Fate sets nobody against anybody: each fights what hunts him.
                PhantomBrain.give(room, copy, foe -> foe instanceof Mob mob && mob.getTarget() == copy);
            } else if (mode == EpitaphMode.MANGA_CLIP) {
                giveMangaMind(human, copy, own, aimed);
            } else if (human == user) {
                PhantomBrain.give(room, copy, foe -> foe instanceof Mob mob && mob.getTarget() == copy || foe == aimed);
            } else {
                PhantomBrain.give(room, copy, foe -> foe == own);
            }
        }
    }

    // A human of the manga form (revision 3, R9, R10, §11.11, §11.12) sees and reacts as a person. The caster fights what
    // hunts him, what he aimed at, and a player set on him, once he has seen it; a player hostile to him at the press
    // fights him; any other player goes on as he went, and fights only who struck him in the room.
    private void giveMangaMind(ServerPlayer human, EpitaphPlayerPhantom copy, @Nullable Entity own, @Nullable Entity aimed) {
        int jitter = room.sequence(KingCrimsonAddon.id("epitaph_reaction")).nextInt(3) - 1;
        if (human == user) {
            var awareness = new rotp.addons.kingcrimson.epitaph.human.HumanAwareness(room, copy,
                    KingCrimsonConfig.epitaphClipSightRange(), KingCrimsonConfig.epitaphClipViewHalfAngle(), true, jitter);
            PhantomBrain.giveHuman(room, copy, foe -> foe instanceof Mob mob && mob.getTarget() == copy || foe == aimed
                    || foe instanceof EpitaphPlayerPhantom other && other.mind() != null && other.mind().getTarget() == copy
                    || struckLately(copy, foe), awareness, false);
            return;
        }
        boolean hostile = rotp.addons.kingcrimson.epitaph.human.PlayerHostility.hostile(human, user);
        var awareness = new rotp.addons.kingcrimson.epitaph.human.HumanAwareness(room, copy,
                KingCrimsonEpitaphForesightSpec.CLIP_PLAYER_SIGHT_RANGE, KingCrimsonConfig.epitaphClipViewHalfAngle(), false, jitter);
        if (hostile && own != null && human.hasLineOfSight(user)) {
            // he had the caster in sight as he set on him
            awareness.knowFromTheStart(own);
        }
        PhantomBrain mind = PhantomBrain.giveHuman(room, copy, foe -> hostile && foe == own || struckLately(copy, foe), awareness,
                !hostile);
        // a foe is played with all he has, as ever: that is the danger the caster foresees
        if (mind != null && !hostile && clipPressScope != null && (clipPressScope.aims() || clipPressScope.rides())) {
            mind.showsNoMoreThanIsSeen();
        }
    }

    // Who struck this phantom in the room a moment ago: fought back.
    private static boolean struckLately(LivingEntity phantom, LivingEntity foe) {
        return phantom.getLastHurtByMob() == foe
                && phantom.tickCount - phantom.getLastHurtByMobTimestamp() <= KingCrimsonEpitaphForesightSpec.CLIP_RETALIATE_TICKS;
    }

    /**
     * What the press costs, paid once a vision is decided: the manga form's clip chosen, the full form's phantoms watched.
     * A press that decides nothing (it saw nothing, a barrier, a fault, his erase, his death or his leaving) costs nothing.
     */
    public void payWhenDecided(Runnable pay) {
        payOnDecision = pay;
    }

    private void payForTheVision() {
        Runnable pay = payOnDecision;
        payOnDecision = null;
        if (pay != null && fate == null && user.isAlive()) {
            pay.run();
        }
    }

    /** What this creature of a prediction of Epitaph was set on at the press; null for none known. */
    @Nullable
    public PressMind pressMind(Entity creature) {
        return pressMinds.get(creature.getId());
    }

    /** What the manga clip was decided from; null before the decision, or when nothing was decided. */
    @Nullable
    public Decision decision() {
        return decision;
    }

    /** Whether this player was under the crosshair at the press and is no foe of the caster. */
    public boolean isFriend(ServerPlayer player) {
        return friends.contains(player);
    }

    /** The number the client of the user knows this prediction by. */
    public int id() {
        return id;
    }

    public ServerPlayer user() {
        return user;
    }

    /** What the user is shown of the phantoms. */
    public PhantomStream stream() {
        return stream;
    }

    public ServerLevel level() {
        return level;
    }

    public EpitaphMode mode() {
        return mode;
    }

    public EpitaphClock clock() {
        return clock;
    }

    public EpitaphRecord record() {
        return record;
    }

    public SandboxRoom room() {
        return room;
    }

    public PuppetBinder binder() {
        return binder;
    }

    public boolean ended() {
        return ended;
    }

    /** Whether this is a vision of fate rather than a prediction of Epitaph: it has no user of its own. */
    public boolean isFate() {
        return fate != null;
    }

    /** What makes it a vision of fate, null for a prediction of Epitaph. */
    @Nullable
    public FateSpec fate() {
        return fate;
    }

    /** Whether this vision of fate is still shown to that player: one of its cluster, there, and not dropped. */
    public boolean showsFateTo(@Nullable Player player) {
        return fate != null && fate.players().contains(player) && !fateDropped.contains(player);
    }

    /** Whether this vision of fate walks that player along his foreseen track now. */
    public boolean fateWalks(@Nullable Entity player) {
        Binding binding = fate != null && player instanceof ServerPlayer ? binder.of(player) : null;
        return binding != null && binding.walk != null;
    }

    /**
     * Time Erase or Return to Zero of this player changed his fate (DESIGN D.3, the owner's two exits): from here he and
     * what is his go free where they stand, and nothing foreseen of him or for him happens. Everybody else goes on as
     * foreseen (I.8). True when he was held by this vision.
     */
    public boolean exitFate(ServerPlayer player, ResourceLocation cause) {
        if (fate == null || bodies.get(player.getId()) != player || unwalked.contains(ActorKey.of(player))) {
            return false;
        }
        LOGGER.info("Epitaph[fate] vision {}: {} changed his fate ({})", id, player.getScoreboardName(), cause);
        voidPart(player);
        return true;
    }

    /** A player of this vision of fate died, logged out or left the level: he is shown it no more. */
    public void dropFateViewer(ServerPlayer player) {
        if (!showsFateTo(player)) {
            return;
        }
        fateDropped.add(player);
        if (player == user) {
            stream.stopViewer();
        } else {
            fateViewers.remove(player);
            stream.notTo(player);
        }
        if (player.connection != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, EpitaphSessionPayload.of(id, EpitaphSessionPayload.Kind.END));
        }
    }

    /** Whether this prediction foresees that other player: he is one of those it was aimed at. */
    public boolean aimsAt(ServerPlayer player) {
        return player != user && bodies.get(player.getId()) == player
                && (mode != EpitaphMode.MANGA_CLIP && mode != EpitaphMode.SOLO_SLOW || !TimeImmunities.exemptFromSlow(player));
    }

    /**
     * Whether this prediction is aimed at that other player and holds him still: from the press until he is let go or his
     * part is void.
     */
    public boolean predicts(@Nullable Player player) {
        if (fate != null) {
            // In a vision of fate the user is one of the cluster; an exempt player is free, and counts as held by none.
            return fateWalks(player);
        }
        if (player == null || player == user || bodies.get(player.getId()) != player) {
            return false;
        }
        // In a window he is not on his track yet, and is predicted all the same until he is a hole.
        WindowJournal.Participant waiting = window != null ? window.of(player) : null;
        return binder.of(player) != null || waiting != null && !waiting.isHole() || told.contains(player);
    }

    /** Whether a rule exempted this player at the press of this prediction. */
    public boolean exempts(@Nullable Player player) {
        return exempt.contains(player);
    }

    /** Whether this player is told of this prediction now: it is aimed at him, a rule exempted him, and it is not broken. */
    public boolean tells(@Nullable Player player) {
        return told.contains(player);
    }

    // He is told, and from here he is sent what the phantoms that are his do.
    private void tell(ServerPlayer player) {
        if (player.isRemoved() || player.connection == null || player.hasDisconnected() || bodies.get(player.getId()) != player) {
            return;
        }
        told.add(player);
        // He is told that he is foreseen, and shown nothing of it: Epitaph's phantoms are the caster's alone (the owner,
        // 2026-11-20). A vision of fate shows its players all of it, by its own way.
        PacketDistributor.sendToPlayer(player, new EpitaphNoticePayload(id, true));
    }

    /**
     * He is told no more, and his phantom and what is its leave the view of the user: he broke the prediction, its phantom
     * phase is over, or it ended. Nothing foreseen of him or for him ever happens, told or not.
     */
    public void untell(ServerPlayer player) {
        if (!told.remove(player)) {
            return;
        }
        ActorKey key = ActorKey.of(player);
        room.hide(key);
        List<Integer> gone = new ArrayList<>();
        for (SandboxRoom.Phantom phantom : room.all()) {
            if (phantom.owner.equals(key)) {
                gone.add(phantom.key.id());
            }
        }
        stream.forget(gone);
        if (player.connection != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new EpitaphNoticePayload(id, false));
        }
    }

    private void untellAll() {
        for (ServerPlayer player : List.copyOf(told)) {
            untell(player);
        }
    }

    /**
     * The one call that breaks it for a player who is told (EPITAPH-ARCH 3.7): his phantom ends there and then. The
     * prediction goes on without him, and nothing is given back to its user.
     */
    public void breakFor(ServerPlayer player, ResourceLocation cause) {
        if (told.contains(player)) {
            LOGGER.info("Epitaph[break] {}: {} broke the prediction that was aimed at him ({})", user.getScoreboardName(),
                    player.getScoreboardName(), cause);
            untell(player);
        }
    }

    /** Why the prediction is over, null while it runs. */
    @Nullable
    public EpitaphEnd endedAs() {
        return endedAs;
    }

    public boolean paused() {
        return paused;
    }

    /** The last whole tick of the future whose ops were carried out. */
    public int passed() {
        return passed;
    }

    /** The real entity that stands under a key now, null when it has none or is gone. */
    @Nullable
    public Entity bodyOf(ActorKey key) {
        Entity body = bodies.get(key.id());
        return body != null && !body.isRemoved() ? body : null;
    }

    /** Whether the real entity under this key was there and is gone. */
    public boolean isGone(ActorKey key) {
        Entity body = bodies.get(key.id());
        return body != null && body.isRemoved();
    }

    public Binding bind(Entity body, EntityTrack track) {
        bodies.put(body.getId(), body);
        if (body instanceof Mob mob) {
            // A pause of its thinking it had at the press is lived by its copy, which was given it (T5).
            MobAiPause.end(mob);
        }
        return binder.bind(body, track);
    }

    public boolean exemptFromSoloReplay(@Nullable Entity body) {
        return mode == EpitaphMode.SOLO_SLOW && TimeImmunities.exemptFromSlow(body);
    }

    /** A body that first appears during replay may have its own immunity by the time it enters the level. */
    public void bindNewBody(Entity body, @Nullable EntityTrack track, int tick) {
        if (exemptFromSoloReplay(body) || EpitaphProtectedItems.protectsItself(body)) {
            unwalked.add(ActorKey.of(body));
            registerFree(body);
        } else if (track != null) {
            PuppetTick.place(level, bind(body, track), tick);
        } else {
            registerFree(body);
        }
    }

    /** A real entity of the prediction that is on no track: a dropped item, an entity past the cap of children. */
    public void registerFree(Entity entity) {
        bodies.put(entity.getId(), entity);
        stream.arrived(ActorKey.of(entity));
    }

    private record ForeseenDeath(LivingEntity body, RecordedOp.Death death) {}

    /** The next death of this body is the one that was foreseen. */
    public void expectDeath(LivingEntity body, RecordedOp.Death death) {
        foreseenDeaths.put(body.getId(), new ForeseenDeath(body, death));
    }

    public void forgetDeath(Entity body) {
        ForeseenDeath foreseen = foreseenDeaths.get(body.getId());
        if (foreseen != null && foreseen.body == body) {
            foreseenDeaths.remove(body.getId());
        }
    }

    /** The foreseen death this body is dying of, taken out so that it is used once; null for any other death. */
    @Nullable
    public RecordedOp.Death takeForeseenDeath(LivingEntity body) {
        ForeseenDeath foreseen = foreseenDeaths.get(body.getId());
        if (foreseen == null || foreseen.body != body) {
            return null;
        }
        foreseenDeaths.remove(body.getId());
        return foreseen.death;
    }

    /** Takes a body off its track without an end state: it was removed, or it died as foreseen. A walked player is free. */
    public void unbind(Entity body) {
        Binding binding = binder.release(body);
        if (binding != null) {
            PuppetBinder.givePause(binding);
            stream.arrived(ActorKey.of(body));
            if (binding.walk != null) {
                binding.walk.end();
            }
            ActionMirror.letGo(this, binding);
        }
    }

    /** The user is told that his prediction began and is sent the phantoms as they stand at the press. */
    void begin() {
        if (mode == EpitaphMode.MANGA_CLIP) {
            return;
        }
        int[] held = new int[binder.all().size()];
        int index = 0;
        for (Binding binding : binder.all()) {
            held[index++] = binding.body.getId();
        }
        if (fate != null) {
            // Every player of the cluster sees all of it, the exempt too: nobody of a vision of fate is told it is aimed at him.
            for (ServerPlayer player : fate.players()) {
                if (player != user && player.connection != null && !player.hasDisconnected()) {
                    fateViewers.add(player);
                }
            }
        }
        tell(new EpitaphSessionPayload(id, EpitaphSessionPayload.Kind.BEGIN, mode, clock.foresight(), clock.phase(),
                stream.sounds(), held, fate != null ? fate.look() : null));
        if (fate != null) {
            for (ServerPlayer player : fateViewers) {
                stream.alsoTo(player, about -> true);
            }
        } else {
            for (ServerPlayer player : exempt) {
                tell(player);
            }
        }
        stream.sendThrough(0);
        for (Binding binding : binder.all()) {
            if (binding.walk != null) {
                binding.walk.begin();
            }
        }
    }

    private void tell(EpitaphSessionPayload what) {
        if (user.connection != null && !user.hasDisconnected() && !fateDropped.contains(user)) {
            PacketDistributor.sendToPlayer(user, what);
        }
        for (ServerPlayer viewer : fateViewers) {
            if (viewer.connection != null && !viewer.hasDisconnected()) {
                PacketDistributor.sendToPlayer(viewer, what);
            }
        }
    }

    /** Whether the operation belongs to or would affect a part of the prediction that can no longer be replayed. */
    public boolean skips(RecordedOp op) {
        ActorKey actor = op.actor();
        ActorKey on = switch (op) {
            case RecordedOp.Damage damage -> damage.victim();
            case RecordedOp.Death death -> death.victim();
            case RecordedOp.Effect effect -> effect.victim();
            case RecordedOp.EffectRemoved gone -> gone.victim();
            case RecordedOp.Packets packets -> packets.about();
            default -> ActorKey.NONE;
        };
        if (mode == EpitaphMode.SOLO_SLOW && (unwalked.contains(actor) || exemptFromSoloReplay(bodyOf(actor))
                || exemptFromSoloReplay(bodyOf(on))
                || op instanceof RecordedOp.Mount mount && exemptFromSoloReplay(bodyOf(mount.vehicle()))
                || op instanceof RecordedOp.ItemMoves things && things.owners().anyMatch(key -> exemptFromSoloReplay(bodyOf(key))))) {
            return true;
        }
        if (unwalked.isEmpty()) {
            return false;
        }
        ActorKey owner = record.ownerOf(op);
        // N3, N6: a thing of its own on a track of its own (a shot, its blast too) answers for its own ops. Gone early, they
        // void; still there, its shooter's leaving early does not void them.
        boolean ownThing = !actor.isNone() && !actor.equals(owner) && record.track(actor) != null;
        if (ownThing && leftEarly.contains(actor)) {
            return true;
        }
        if (unwalked.contains(owner)
                && !(ownThing && leftEarly.contains(owner) && bodyOf(actor) != null && !unwalked.contains(actor))) {
            return true;
        }
        if (unwalked.contains(on) || op instanceof RecordedOp.ItemMoves things && things.owners().anyMatch(unwalked::contains)) {
            return true;
        }
        // nor on his Stand: what is done to it is passed on to him
        EntityTrack struck = on.isNone() ? null : record.track(on);
        return struck != null && !struck.owner().isNone() && !struck.owner().equals(on) && unwalked.contains(struck.owner())
                && bodyOf(on) instanceof StandEntity;
    }

    /** Whether the op is the own of a walked player, or was done to one: after such an op an erase of his is looked for. */
    public boolean touchesWalked(RecordedOp op) {
        ActorKey on = op instanceof RecordedOp.Damage damage ? damage.victim()
                : op instanceof RecordedOp.Effect effect ? effect.victim() : ActorKey.NONE;
        return isWalked(record.ownerOf(op)) || isWalked(on);
    }

    private boolean isWalked(ActorKey key) {
        Binding binding = key.isNone() || !(bodies.get(key.id()) instanceof ServerPlayer human) ? null : binder.of(human);
        return binding != null && binding.walk != null;
    }

    public void noteTimeErase() {
        timeEraseStarted = true;
        if (!OpExecutor.isReplaying(this)) {
            endForTimeErase();
        }
    }

    /** A foreseen hit can start a reflex erase inside replay. Close once the current operation returns. */
    public boolean endForTimeErase() {
        if (!timeEraseStarted) {
            return false;
        }
        end(EpitaphEnd.TIME_ERASE);
        return true;
    }

    /** A step or an escape from fate voids only the user's part, after the current operation if it is replaying. */
    public void noteErase() {
        eraseNoted = true;
        if (!EpitaphSandbox.replaying()) {
            checkErase();
        }
    }

    /**
     * A player of a vision of fate began an erase or stepped through erased time: his part is void from this moment, as
     * the user's is in a prediction of Epitaph. In the middle of an op of the record it is done when the op is.
     */
    public void noteEraseOf(ServerPlayer player) {
        if (player == user) {
            noteErase();
            return;
        }
        erasesNoted.add(player);
        if (!EpitaphSandbox.replaying()) {
            checkErase();
        }
    }

    /** Looked at as each tick of the prediction begins and after each op that touched a walked player. */
    public void checkErase() {
        if (endForTimeErase()) {
            return;
        }
        if (!userVoid && (eraseNoted || KingCrimsonTemporalStateService.isErasing(user))) {
            voidPart(user);
        }
        // A player the prediction is aimed at who erases time, by a King Crimson of his own: his part is void as well.
        for (Entity body : List.copyOf(bodies.values())) {
            if (body != user && body instanceof ServerPlayer walked && !unwalked.contains(ActorKey.of(walked))
                    && (KingCrimsonTemporalStateService.isErasing(walked) || erasesNoted.contains(walked))) {
                voidPart(walked);
            }
        }
    }

    public boolean userVoid() {
        return userVoid;
    }

    /**
     * A player lived through the death that was foreseen for him (EPITAPH-ARCH, ruling R14). From here he is as a user
     * whose part is void: he and what is his go free where they stand, his Stand stays out, and no later op of his own
     * or on him is carried out.
     */
    public void livedThroughHisDeath(Entity player) {
        if (player instanceof ServerPlayer human) {
            voidPartOf(human);
        }
    }

    /**
     * From here nothing foreseen of this player or for him happens, and he and what is his go free where they stand: he
     * died, logged out or left the level, or lived through the death foreseen for him. Everybody else goes on as recorded.
     */
    public void voidPartOf(ServerPlayer player) {
        if (bodies.get(player.getId()) == player && !unwalked.contains(ActorKey.of(player))) {
            voidPart(player);
        }
    }

    /**
     * A walked player pressed his way out, Time Erase or its step, and the walk let it through (EPITAPH-ARCH, ruling R5;
     * for a player the prediction is aimed at, the decision of the owner of 2026-11-11). His Stand is his again at once. For
     * the one who foresees, his time is his own from here, though his body stays on its track until his part is void: his
     * tick is not held and no rate is answered for him or his Stand, so that the wind-up of his erase is as long as always.
     */
    public void wayOutPressed(ServerPlayer walked) {
        Binding own = binder.of(walked);
        if (own != null && own.walk != null) {
            // His Stand is his again at once: it is the Stand that winds his erase up, and a body on a track does not tick.
            for (Binding binding : binder.all()) {
                if (binding.body instanceof StandEntity stand && stand.getUser() == walked) {
                    unbind(stand);
                }
            }
            if (walked == user) {
                ownTime = true;
                // The press is asked before it does anything: what came of it is looked at from the tick after next.
                ownTimeJudgedFrom = level.getGameTime() + 2L;
            }
        }
    }

    public boolean ownTime() {
        return ownTime;
    }

    /** Whether this is the user or his Stand while his time is his own. */
    public boolean isOnOwnTime(Entity entity) {
        return ownTime && (entity == user || entity instanceof StandEntity stand && stand.getUser() == user);
    }

    /**
     * Whether the tick of the being of the user is held now: he is walked, his time is not his own, and the last server
     * tick took his track past no whole tick (in the slow phase three server ticks in four). His being then lives at
     * the pace of his track: hunger, air, fire, his effects, his cooldowns.
     */
    public boolean holdsBeingOfUser() {
        Binding own = binder.of(user);
        return own != null && own.walk != null && !ownTime && !wholeTickPassed && !TimeStopState.shouldFreezeOnServer(user);
    }

    private boolean wayOutUnderWay() {
        if (KingCrimsonTemporalStateService.isErasing(user)) {
            return true;
        }
        StandPower power = StandPower.get(user);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        return isWayOut(LivingComponentAction.getCurEntityAction(user, PowerClass.STAND))
                || stand != null && isWayOut(LivingComponentAction.getCurEntityAction(stand));
    }

    private static boolean isWayOut(@Nullable EntityActionInstance action) {
        // The step is no action: it is done within its press.
        return action != null && !action.isOver() && action.ability instanceof KingCrimsonTimeEraseAbility;
    }

    // His walk ends where he stands, his phantom and what it made leave the view with the loot of the deaths that will
    // not happen now, and no later op of his or on him is carried out. Everybody else goes on as recorded.
    private void voidPart(Entity player) {
        if (player == user) {
            userVoid = true;
        }
        ActorKey key = ActorKey.of(player);
        unwalked.add(key);
        if (window != null) {
            // In a window: he is a hole, and is not pulled back.
            window.leave(player, "nothing foreseen of him happens any more");
        }
        unbind(player);
        // What is his in the world goes free with him: his Stand, and what he threw.
        for (Binding binding : binder.all()) {
            if (binding.track.owner().equals(key)) {
                unbind(binding.body);
            }
        }
        room.hide(key);
        List<Integer> gone = new ArrayList<>();
        for (SandboxRoom.Phantom phantom : room.all()) {
            if (phantom.owner.equals(key)) {
                gone.add(phantom.key.id());
            }
        }
        for (int tick = passed + 1; tick <= record.foresight(); tick++) {
            for (RecordedOp op : record.ops(tick)) {
                if (op instanceof RecordedOp.Death death && key.equals(record.ownerOf(op))) {
                    for (RecordedOp.Drop drop : death.drops()) {
                        room.unsee(drop.child());
                        gone.add(drop.child().id());
                    }
                }
            }
        }
        stream.forget(gone);
    }

    /**
     * A rewind went over this region (EPITAPH-ARCH, the ruling on question 7): a rewind is the one power that undoes what
     * happened, so for whoever of the prediction is in the region, or was taken out of the world by it, the prediction is
     * over. One the prediction was aimed at, or its user, leaves it with what is his, and nothing foreseen of him or for
     * him happens any more: a creature stands where the rewind put it, as a player whose part is void does. A thing of
     * one who stays leaves alone. In a window they are holes. Everybody else goes on as recorded.
     */
    public void rewound(AABB region) {
        if (ended) {
            return;
        }
        for (Entity body : List.copyOf(bodies.values())) {
            ActorKey key = ActorKey.of(body);
            EntityTrack track = record.track(body.getId());
            if (track == null || unwalked.contains(key) || unwalked.contains(track.owner())
                    || !body.isRemoved() && !body.getBoundingBox().intersects(region)
                    || binder.of(body) == null && (window == null || window.of(body) == null)) {
                continue;
            }
            if (track.owner().equals(key)) {
                voidPart(body);
                if (body instanceof Mob mob && !mob.isRemoved()) {
                    mob.getNavigation().stop();
                }
            } else {
                unwalked.add(key);
                if (window != null) {
                    window.leave(body, "a rewind went over it");
                }
                unbind(body);
                room.unsee(key);
                stream.forget(List.of(key.id()));
            }
        }
    }

    /** A creature is let go where it stands, as it is: its track is no longer its fate. */
    public void letGo(Entity body) {
        Binding binding = binder.of(body);
        if (binding != null) {
            // nothing more foreseen of it happens (N2), as for any other early leave
            leftEarly(body);
            unbind(body);
            if (body instanceof Mob mob) {
                mob.getNavigation().stop();
            }
            FateRules.payDebt(binding);
        }
    }

    /** The nodes of a fate that name the one who foresees, to be lived in his room: before it is lived, once. */
    void script(List<FatedBeat> beats) {
        room.script(ActorKey.of(user), beats);
        slowsTime = beats.isEmpty();
    }

    /** Lives the room ahead while this much time lasts: at the press, and to fill a tick's budget. */
    void runAhead() {
        simulate(0);
    }

    /** Lives the room to the end of the foresight now, whatever it costs: for a measurement, not for play. */
    public void foreseeAll() {
        simulate(clock.foresight());
    }

    /** Whether the room has lived all it will: to the end of the foresight, or until nothing was left in it. */
    public boolean foreseen() {
        return roomDone;
    }

    /** One server tick of the prediction, before the level ticks. */
    void tick() {
        if (ended) {
            return;
        }
        if (fate != null) {
            // A vision of fate is nobody's: it goes on while one of its players is there to be shown it.
            if (fate.nobodyLeft(level, fateDropped)) {
                end(EpitaphEnd.CANCELLED);
                return;
            }
        } else {
            if (user.isRemoved() || user.level() != level) {
                end(EpitaphEnd.USER_LEFT_LEVEL);
                return;
            }
            if (!KingCrimsonAddon.isKingCrimsonUser(user)) {
                end(EpitaphEnd.STAND_LOST);
                return;
            }
        }
        if (mode == EpitaphMode.MANGA_CLIP) {
            if (endForTimeErase() || isHeld()) {
                return;
            }
            clock.advanceClip();
            // the decision has a tick of its own, with no room work in it (NH-14)
            if (roomDone || room.tick() >= clock.foresight() || clock.elapsed() >= EpitaphClip.DECIDE_DEADLINE_TICKS) {
                long began = System.nanoTime();
                decideClip();
                lastDecisionNanos = System.nanoTime() - began;
                end(EpitaphEnd.COMPLETE);
                return;
            }
            simulate(0);
            return;
        }
        wholeTickPassed = false;
        if (ownTime && (userVoid || level.getGameTime() >= ownTimeJudgedFrom && !wayOutUnderWay())) {
            ownTime = false;
        }
        if (mode == EpitaphMode.SOLO_SLOW) {
            for (Binding binding : binder.all()) {
                if (exemptFromSoloReplay(binding.body)) {
                    unwalked.add(binding.track.key());
                    unbind(binding.body);
                    FateRules.payDebt(binding);
                }
            }
        }
        paused = isHeld();
        if (paused) {
            return;
        }
        checkErase();
        if (ended) {
            return;
        }
        int before = passed;
        clock.advance();
        // In a window the bodies wait at the press and do not drive the room: it lives a tick for each tick of the server
        // at the least, and what the budget allows beyond that.
        simulate(window != null ? room.tick() + 1 : (int) Math.ceil(clock.body() - 1.0E-9D));
        clock.holdShownTo(room.tick());
        show();
        if (window != null) {
            if (!windowIsOver()) {
                return;
            }
            pullBack();
        }
        carry();
        if (ended) {
            return;
        }
        wholeTickPassed = passed > before;
        if (passed >= clock.foresight()) {
            end(EpitaphEnd.COMPLETE);
        }
    }

    private void decideClip() {
        if (FateLedger.barrierEpoch(level.getServer()) != barrierEpoch) {
            // the timeline it was foreseen in ended while it was foreseen (Made in Heaven): nothing of it is decided (R3-09)
            tellClip(EpitaphClipPayload.end(id, EpitaphClipPayload.Reason.CANCELLED));
            clipDecided = true;
            return;
        }
        int lived = room.tick();
        int now = clock.elapsed();
        EpitaphClipScope scope = java.util.Objects.requireNonNull(clipPressScope).withRecord(record, lived, room);
        var events = EpitaphClipEvents.of(record, lived, scope, room, this::realClipBody);
        int firstNode = room.script().stream().mapToInt(FatedBeat::at).min().orElse(EpitaphClipChooser.NO_NODE);
        EpitaphClip clip = EpitaphClipChooser.choose(events, lived, now, firstNode, java.util.Objects.requireNonNull(clipRandom));
        decision = new Decision(List.copyOf(events), lived, now, clip);
        clipSummary = describeClip(decision);
        if (clip.equals(EpitaphClip.NONE)) {
            tellClip(EpitaphClipPayload.end(id, EpitaphClipPayload.Reason.NOTHING));
            user.displayClientMessage(Component.translatable("rotp_kingcrimson.message.epitaph_saw_nothing"), true);
            clipDecided = true;
            return;
        }
        var opening = EpitaphPhantomFramePayload.openingFrames(id, stream.opening(clip.start(), scope::shows));
        var nodes = EpitaphClipFate.nodes(events.stream().filter(this::permitsClipFate).toList(), clip, now, this::realClipBody,
                id -> bodies.get(id) != null ? bodies.get(id).getUUID() : null, room);
        var server = level.getServer();
        var fateSession = nodes.isEmpty() ? null : FateLedger.apply(server,
                FateLedger.settled(server, KingCrimsonAddon.id("epitaph_clip"), nodes), EpitaphClipFates.request()).orElse(null);
        var chosen = EpitaphClipChooser.chosen(events, clip);
        EpitaphClipFates.add(user, id, fateSession, clip, chosen == null || chosen.victim() == user.getId());
        tellClip(new EpitaphClipPayload(id, EpitaphClipPayload.Kind.BEGIN, clip.start() - now, clip.length(),
                clip.peak() - clip.start(), EpitaphClipPayload.Reason.NONE));
        if (user.connection != null && !user.hasDisconnected()) {
            for (var frame : opening) {
                PacketDistributor.sendToPlayer(user, frame);
            }
            // the clip's frames go out a few a tick ahead of his playback, one a tick (NH-14)
            List<EpitaphPhantomFramePayload> frames = new ArrayList<>(clip.length());
            for (int frame = 0; frame < clip.length(); frame++) {
                frames.add(new EpitaphPhantomFramePayload(id, frame, stream.frame(clip.start() + frame, scope::shows)));
            }
            EpitaphClipFates.send(user, id, frames);
        }
        if (slowsTime) {
            EpitaphClipSlowdown.begin(server, level, user.getUUID(), id, KingCrimsonConfig.epitaphClipSlowTicks(clip.length()));
        }
        Set<java.util.UUID> aimedAt = new HashSet<>();
        for (Entity body : bodies.values()) {
            if (body instanceof ServerPlayer human && aimsAt(human)) {
                aimedAt.add(human.getUUID());
            }
        }
        // the clip plays one frame a tick after its opening: the face stays on him for as long
        EpitaphClipFates.holdMark(user, aimedAt, clip.length() + 1);
        markHandedOver = true;
        clipDecided = true;
        payForTheVision();
    }

    @Nullable
    private LivingEntity realClipBody(int id) {
        return bodies.get(id) instanceof LivingEntity living && level.getEntity(id) == living ? living : null;
    }

    /**
     * Whether a clip fixes what it shows in this event: only what is done to the one who foresees. A clip about the one under
     * their crosshair is shown and binds nobody (decided 2026-12-30), neither that one nor whoever strikes it. This is the
     * only place that says so: for what others do to that one to be fixed as well, the user's own blows never,
     * {@code !event.attacker().equals(ActorKey.of(user))} is the answer.
     */
    private boolean fixes(EpitaphClipEvents.ClipEvent event) {
        return event.victim() == user.getId();
    }

    private boolean permitsClipFate(EpitaphClipEvents.ClipEvent event) {
        if (!fixes(event)) {
            return false;
        }
        ActorKey direct = switch (event.op()) {
            case RecordedOp.Damage hit -> ActorKey.of(hit.source().getDirectEntity());
            case RecordedOp.Attack attack -> attack.attack();
            case null, default -> ActorKey.NONE;
        };
        // a node of fate is the ledger's: nothing of the clip fixes it
        return !event.fated()
                && !TimeImmunities.exemptFromSlow(bodies.get(event.victim()))
                && !TimeImmunities.exemptFromSlow(bodies.get(event.attacker().id()))
                && !TimeImmunities.exemptFromSlow(bodies.get(direct.id()));
    }

    private void tellClip(EpitaphClipPayload payload) {
        if (user.connection != null && !user.hasDisconnected()) {
            PacketDistributor.sendToPlayer(user, payload);
        }
    }

    // Stopped time that holds the user or a body holds the whole prediction, and so does a frozen tick rate.
    private boolean isHeld() {
        if (!level.tickRateManager().runsNormally() || TimeStopState.shouldFreezeOnServer(user)) {
            return true;
        }
        for (Binding binding : binder.all()) {
            if (!binding.body.isRemoved() && TimeStopState.shouldFreezeOnServer(binding.body)) {
                return true;
            }
        }
        if (window != null) {
            for (WindowJournal.Participant participant : window.participants()) {
                if (!participant.isHole() && !participant.entity().isRemoved() && TimeStopState.shouldFreezeOnServer(participant.entity())) {
                    return true;
                }
            }
        }
        return false;
    }

    // The window is over when the phantoms have run their whole future and the phase has passed. A room that cannot keep
    // up stretches it, to twice the phase; then the prediction is cut to what was lived.
    private boolean windowIsOver() {
        return clock.elapsed() >= clock.phase() && roomDone || clock.elapsed() >= 2 * clock.phase();
    }

    /**
     * The end of the window (EPITAPH-ARCH 5.4), in one server tick: everybody who took part is put back as he was at the
     * press, with what he did undone; then the bodies are bound, the players walked, and the record is carried out from
     * its first tick. Who could not be put back is a hole: he keeps what he did, and nothing foreseen of him happens.
     */
    private void pullBack() {
        WindowJournal journal = window;
        window = null;
        untellAll();
        if (!roomDone) {
            SandboxDriver.finish(room);
            roomDone = true;
        }
        journal.letExemptGo();
        for (WindowJournal.Participant participant : journal.participants()) {
            // A prediction of his own that another player of the window runs is undone with the rest.
            EpitaphSession own = !participant.isHole() && participant.entity() instanceof ServerPlayer human && human != user
                    ? EpitaphSessions.of(human) : null;
            if (own != null) {
                own.end(EpitaphEnd.CANCELLED);
            }
        }
        boolean whole = PullBack.run(journal);
        clock.releaseBodies();
        if (!whole) {
            return;
        }
        for (WindowJournal.Participant participant : journal.participants()) {
            Entity real = participant.entity();
            EntityTrack track = record.track(real.getId());
            if (participant.isHole() || track == null || EpitaphProtectedItems.protectsItself(real)
                    || unwalked.contains(track.owner()) || unwalked.contains(track.key())) {
                continue;
            }
            Binding binding = bind(real, track);
            if (real instanceof ServerPlayer human) {
                // What he is in the middle of ends here, as at the press of a prediction that binds at once (ruling R4).
                EpitaphSessions.endActionsInProgress(human, human == user);
                binding.walk = new ForcedWalk(human);
                binding.walk.begin();
            } else {
                SandboxRoom.Phantom phantom = room.info(track.key());
                ActionMirror.putBack(this, binding, phantom != null ? phantom.takenOver() : null);
            }
            PuppetTick.place(level, binding, 0);
        }
    }

    /** Ends the window now, whatever its clock says, with the room as far as it has lived: for a test, which then sees the pull-back. */
    public void closeWindowNow() {
        if (window != null && !ended) {
            pullBack();
        }
    }

    /** The journal of the window while it is open, null before a press that has none and after the pull-back. */
    @Nullable
    public WindowJournal window() {
        return window;
    }

    // The user is sent every tick of the future the shown clock has passed: the phantoms do not wait for the bodies.
    private void show() {
        stream.sendThrough((int) Math.floor(clock.shown() + 1.0E-9D));
        if (!phaseOverTold && !clock.inPhase()) {
            phaseOverTold = true;
            if (window == null) {
                // The phantoms have been watched: what was guessed of an exempt player goes. In a window, at the pull-back.
                untellAll();
            }
            tell(EpitaphSessionPayload.of(id, EpitaphSessionPayload.Kind.PHASE_OVER));
            resendEffects();
            payForTheVision();
        }
    }

    // In the slow phase the being of the walked user lived at the pace of his track while his client counted his effects
    // down at its own: at the end of the phase he is told what they really are.
    private void resendEffects() {
        Binding own = binder.of(user);
        if (mode == EpitaphMode.SOLO_SLOW && own != null && own.walk != null && user.connection != null && !user.hasDisconnected()) {
            for (MobEffectInstance effect : user.getActiveEffects()) {
                user.connection.send(new ClientboundUpdateMobEffectPacket(user.getId(), effect, false));
            }
        }
    }

    // The room is always ahead of the bodies; beyond that it runs on while the budget of this tick lasts.
    // The visions of fate share one budget per server tick; what the bodies need is lived whatever is left of it.
    private void simulate(int needed) {
        long start = System.nanoTime();
        int serverTick = level.getServer().getTickCount();
        long deadline = start + (fate != null ? FateSpec.allowance(serverTick) : budgetNanos);
        while (!roomDone && (room.tick() < needed || System.nanoTime() < deadline)) {
            SandboxDriver.step(room);
            if (room.tick() >= clock.foresight()) {
                SandboxDriver.finish(room);
                roomDone = true;
            } else if (room.phantoms().isEmpty() && room.script().isEmpty()) {
                roomDone = true;
            }
        }
        if (fate != null) {
            FateSpec.spend(serverTick, System.nanoTime() - start);
        }
    }

    // For each whole tick the bodies pass: place them, then the ops of that tick, then the ends of tracks.
    private void carry() {
        releaseProtectedDrops();
        for (Binding binding : binder.all()) {
            PuppetBinder.takePause(binding);
        }
        double at = clock.body();
        int whole = (int) Math.floor(at + 1.0E-9D);
        for (int tick = passed + 1; tick <= whole; tick++) {
            for (Binding binding : binder.all()) {
                if (binding.body.isRemoved()) {
                    leftEarly(binding.body);
                    unbind(binding.body);
                } else {
                    place(binding, tick);
                    PuppetTick.pass(binding, tick, room.uuids());
                }
            }
            ActionMirror.step(this, tick);
            OpExecutor.run(this, tick);
            if (ended) {
                return;
            }
            ActionMirror.align(this, tick);
            releaseProtectedDrops();
            for (Binding binding : binder.all()) {
                if (binding.body.isRemoved()) {
                    unbind(binding.body);
                    continue;
                }
                // What an op of the record did to its motion is no push from outside.
                PuppetTick.write(binding, PuppetTick.motionAt(binding, tick));
                if (!binding.track.isOpen() && binding.track.lastTick() <= tick) {
                    release(binding);
                }
            }
            passed = tick;
        }
        if (at > whole) {
            for (Binding binding : binder.all()) {
                if (!binding.body.isRemoved()) {
                    place(binding, at);
                }
            }
        }
    }

    // A body that took the short cut past what stands on its track is seen to flash where it left.
    private void place(Binding binding, double tick) {
        Entity body = binding.body;
        Vec3 left = body.position();
        if (PuppetTick.place(level, binding, tick)) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(body, new EpitaphShortcutPayload(body.getId(), left.x, left.y, left.z));
        }
    }

    // The end of a track its body outlived: the end state, then what outsiders are owed.
    private void release(Binding binding) {
        unbind(binding.body);
        ReleaseState.apply(this, binding);
        FateRules.payDebt(binding);
    }

    private void releaseProtectedDrops() {
        for (Binding binding : binder.all()) {
            if (EpitaphProtectedItems.protectsDrop(binding.body)) {
                unwalked.add(binding.track.key());
                letGo(binding.body);
            }
        }
    }

    /** The only way out. Whatever the reason, nothing stays held: every body is let go where it is, as it is. */
    public void end(EpitaphEnd reason) {
        if (ended) {
            return;
        }
        ended = true;
        endedAs = reason;
        if (window != null) {
            // A window that never reached its pull-back keeps what was done in it.
            window.close();
            window = null;
        }
        for (Binding binding : binder.all()) {
            if (binding.walk != null) {
                binding.walk.end();
            }
            ActionMirror.letGo(this, binding);
            if (!binding.body.isRemoved()) {
                if (binding.body instanceof Mob mob) {
                    mob.getNavigation().stop();
                }
                PuppetBinder.givePause(binding);
                FateRules.payDebt(binding);
            }
        }
        binder.clear();
        foreseenDeaths.clear();
        untellAll();
        // While it still knows whom it was aimed at: not even the end of the mark reaches him. A vision of fate sets none.
        // A manga vision keeps it while it plays (EpitaphClipFates).
        if (fate == null && !markHandedOver) {
            user.removeData(KingCrimsonAddon.EPITAPH_FORESEEING);
        }
        for (SandboxRoom.Phantom phantom : room.all()) {
            PhantomFactory.release(phantom.entity);
        }
        bodies.clear();
        if (mode == EpitaphMode.MANGA_CLIP) {
            if (!clipDecided) {
                var clipReason = switch (reason) {
                    case TIME_ERASE -> EpitaphClipPayload.Reason.ERASED;
                    case FAULT -> EpitaphClipPayload.Reason.FAULT;
                    default -> EpitaphClipPayload.Reason.CANCELLED;
                };
                tellClip(EpitaphClipPayload.end(id, clipReason));
            }
        } else {
            tell(EpitaphSessionPayload.of(id, EpitaphSessionPayload.Kind.END));
        }
        fateViewers.clear();
        summarise(reason);
        EpitaphSessions.remove(this, reason);
    }

    // One line per prediction: what it was and what went wrong in it, loud only when something did.
    private void summarise(EpitaphEnd reason) {
        SandboxRoom.Counts counts = room.counts();
        int leaks = Math.max(0, EpitaphSandbox.leaks() - leaksAtStart);
        String line = summaryLine(reason, leaks);
        if (reason == EpitaphEnd.FAULT || record.failed() > 0 || counts.phantomFaults > 0 || counts.notCopied > 0
                || counts.notShown > 0 || stream.unwritten() > 0 || leaks > 0) {
            LOGGER.warn(line);
        } else {
            LOGGER.debug(line);
        }
    }

    /** The summary line of this prediction as it stands, the leaks given; a manga one ends with its decided clip. */
    public String summaryLine(EpitaphEnd reason, int leaks) {
        SandboxRoom.Counts counts = room.counts();
        String line = String.format(Locale.ROOT, "Epitaph[summary] %s end=%s mode=%s foresight=%d lived=%d carried=%d phantoms=%d "
                + "ops=%d skipped=%d failed=%d phantom-faults=%d not-copied=%d not-shown=%d unwritten=%d leaks=%d frames-sent=%d",
                fate != null ? "fate vision " + id + " of " + fate.players().size() + " players" : user.getScoreboardName(), reason, mode,
                clock.foresight(), room.tick(), passed, room.all().size(),
                record.opCount(), record.skipped(), record.failed(), counts.phantomFaults, counts.notCopied,
                counts.notShown + counts.dropped,
                stream.unwritten(), leaks, stream.sentThrough() + 1);
        return mode == EpitaphMode.MANGA_CLIP ? line + " " + clipSummary() : line;
    }

    /**
     * The decided clip of a manga vision, for the summary: clip=HIT, DODGE, DEATH or AFFLICTION at the room's tick of its
     * moment (or what else the one under the crosshair does, whose type is then told as target), the attacker's type, unseen
     * or not, its score, where the clip starts and how long it is, and how many events it was chosen from; clip=NOTHING when
     * none could be cut; clip=undecided when it ended before the decision.
     */
    public String clipSummary() {
        return clipSummary != null ? clipSummary : "clip=undecided";
    }

    private String describeClip(Decision decided) {
        if (decided.clip().equals(EpitaphClip.NONE)) {
            return "clip=NOTHING events=" + decided.events().size();
        }
        var chosen = EpitaphClipChooser.chosen(decided.events(), decided.clip());
        if (chosen == null) {
            return "clip=? at=" + decided.clip().peak() + " events=" + decided.events().size();
        }
        return String.format(Locale.ROOT, "clip=%s%s at=%d in=%d attacker=%s%s%s score=%d start=%d length=%d events=%d",
                chosen.kind(), chosen.fated() ? " fated" : "", chosen.hit(), chosen.hit() - decided.decidedAt(),
                typeOf(chosen.attacker()), chosen.unseen() ? " unseen" : "",
                chosen.victim() == user.getId() ? "" : " target=" + typeOf(new ActorKey(chosen.victim())), chosen.score(),
                decided.clip().start(), decided.clip().length(), decided.events().size());
    }

    private String typeOf(ActorKey key) {
        Entity entity = room.phantom(key.id());
        if (entity == null) {
            entity = bodies.get(key.id());
        }
        return entity == null ? "none" : String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }
}
