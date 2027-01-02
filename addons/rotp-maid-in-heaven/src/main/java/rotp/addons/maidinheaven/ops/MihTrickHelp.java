package rotp.addons.maidinheaven.ops;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import com.cheaptrick.addon.api.CheapTricks;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerHitAnswerService;
import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.whitesnake.ability.WhitesnakeRemoveStandDiscAbility;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Kind;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Outcome;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.init.ModParticles;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetAim;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * She rids her owner or herself of Cheap Trick by herself, with the first of her Stands that can: it comes out, she and it
 * turn to her owner, it makes its own move from where it stands, never from behind, and goes back. Nobody is struck, she
 * does not walk, and her fight switch may be off. There is one Cheap Trick on a server, so one maid helps at a time.
 * Server thread.
 */
public final class MihTrickHelp {
    public static final int LOOK_TICKS = 10;
    /** After a try that did not free the host. */
    public static final int RETRY_TICKS = 40;
    static final int WINDUP_TICKS = WhitesnakeDiscShows.DEFAULT_WINDUP_TICKS;
    /** How long the move of another Stand than Whitesnake goes on after it has freed the host. */
    private static final int MOVE_TICKS = 15;
    private static final float TURN_DEGREES = 30.0F;
    private static final int SPARKS = 24;
    private static final String CHEAP_TRICK = "cheaptrickaddon";
    private static final ResourceLocation DISABLER = ResourceLocation.parse("geraddon:disabler");

    /** Her Stands that can, the ones that end it for good first: what Crazy Diamond sends home comes hunting again. */
    enum Way {
        DISC(null, WhitesnakeDiscShows.ABILITY),
        REQUIEM(ResourceLocation.parse("geraddon:ger_stand"), "ger_disabler"),
        OVER_HEAVEN(ResourceLocation.parse("rotp_twoh:the_world_over_heaven"), "overwrite_touch"),
        CRAZY_DIAMOND(ResourceLocation.parse("jojo_ripples:crazy_diamond"), "heal");

        @Nullable private final ResourceLocation stand;
        private final String move;

        Way(@Nullable ResourceLocation stand, String move) {
            this.stand = stand;
            this.move = move;
        }

        // the moveset: StandPower.getAbility warns in the log of every Stand that has no such move
        boolean has(StandPower power) {
            return power.hasPower() && (stand == null || stand.equals(power.getPowerType().getId()))
                    && power.getMoveset().getAbility(move) != null;
        }
    }

    private record Help(Way way, Mob maid, StandPower power, StandEntity stand, boolean calledOut, LivingEntity host) {
        int slot() {
            return StandSlots.slotOf(power);
        }
    }

    @Nullable private static Help running;
    private static int nextTry;

    private MihTrickHelp() {}

    public static void register(IEventBus game) {
        if (!ModList.get().isLoaded(CHEAP_TRICK)) {
            return;
        }
        game.addListener(MihTrickHelp::onServerTick);
        // she looks after her owner, so what she sees of their back does not betray them; anybody else's look counts
        CheapTricks.noWitness(MaidInHeavenAddon.id("own_maid"), (observer, host) -> host instanceof ServerPlayer owner
                && observer instanceof Mob maid && TlmHooks.isMaid(maid) && MihMaids.isOwner(maid, owner) && canHelp(maid));
    }

    /** Whether one of her Stands could rid somebody of it, however busy she is and whatever keeps it in now. */
    private static boolean canHelp(Mob maid) {
        return StandSlots.powers(maid).stream().anyMatch(power -> Arrays.stream(Way.values()).anyMatch(way -> way.has(power)));
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        if (running != null) {
            face(running);
            return;
        }
        if (now % LOOK_TICKS != 0 || now < nextTry) {
            return;
        }
        LivingEntity host = CheapTricks.host(server);
        if (host != null && !tryHelp(host)) {
            nextTry = now + LOOK_TICKS;
        }
    }

    private static boolean tryHelp(LivingEntity host) {
        List<Mob> maids = maidsOf(host);
        for (Way way : Way.values()) {
            for (Mob maid : maids) {
                for (StandPower power : StandSlots.powers(maid)) {
                    if (way.has(power) && MobStandAI.maySummon(maid, power)) {
                        return start(way, maid, power, host);
                    }
                }
            }
        }
        return false;
    }

    /** Whoever may help this host now, the nearest first: the host herself when she is a maid, else the maids of a player. */
    private static List<Mob> maidsOf(LivingEntity host) {
        if (host instanceof ServerPlayer owner) {
            double reach = WhitesnakeRemoveStandDiscAbility.TARGET_RANGE;
            return owner.serverLevel().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(reach),
                            maid -> TlmHooks.isMaid(maid) && MihMaids.isOwner(maid, owner) && isFree(maid)
                                    && WhitesnakeDiscShows.inRange(maid, owner))
                    .stream().sorted(Comparator.comparingDouble(owner::distanceToSqr)).toList();
        }
        return host instanceof Mob maid && TlmHooks.isMaid(maid) && isFree(maid) ? List.of(maid) : List.of();
    }

    private static boolean isFree(Mob maid) {
        return maid.isAlive() && !isHeldByTime(maid) && !MihOperations.isBusy(maid) && !MihDiscStands.isPageOpen(maid)
                && StandSlots.powers(maid).stream()
                        .noneMatch(power -> WhitesnakeDiscShows.isPlaying(power.getSummonedStandEntity()));
    }

    private static boolean isHeldByTime(LivingEntity being) {
        return TimeStopState.shouldFreezeOnServer(being) || EntityTimeRates.isPersonallyFrozen(being);
    }

    private static boolean start(Way way, Mob maid, StandPower power, LivingEntity host) {
        int slot = StandSlots.slotOf(power);
        boolean calledOut = !power.isSummoned();
        if (calledOut && !StandSlots.summon(maid, slot)) {
            return false;
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null) {
            return false;
        }
        Help help = new Help(way, maid, power, stand, calledOut, host);
        running = help;
        MihOperations.setBusy(maid, true);
        MihShowHold.begin(maid, stand, calledOut);
        if (way == Way.DISC) {
            if (!StandSlots.inSlot(maid, slot, () -> WhitesnakeDiscShows.play(stand, host, Kind.TAKE, WINDUP_TICKS,
                    outcome -> finish(help, outcome == Outcome.PERFORMED)))) {
                finish(help, false);
            }
            return true;
        }
        MihScheduler.later(WINDUP_TICKS, () -> perform(help));
        return true;
    }

    private static void face(Help help) {
        if (help.host() != help.maid()) {
            help.maid().getLookControl().setLookAt(help.host(), TURN_DEGREES, TURN_DEGREES);
        }
    }

    private static void perform(Help help) {
        if (help.maid().isAlive() && isHeldByTime(help.maid())) {
            MihScheduler.later(1, () -> perform(help));
            return;
        }
        if (canFree(help)) {
            gesture(help);
            // her Crazy Diamond's healing sends it home by itself, with its own blows and sparks
            if (help.way() != Way.CRAZY_DIAMOND || help.host() == help.maid()) {
                free(help);
            }
            show(help);
        }
        MihScheduler.later(MOVE_TICKS, () -> finish(help, help.way() == Way.CRAZY_DIAMOND));
    }

    /** By what one knows at once which Stand it was. The erasure of The World Over Heaven brings its own. */
    private static void show(Help help) {
        if (help.way() == Way.REQUIEM) {
            Requiem.show(help.stand(), help.host());
        }
        else if (help.way() == Way.CRAZY_DIAMOND && help.host().level() instanceof ServerLevel level) {
            LivingEntity host = help.host();
            level.sendParticles(ModParticles.CD_RESTORATION.get(), host.getX(), host.getY(0.5D), host.getZ(), SPARKS,
                    host.getBbWidth() * 0.5D, host.getBbHeight() * 0.3D, host.getBbWidth() * 0.5D, 0.0D);
        }
    }

    /** Linked only while Gold Experience Requiem is there. */
    private static final class Requiem {
        static void show(StandEntity stand, LivingEntity host) {
            StandUtil.playStandEntitySound(stand, GoldExperienceRequiemAddon.GER_DISABLER_SOUND, 1.0F, 1.0F);
            GerHitAnswerService.showOn(host);
        }
    }

    /**
     * The Stand's own move, turned to the host: for a creature neither Requiem's Disabler nor The World Over Heaven's touch
     * does anything of itself, and Crazy Diamond's healing heals.
     */
    private static void gesture(Help help) {
        StandSlots.inSlot(help.maid(), help.slot(), () -> {
            EntityActionType move = (EntityActionType) help.power().getAbility(help.way().move);
            // her own Crazy Diamond cannot heal her: it turns to nobody then
            ActionTarget target = help.host() == help.maid() ? ActionTarget.EMPTY : new ActionTarget(help.host());
            ActionTargetAim aim = LivingComponentAction.getComponent(help.maid()).entityAim;
            aim.setTarget(target);
            EntityActionInstance action = move.createActionObj();
            move.initActionFromConfig(action, help.maid().level(), help.maid(), help.stand());
            action.standRotationTarget = target.copy();
            action.setStartingPhase();
            LivingComponentAction.getComponent(help.stand(), PowerClass.STAND)
                    .setAction(action, help.maid(), SyncType.TRACKING_AND_SELF);
            aim.setTarget(ActionTarget.EMPTY);
            return null;
        });
    }

    private static void finish(Help help, boolean performed) {
        Mob maid = help.maid();
        try {
            if (performed && canFree(help)) {
                free(help);
            }
        }
        finally {
            running = null;
            if (CheapTricks.isCarriedBy(help.host())) {
                nextTry = maid.getServer().getTickCount() + RETRY_TICKS;
            }
            stopHealing(help);
            MihOperations.setBusy(maid, false);
            MihShowHold.end(maid, help.stand());
            if (help.calledOut()) {
                MihScheduler.later(MihOperations.PUT_AWAY_TICKS, () -> {
                    if (help.power().getSummonedStandEntity() == help.stand()) {
                        MihOperations.putAway(maid, help.slot());
                    }
                });
            }
        }
    }

    private static void stopHealing(Help help) {
        EntityActionInstance action = help.way() == Way.CRAZY_DIAMOND
                ? LivingComponentAction.getCurEntityAction(help.stand(), PowerClass.STAND) : null;
        if (action != null && action.ability == help.power().getAbility(help.way().move)) {
            action.onButtonStopHold();
            action.syncPhaseChanges();
        }
    }

    /** What the start asked, once more at the moment it takes effect. */
    private static boolean canFree(Help help) {
        Mob maid = help.maid();
        LivingEntity host = help.host();
        return maid.isAlive() && !maid.isRemoved() && host.isAlive() && !host.isRemoved() && host.level() == maid.level()
                && CheapTricks.isCarriedBy(host)
                && (host == maid || host instanceof ServerPlayer owner && MihMaids.isOwner(maid, owner))
                && help.power().getSummonedStandEntity() == help.stand() && help.stand().isAlive()
                && StandSlots.inSlot(maid, help.slot(), () -> WhitesnakeDiscShows.inRange(maid, host));
    }

    private static void free(Help help) {
        Mob maid = help.maid();
        LivingEntity host = help.host();
        switch (help.way()) {
            case DISC -> {
                ItemStack disc = CheapTricks.takeDisc(host);
                if (!disc.isEmpty()) {
                    keep(maid, disc);
                }
            }
            case REQUIEM -> StandNullificationEvent.postStandHarm(maid, host, DISABLER);
            case OVER_HEAVEN -> CheapTricks.eraseForGood(maid.getServer(), maid);
            case CRAZY_DIAMOND -> CheapTricks.sendHome(host);
        }
    }

    /** To her owner while they are in reach and have room, else into her backpack, which has no limit. */
    private static void keep(Mob maid, ItemStack disc) {
        ServerPlayer owner = MihMaids.onlineOwner(maid);
        if (owner != null && owner.isAlive() && WhitesnakeDiscShows.inRange(maid, owner)
                && owner.getInventory().getFreeSlot() >= 0) {
            MihOperations.handOver(owner, disc);
        }
        else {
            DiscBackpack.add(maid, disc, null);
        }
    }

    /** Forgets the in-memory state (server stop). */
    public static void reset() {
        running = null;
        nextTry = 0;
    }
}
