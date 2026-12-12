package rotp.addons.maidinheaven.ops;

import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.backpack.DiscBackpack.Entry;
import rotp.addons.maidinheaven.compat.tlm.MihMaidFight;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.monologue.MihMonologue;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Kind;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Outcome;
import rotp.addons.whitesnake.disc.StandDiscAuthorityData;
import rotp.addons.whitesnake.standdisc.StandDiscService;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The owner's actions on his maid's disc backpack and Stands, on the server thread. Every Whitesnake operation is shown
 * by her own summoned Stand with Whitesnake's action (WhitesnakeDiscShows); the data moves through the core's
 * transitions with plain discs at the show's perform tick, after every check is made again. A refused action changes
 * nothing and reports the reason through the menu or on the player's action bar.
 */
public final class MihOperations {
    /** Her Stand MiH summoned for a show goes this long after the show's perform. */
    static final int PUT_AWAY_TICKS = 10;
    private static final Set<UUID> BUSY = new HashSet<>();
    private static final int CLICK_GUARD_TICKS = 10;
    private static final java.util.Map<UUID, Long> LAST_CLICK = new java.util.HashMap<>();

    public enum Refusal {
        NOT_OWNER, BUSY, NO_STAND, LOAN, NOT_WHITESNAKE, NOT_JOB, EXTRACT_FIRST, MISSING,
        BOUND_OTHER, DISABLED, HELD, MAID_NO_STAND, CANCELLED, TOO_FAR, VETOED, FAILED, GIFT_BOUND;

        private static final Refusal[] VALUES = values();

        public int menuCode() {
            return ordinal() + 1;
        }

        public Component message() {
            return refusalMessage(name().toLowerCase(Locale.ROOT));
        }

        @Nullable
        public static Component menuMessage(int code) {
            return code > 0 && code <= VALUES.length ? VALUES[code - 1].message() : null;
        }
    }

    private MihOperations() {}

    public static boolean isBusy(Mob maid) {
        return BUSY.contains(maid.getUUID());
    }

    // ---- extract (抽碟) ----

    /** The owner's current Stand goes onto a disc at the end of her backpack, through her Whitesnake. */
    public static boolean extract(ServerPlayer owner, Mob maid) {
        return extract(owner, maid, actionBar(owner));
    }

    public static boolean extract(ServerPlayer owner, Mob maid, Consumer<Refusal> report) {
        if (!checkOwnerAndIdle(owner, maid, report)) {
            return false;
        }
        StandPower ownerPower = StandPower.get(owner);
        Optional<StandInstance> stand = ownerPower != null ? ownerPower.getStandInstance() : Optional.empty();
        if (stand.isEmpty()) {
            return refuse(report, Refusal.NO_STAND);
        }
        if (ownerPower.temporaryLoanId() != null) {
            return refuse(report, Refusal.LOAN);
        }
        if (!MihMaids.hasJobStand(maid)) {
            return refuse(report, Refusal.NOT_WHITESNAKE);
        }
        ResourceLocation standId = stand.get().getStandId();
        return perform(maid, owner, Kind.TAKE, () -> extractNow(owner, maid, standId, report), report);
    }

    private static void extractNow(ServerPlayer owner, Mob maid, ResourceLocation expected, Consumer<Refusal> report) {
        if (!stillOwned(owner, maid)) {
            report.accept(Refusal.NOT_OWNER);
            return;
        }
        StandPower ownerPower = StandPower.get(owner);
        if (ownerPower == null || ownerPower.getStandInstance().map(StandInstance::getStandId)
                .filter(expected::equals).isEmpty()) {
            report.accept(Refusal.NO_STAND);
            return;
        }
        StandPowerTransitions.Result result = StandPowerTransitions.extract(ownerPower, expected, context("extract", owner));
        if (!result.applied() || result.previous().isEmpty()) {
            report.accept(reason(result.status()));
            return;
        }
        StandInstance previous = result.previous().get();
        ItemStack disc = StandDiscItem.withStand(previous);
        // as the core's own disc swap: a player's Stand moved onto a disc stays counted as taken
        StandDiscItem.markPutOut(owner, disc);
        DiscBackpack.add(maid, disc, owner.getUUID());
        tell(owner, "done.extract", standName(previous));
        MihMonologue.trigger(owner, maid);
        MihDiscStands.requestTakeUp(maid, owner);
    }

    // ---- swap (換碟) ----

    /** The job and her current Stand must both allow use of a stored disc. */
    @Nullable
    public static Refusal useRefusal(Mob maid) {
        ResourceLocation stand = MihMaids.standIdOf(maid);
        if (stand == null) {
            return Refusal.MAID_NO_STAND;
        }
        if (!MihConfig.isJobStand(stand)) {
            return Refusal.NOT_WHITESNAKE;
        }
        return TlmHooks.ready("maid-task") && MihTask.isMihJob(maid) ? null : Refusal.NOT_JOB;
    }

    /** The disc at this backpack index goes into the owner, who must have no Stand ("Extract first" otherwise). */
    public static boolean swapIn(ServerPlayer owner, Mob maid, int index) {
        Consumer<Refusal> report = actionBar(owner);
        if (!checkOwnerAndIdle(owner, maid, report)) {
            return false;
        }
        Optional<Entry> entry = DiscBackpack.get(maid, index);
        if (entry.isPresent() && MihVessel.blocksMove(owner, maid, entry.get())) {
            return false;
        }
        Refusal problem = useRefusal(maid);
        if (problem != null) {
            return refuse(report, problem);
        }
        if (MihMaids.hasStand(owner)) {
            return refuse(report, Refusal.EXTRACT_FIRST);
        }
        if (entry.isEmpty()) {
            return refuse(report, Refusal.MISSING);
        }
        problem = swapProblem(owner, entry.get().disc());
        if (problem != null) {
            return refuse(report, problem);
        }
        UUID entryId = entry.get().id();
        return perform(maid, owner, Kind.GIVE, () -> swapNow(owner, maid, entryId, report), report);
    }

    private static void swapNow(ServerPlayer owner, Mob maid, UUID entryId, Consumer<Refusal> report) {
        if (!stillOwned(owner, maid)) {
            report.accept(Refusal.NOT_OWNER);
            return;
        }
        Optional<Entry> entry = DiscBackpack.find(maid, entryId);
        if (entry.isPresent() && MihVessel.blocksMove(owner, maid, entry.get())) {
            return;
        }
        Refusal problem = useRefusal(maid);
        if (problem != null) {
            report.accept(problem);
            return;
        }
        if (MihMaids.hasStand(owner)) {
            report.accept(Refusal.EXTRACT_FIRST);
            return;
        }
        if (entry.isEmpty()) {
            report.accept(Refusal.MISSING);
            return;
        }
        ItemStack disc = entry.get().disc();
        problem = swapProblem(owner, disc);
        if (problem != null) {
            report.accept(problem);
            return;
        }
        StandInstance stand = DiscBackpack.standOf(disc);
        if (StandDiscService.isAuthoritative(disc)) {
            // Whitesnake's own bound disc of his: its own restore brings his progression snapshot back
            StandDiscService.Result restored = StandDiscService.restore(disc, owner);
            if (!restored.applied()) {
                report.accept(Refusal.VETOED);
                return;
            }
        }
        else {
            PowerClass.STAND.attachPower(owner);
            StandPower power = PowerClass.STAND.get(owner);
            if (power == null) {
                report.accept(Refusal.FAILED);
                return;
            }
            StandPowerTransitions.Result result = StandPowerTransitions.insert(power, stand, context("swap", owner));
            if (!result.applied()) {
                report.accept(reason(result.status()));
                return;
            }
            StandDiscItem.takePutOut(owner, disc);
        }
        DiscBackpack.remove(maid, entryId);
        tell(owner, "done.swap", standName(stand));
    }

    @Nullable
    private static Refusal swapProblem(ServerPlayer owner, ItemStack disc) {
        StandInstance stand = DiscBackpack.standOf(disc);
        if (stand == null || !stand.standExists()) {
            return Refusal.MISSING;
        }
        Optional<StandDiscAuthorityData> bound = StandDiscAuthorityData.get(disc);
        if (bound.isPresent() && !bound.get().ownerId().equals(owner.getUUID())) {
            return Refusal.BOUND_OTHER;
        }
        if (StandUtil.isStandBanned(stand.getStandType(), false)) {
            return Refusal.DISABLED;
        }
        if (!StandUniquenessApi.canPlayerGain(owner, stand.getStandId())) {
            return Refusal.HELD;
        }
        return null;
    }

    // ---- data-only actions ----

    public static boolean canPrioritizeDisc(Mob maid, int index, UUID id, ItemStack disc, @Nullable UUID backing) {
        if (index <= 0 || id.equals(backing)) {
            return false;
        }
        if (backing == null) {
            return true;
        }
        // Keep the same backing disc as the first usable Ticket within the vessel's scan.
        StandInstance stand = DiscBackpack.standOf(disc);
        if (stand != null && MihVessel.isTicket(stand) && !StandDiscService.isAuthoritative(disc)) {
            return false;
        }
        return index < MihDiscStands.FRONT_SCAN || DiscBackpack.get(maid, MihDiscStands.FRONT_SCAN - 1)
                .filter(entry -> entry.id().equals(backing)).isEmpty();
    }

    public static boolean prioritizeDisc(ServerPlayer owner, Mob maid, int index) {
        if (!stillOwned(owner, maid)) {
            return refuse(owner, "not_owner");
        }
        Optional<Entry> entry = DiscBackpack.get(maid, index);
        if (entry.isEmpty() || index == 0) {
            return false;
        }
        Entry disc = entry.get();
        if (!canPrioritizeDisc(maid, index, disc.id(), disc.disc(), MihVessel.backingDisc(maid))) {
            return refuse(owner, "vessel_disc");
        }
        return DiscBackpack.moveToFront(maid, index);
    }

    /** The disc at this index goes to the owner's inventory, or to his feet when it is full. */
    public static boolean takeOut(ServerPlayer owner, Mob maid, int index) {
        if (!checkOwnerAndIdle(owner, maid, actionBar(owner))) {
            return false;
        }
        Optional<Entry> entry = DiscBackpack.get(maid, index);
        if (entry.isEmpty()) {
            return refuse(owner, "missing");
        }
        if (MihVessel.blocksMove(owner, maid, entry.get())) {
            return false;
        }
        DiscBackpack.remove(maid, entry.get().id());
        ItemStack disc = entry.get().disc().copy();
        if (!owner.getInventory().add(disc) || !disc.isEmpty()) {
            owner.drop(disc, false);
        }
        return true;
    }

    /** One Stand disc from {@code stack} into her backpack; anything else stays where it is. */
    public static boolean deposit(Player player, Mob maid, ItemStack stack) {
        if (!MihMaids.isOwner(maid, player) || !DiscBackpack.isStandDisc(stack)) {
            return false;
        }
        DiscBackpack.add(maid, stack.split(1), null);
        return true;
    }

    public static boolean toggleFight(ServerPlayer owner, Mob maid) {
        if (!MaidInHeavenAddon.isMwpLoaded()
                || (MaidInHeavenAddon.isActive() && !TlmHooks.ready("maid-combat-target"))) {
            return false;
        }
        if (!MihMaids.isOwner(maid, owner)) {
            return refuse(owner, "not_owner");
        }
        boolean fight = !DiscBackpack.fight(maid);
        DiscBackpack.setFight(maid, fight);
        MihMaidFight.updateUse(maid);
        if (!fight) {
            MihCombatTake.cancel(maid);
        }
        return true;
    }

    // ---- return Whitesnake ----

    /** Her own Stand goes onto a disc into the owner's inventory, through her Whitesnake facing herself. */
    public static boolean returnStand(ServerPlayer owner, Mob maid) {
        return returnStand(owner, maid, actionBar(owner));
    }

    public static boolean returnStand(ServerPlayer owner, Mob maid, Consumer<Refusal> report) {
        if (!checkOwnerAndIdle(owner, maid, report)) {
            return false;
        }
        ResourceLocation standId = MihMaids.standIdOf(maid);
        if (standId == null) {
            return refuse(report, Refusal.MAID_NO_STAND);
        }
        return perform(maid, maid, Kind.TAKE, () -> returnNow(owner, maid, standId, report), report);
    }

    private static void returnNow(ServerPlayer owner, Mob maid, ResourceLocation expected, Consumer<Refusal> report) {
        if (!stillOwned(owner, maid)) {
            report.accept(Refusal.NOT_OWNER);
            return;
        }
        StandPower power = StandPower.get(maid);
        if (power == null) {
            report.accept(Refusal.MAID_NO_STAND);
            return;
        }
        StandPowerTransitions.Result result = StandPowerTransitions.extract(power, expected, context("return", owner));
        if (!result.applied() || result.previous().isEmpty()) {
            report.accept(reason(result.status()));
            return;
        }
        ItemStack disc = StandDiscItem.withStand(result.previous().get());
        if (!owner.getInventory().add(disc) || !disc.isEmpty()) {
            owner.drop(disc, false);
        }
        tell(owner, "done.return", standName(result.previous().get()));
        MihDiscStands.requestTakeUp(maid, owner);
    }

    // ---- the owner's gift (sneak + disc) ----

    /**
     * The Stand his disc would give his maid as a gift, or null: the gift is on, he owns her, she has no Stand, and the
     * disc is a plain (not Whitesnake-bound) disc of a job Stand that is not banned. Both sides ask it (the click).
     */
    @Nullable
    public static StandInstance giftable(Player owner, Mob maid, ItemStack disc) {
        return StandDiscService.isAuthoritative(disc) ? null : giftCandidate(owner, maid, disc);
    }

    public static boolean isGiftAttempt(Player owner, Mob maid, ItemStack disc) {
        return giftCandidate(owner, maid, disc) != null;
    }

    @Nullable
    private static StandInstance giftCandidate(Player owner, Mob maid, ItemStack disc) {
        if (!MihConfig.ownerGift() || !MihMaids.isOwner(maid, owner) || !maid.isAlive()
                || !DiscBackpack.isStandDisc(disc) || MihMaids.hasStand(maid)) {
            return null;
        }
        StandInstance stand = DiscBackpack.standOf(disc);
        if (stand == null || !stand.standExists() || !MihConfig.isJobStand(stand.getStandId())
                || StandUtil.isStandBanned(stand.getStandType(), false)) {
            return null;
        }
        return stand;
    }

    /** A Stand disc of a job Stand into his own Stand-less maid. True when the disc was taken. */
    public static boolean gift(ServerPlayer owner, Mob maid, ItemStack disc) {
        StandInstance stand = giftCandidate(owner, maid, disc);
        if (stand == null) {
            return false;
        }
        Consumer<Refusal> report = actionBar(owner);
        if (StandDiscService.isAuthoritative(disc)) {
            return refuse(report, Refusal.GIFT_BOUND);
        }
        StandPower power = PowerClass.STAND.attachGet(maid);
        StandPowerTransitions.Result result = StandPowerTransitions.insert(power, stand, context("owner_gift", owner));
        if (!result.applied()) {
            return refuse(report, reason(result.status()));
        }
        // a mob holder keeps the Stand counted as taken, as the core does
        StandDiscItem.takePutOut(maid, disc);
        if (!owner.getAbilities().instabuild) {
            disc.shrink(1);
        }
        tell(owner, "done.gift", standName(stand));
        return true;
    }

    // ---- the show ----

    /**
     * Summons her Stand if it is away, plays Whitesnake's disc action toward {@code target} and runs {@code move} at its
     * perform tick. A Stand of the job's family without Whitesnake's disc action (C-Moon, Made in Heaven) moves the data
     * at once, without a show.
     */
    private static boolean perform(Mob maid, LivingEntity target, Kind kind, Runnable move, Consumer<Refusal> report) {
        StandPower power = StandPower.get(maid);
        if (power == null || !power.hasPower()) {
            return refuse(report, Refusal.MAID_NO_STAND);
        }
        StandEntity stand = power.getSummonedStandEntity();
        boolean summoned = false;
        // a Stand she may not summon now (an unconscious Love Train vessel's) stays away: the move goes without a show
        if (stand == null && MobStandAI.maySummon(maid, power)
                && power.getPowerType() instanceof EntityStandType type && type.summon(maid, power)) {
            summoned = true;
            stand = power.getSummonedStandEntity();
        }
        if (stand != null && WhitesnakeDiscShows.isPlaying(stand)) {
            return refuse(report, Refusal.BUSY);
        }
        if (stand != null && WhitesnakeDiscShows.canPlay(stand)) {
            UUID maidId = maid.getUUID();
            boolean putAway = summoned;
            BUSY.add(maidId);
            boolean started = WhitesnakeDiscShows.play(stand, target, kind, WhitesnakeDiscShows.DEFAULT_WINDUP_TICKS,
                    outcome -> {
                        BUSY.remove(maidId);
                        if (outcome == Outcome.PERFORMED) {
                            move.run();
                        }
                        else {
                            report.accept(Refusal.CANCELLED);
                        }
                        if (putAway) {
                            MihScheduler.later(PUT_AWAY_TICKS, () -> putAway(maid));
                        }
                    });
            if (started) {
                return true;
            }
            BUSY.remove(maidId);
            if (summoned) {
                putAway(maid);
            }
            return refuse(report, Refusal.TOO_FAR);
        }
        move.run();
        if (summoned) {
            putAway(maid);
        }
        return true;
    }

    /** Puts away her Stand MiH summoned for a show; while another show of hers plays it waits for that one. */
    static void putAway(Mob maid) {
        StandPower power = StandPower.get(maid);
        if (!maid.isAlive() || power == null || !power.isSummoned()
                || !(power.getPowerType() instanceof EntityStandType type)) {
            return;
        }
        if (WhitesnakeDiscShows.isPlaying(power.getSummonedStandEntity())) {
            MihScheduler.later(PUT_AWAY_TICKS, () -> putAway(maid));
            return;
        }
        type.unsummon(maid, power);
    }

    // ---- checks and messages ----

    private static boolean checkOwnerAndIdle(ServerPlayer owner, Mob maid, Consumer<Refusal> report) {
        if (!MihMaids.isOwner(maid, owner) || !maid.isAlive()) {
            return refuse(report, Refusal.NOT_OWNER);
        }
        if (BUSY.contains(maid.getUUID())) {
            return refuse(report, Refusal.BUSY);
        }
        long now = maid.level().getGameTime();
        Long last = LAST_CLICK.get(maid.getUUID());
        if (last != null && now - last >= 0 && now - last < CLICK_GUARD_TICKS) {
            return refuse(report, Refusal.BUSY);
        }
        LAST_CLICK.put(maid.getUUID(), now);
        return true;
    }

    private static boolean stillOwned(ServerPlayer owner, Mob maid) {
        return maid.isAlive() && !owner.isRemoved() && MihMaids.isOwner(maid, owner) && owner.level() == maid.level();
    }

    private static TransitionContext context(String action, LivingEntity actor) {
        return new TransitionContext(MaidInHeavenAddon.id(action), actor);
    }

    private static Refusal reason(StandPowerTransitions.Status status) {
        return switch (status) {
            case NO_STAND -> Refusal.NO_STAND;
            case STAND_ALREADY_PRESENT -> Refusal.EXTRACT_FIRST;
            case VETOED, PREFLIGHT_FAILED -> Refusal.VETOED;
            default -> Refusal.FAILED;
        };
    }

    private static Component standName(@Nullable StandInstance stand) {
        Component name = stand != null ? stand.getStandName(false) : null;
        return name != null ? name : Component.literal("?");
    }

    static boolean refuse(Player player, String key) {
        player.displayClientMessage(refusalMessage(key), true);
        return false;
    }

    private static Component refusalMessage(String key) {
        return Component.translatable(MaidInHeavenAddon.MOD_ID + ".refuse." + key);
    }

    private static Consumer<Refusal> actionBar(Player player) {
        return reason -> player.displayClientMessage(reason.message(), true);
    }

    private static boolean refuse(Consumer<Refusal> report, Refusal refusal) {
        report.accept(refusal);
        return false;
    }

    private static void tell(Player player, String key, Component argument) {
        player.displayClientMessage(Component.translatable(MaidInHeavenAddon.MOD_ID + "." + key, argument), true);
    }

    /** Forgets the in-memory guards (server stop). */
    public static void reset() {
        BUSY.clear();
        LAST_CLICK.clear();
    }

    /** For tests: lets a new click through at once. */
    public static void clearClickGuard(Mob maid) {
        LAST_CLICK.remove(maid.getUUID());
    }
}
