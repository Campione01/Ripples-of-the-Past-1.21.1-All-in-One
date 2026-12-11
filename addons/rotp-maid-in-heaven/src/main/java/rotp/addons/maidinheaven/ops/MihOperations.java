package rotp.addons.maidinheaven.ops;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.backpack.DiscBackpack.Entry;
import rotp.addons.maidinheaven.compat.tlm.MihMaidFight;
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
 * nothing and tells the player why on his action bar.
 */
public final class MihOperations {
    /** Her Stand MiH summoned for a show goes this long after the show's perform. */
    static final int PUT_AWAY_TICKS = 10;
    private static final Set<UUID> BUSY = new HashSet<>();
    private static final int CLICK_GUARD_TICKS = 10;
    private static final java.util.Map<UUID, Long> LAST_CLICK = new java.util.HashMap<>();

    private MihOperations() {}

    public static boolean isBusy(Mob maid) {
        return BUSY.contains(maid.getUUID());
    }

    // ---- extract (抽碟) ----

    /** The owner's current Stand goes onto a disc at the end of her backpack, through her Whitesnake. */
    public static boolean extract(ServerPlayer owner, Mob maid) {
        if (!checkOwnerAndIdle(owner, maid)) {
            return false;
        }
        StandPower ownerPower = StandPower.get(owner);
        Optional<StandInstance> stand = ownerPower != null ? ownerPower.getStandInstance() : Optional.empty();
        if (stand.isEmpty()) {
            return refuse(owner, "no_stand");
        }
        if (ownerPower.temporaryLoanId() != null) {
            return refuse(owner, "loan");
        }
        if (!MihMaids.hasJobStand(maid)) {
            return refuse(owner, "not_whitesnake");
        }
        ResourceLocation standId = stand.get().getStandId();
        return perform(owner, maid, owner, Kind.TAKE, () -> extractNow(owner, maid, standId));
    }

    static void extractNow(ServerPlayer owner, Mob maid, ResourceLocation expected) {
        if (!stillOwned(owner, maid)) {
            refuse(owner, "not_owner");
            return;
        }
        StandPower ownerPower = StandPower.get(owner);
        if (ownerPower == null || ownerPower.getStandInstance().map(StandInstance::getStandId)
                .filter(expected::equals).isEmpty()) {
            refuse(owner, "no_stand");
            return;
        }
        StandPowerTransitions.Result result = StandPowerTransitions.extract(ownerPower, expected, context("extract", owner));
        if (!result.applied() || result.previous().isEmpty()) {
            refuse(owner, reason(result.status()));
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

    /** The disc at this backpack index goes into the owner, who must have no Stand ("Extract first" otherwise). */
    public static boolean swapIn(ServerPlayer owner, Mob maid, int index) {
        if (!checkOwnerAndIdle(owner, maid)) {
            return false;
        }
        Optional<Entry> entry = DiscBackpack.get(maid, index);
        if (entry.isPresent() && MihVessel.blocksMove(owner, maid, entry.get())) {
            return false;
        }
        if (MihMaids.hasStand(owner)) {
            return refuse(owner, "extract_first");
        }
        if (entry.isEmpty()) {
            return refuse(owner, "missing");
        }
        String problem = swapProblem(owner, entry.get().disc());
        if (problem != null) {
            return refuse(owner, problem);
        }
        UUID entryId = entry.get().id();
        return perform(owner, maid, owner, Kind.GIVE, () -> swapNow(owner, maid, entryId));
    }

    static void swapNow(ServerPlayer owner, Mob maid, UUID entryId) {
        if (!stillOwned(owner, maid)) {
            refuse(owner, "not_owner");
            return;
        }
        Optional<Entry> entry = DiscBackpack.find(maid, entryId);
        if (entry.isPresent() && MihVessel.blocksMove(owner, maid, entry.get())) {
            return;
        }
        if (MihMaids.hasStand(owner)) {
            refuse(owner, "extract_first");
            return;
        }
        if (entry.isEmpty()) {
            refuse(owner, "missing");
            return;
        }
        ItemStack disc = entry.get().disc();
        String problem = swapProblem(owner, disc);
        if (problem != null) {
            refuse(owner, problem);
            return;
        }
        StandInstance stand = DiscBackpack.standOf(disc);
        if (StandDiscService.isAuthoritative(disc)) {
            // Whitesnake's own bound disc of his: its own restore brings his progression snapshot back
            StandDiscService.Result restored = StandDiscService.restore(disc, owner);
            if (!restored.applied()) {
                refuse(owner, "vetoed");
                return;
            }
        }
        else {
            PowerClass.STAND.attachPower(owner);
            StandPower power = PowerClass.STAND.get(owner);
            if (power == null) {
                refuse(owner, "failed");
                return;
            }
            StandPowerTransitions.Result result = StandPowerTransitions.insert(power, stand, context("swap", owner));
            if (!result.applied()) {
                refuse(owner, reason(result.status()));
                return;
            }
            StandDiscItem.takePutOut(owner, disc);
        }
        DiscBackpack.remove(maid, entryId);
        tell(owner, "done.swap", standName(stand));
    }

    @Nullable
    private static String swapProblem(ServerPlayer owner, ItemStack disc) {
        StandInstance stand = DiscBackpack.standOf(disc);
        if (stand == null || !stand.standExists()) {
            return "missing";
        }
        Optional<StandDiscAuthorityData> bound = StandDiscAuthorityData.get(disc);
        if (bound.isPresent() && !bound.get().ownerId().equals(owner.getUUID())) {
            return "bound_other";
        }
        if (StandUtil.isStandBanned(stand.getStandType(), false)) {
            return "disabled";
        }
        if (!StandUniquenessApi.canPlayerGain(owner, stand.getStandId())) {
            return "held";
        }
        return null;
    }

    // ---- data-only actions ----

    /** The disc at this index goes to the owner's inventory, or to his feet when it is full. */
    public static boolean takeOut(ServerPlayer owner, Mob maid, int index) {
        if (!checkOwnerAndIdle(owner, maid)) {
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
        if (MaidInHeavenAddon.isActive() && !TlmHooks.ready("maid-combat-target")) {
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
        if (!checkOwnerAndIdle(owner, maid)) {
            return false;
        }
        ResourceLocation standId = MihMaids.standIdOf(maid);
        if (standId == null) {
            return refuse(owner, "maid_no_stand");
        }
        return perform(owner, maid, maid, Kind.TAKE, () -> returnNow(owner, maid, standId));
    }

    static void returnNow(ServerPlayer owner, Mob maid, ResourceLocation expected) {
        if (!stillOwned(owner, maid)) {
            refuse(owner, "not_owner");
            return;
        }
        StandPower power = StandPower.get(maid);
        if (power == null) {
            refuse(owner, "maid_no_stand");
            return;
        }
        StandPowerTransitions.Result result = StandPowerTransitions.extract(power, expected, context("return", owner));
        if (!result.applied() || result.previous().isEmpty()) {
            refuse(owner, reason(result.status()));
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
        if (!MihConfig.ownerGift() || !MihMaids.isOwner(maid, owner) || !maid.isAlive()
                || !DiscBackpack.isStandDisc(disc) || MihMaids.hasStand(maid)) {
            return null;
        }
        StandInstance stand = DiscBackpack.standOf(disc);
        if (stand == null || !stand.standExists() || !MihConfig.isJobStand(stand.getStandId())
                || StandDiscService.isAuthoritative(disc) || StandUtil.isStandBanned(stand.getStandType(), false)) {
            return null;
        }
        return stand;
    }

    /** A Stand disc of a job Stand into his own Stand-less maid. True when the disc was taken. */
    public static boolean gift(ServerPlayer owner, Mob maid, ItemStack disc) {
        StandInstance stand = giftable(owner, maid, disc);
        if (stand == null) {
            return false;
        }
        StandPower power = PowerClass.STAND.attachGet(maid);
        StandPowerTransitions.Result result = StandPowerTransitions.insert(power, stand, context("owner_gift", owner));
        if (!result.applied()) {
            refuse(owner, reason(result.status()));
            return false;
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
    private static boolean perform(ServerPlayer owner, Mob maid, LivingEntity target, Kind kind, Runnable move) {
        StandPower power = StandPower.get(maid);
        if (power == null || !power.hasPower()) {
            return refuse(owner, "maid_no_stand");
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
            return refuse(owner, "busy");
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
                            refuse(owner, "cancelled");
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
            return refuse(owner, "too_far");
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

    private static boolean checkOwnerAndIdle(ServerPlayer owner, Mob maid) {
        if (!MihMaids.isOwner(maid, owner) || !maid.isAlive()) {
            return refuse(owner, "not_owner");
        }
        if (BUSY.contains(maid.getUUID())) {
            return refuse(owner, "busy");
        }
        long now = maid.level().getGameTime();
        Long last = LAST_CLICK.get(maid.getUUID());
        if (last != null && now - last >= 0 && now - last < CLICK_GUARD_TICKS) {
            return refuse(owner, "busy");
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

    private static String reason(StandPowerTransitions.Status status) {
        return switch (status) {
            case NO_STAND -> "no_stand";
            case STAND_ALREADY_PRESENT -> "extract_first";
            case VETOED, PREFLIGHT_FAILED -> "vetoed";
            default -> "failed";
        };
    }

    private static Component standName(@Nullable StandInstance stand) {
        Component name = stand != null ? stand.getStandName(false) : null;
        return name != null ? name : Component.literal("?");
    }

    static boolean refuse(Player player, String key) {
        player.displayClientMessage(Component.translatable(MaidInHeavenAddon.MOD_ID + ".refuse." + key), true);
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
