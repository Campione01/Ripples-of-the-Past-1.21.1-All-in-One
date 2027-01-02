package rotp.addons.maidinheaven.ops;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Kind;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Outcome;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandProgression;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.init.SimpleTagKey;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/**
 * Her disc Stands (Revision 1): copies of the first usable discs of her backpack, up to the cap less her own Stand, in
 * extra Stand slots MiH enables on her (StandSlots); the discs stay in the backpack. Her Whitesnake takes them up with
 * its show toward herself when her owner closes the disc page or her panel, after his extraction and when she joins the
 * level; the data moves at the show's perform. Opening the disc page, a lower cap, the setting off or the loss of her job
 * Stand put them down at once. Her growth with each is hers (her slots keep her one progression): at each take-up it is
 * raised to her online owner's, never lowered, and nothing of his changes. Server thread.
 */
public final class MihDiscStands {
    public static final ResourceLocation SLOTS_OWNER = MaidInHeavenAddon.id("disc_stands");
    /** She looks this far into her backpack at most for usable discs. */
    public static final int FRONT_SCAN = 64;
    public static final int JOIN_DELAY_TICKS = 20;
    /** A take-up cut short or met by another show of hers is tried again this much later, up to MAX_TRIES in all. */
    public static final int RETRY_TICKS = 40;
    public static final int MAX_TRIES = 5;
    /**
     * Stands that are a burden to whoever has them (data tag {@code ripples_tags/stands/maid_never_takes_up}): she keeps
     * their discs and never takes one up by herself.
     */
    public static final SimpleTagKey<StandType> NEVER_TAKEN_UP =
            SimpleTagKey.create(StandType.class, MaidInHeavenAddon.id("maid_never_takes_up"));

    private static final Map<UUID, Integer> OPEN_PAGES = new HashMap<>();
    // a take-up waits or runs for these maids
    private static final Set<UUID> PENDING = new HashSet<>();
    // ... and its show plays for these
    private static final Set<UUID> SHOWING = new HashSet<>();

    private record SelectedDisc(UUID id, StandInstance stand) {}

    private MihDiscStands() {}

    /** The core keeps Stand slots and per-Stand progression (both needed). */
    public static boolean available() {
        return RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SLOTS_V1)
                && RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_PROGRESSION_V1);
    }

    // ---- the owner's screens and her life ----

    /** The disc page opened on her: no disc is in her use while it is open. */
    public static void pageOpened(Mob maid) {
        pageOpened(maid, null);
    }

    public static void pageOpened(Mob maid, @Nullable ServerPlayer owner) {
        if (!available()) {
            return;
        }
        OPEN_PAGES.merge(maid.getUUID(), 1, Integer::sum);
        MihCombatTake.cancel(maid);
        if (SHOWING.contains(maid.getUUID())) {
            WhitesnakeDiscShows.cancel(summonedStand(maid));
        }
        putDown(maid, owner);
    }

    public static void pageClosed(Mob maid) {
        pageClosed(maid, null);
    }

    public static void pageClosed(Mob maid, @Nullable ServerPlayer owner) {
        UUID id = maid.getUUID();
        Integer open = OPEN_PAGES.get(id);
        if (open != null && open > 1) {
            OPEN_PAGES.put(id, open - 1);
        }
        else {
            OPEN_PAGES.remove(id);
        }
        requestTakeUp(maid, owner);
    }

    public static void panelClosed(Mob maid, ServerPlayer owner) {
        requestTakeUp(maid, owner);
    }

    public static void onJoin(Mob maid) {
        if (available() && (DiscBackpack.size(maid) > 0 || StandSlots.extraSlots(maid) > 0)) {
            request(maid, JOIN_DELAY_TICKS, null);
        }
    }

    /**
     * After this tick: her disc Stands follow her backpack, the settings and her own Stand. One tick later, so that a
     * screen closed for the disc page (panel to page) finds the page open and leaves her as she is.
     */
    public static void requestTakeUp(Mob maid) {
        requestTakeUp(maid, null);
    }

    public static void requestTakeUp(Mob maid, @Nullable ServerPlayer owner) {
        request(maid, 1, owner);
    }

    /** Now: puts down at once what she should not hold and starts the take-up of what she should. */
    public static void reconcile(Mob maid) {
        if (available() && PENDING.add(maid.getUUID())) {
            attempt(maid, 1, null);
        }
    }

    public static boolean isPageOpen(Mob maid) {
        return OPEN_PAGES.containsKey(maid.getUUID());
    }

    /**
     * The Stands she should hold now, front first: from the first {@link #FRONT_SCAN} discs of her backpack, those whose
     * Stand exists and is not banned nor one she {@link #NEVER_TAKEN_UP never takes up}, not of her own Stand's identity
     * or one taken before, and with no other user (a disc is none), up to the cap less her own Stand. None while the
     * setting is off or she has no job Stand.
     */
    public static List<StandInstance> frontStands(Mob maid) {
        return frontDiscs(maid, extraSlotsWanted(maid)).stream().map(SelectedDisc::stand).toList();
    }

    /** Entries she will take up when the page closes. A protected vessel Stand is already held. */
    public static Set<UUID> equippedOnClose(Mob maid) {
        Set<UUID> ids = new HashSet<>();
        if (available()) {
            for (SelectedDisc disc : slotDiscs(maid, MihVessel.protectedSlot(maid), extraSlotsWanted(maid))) {
                ids.add(disc.id());
            }
        }
        return ids;
    }

    private static List<SelectedDisc> frontDiscs(Mob maid, int extra) {
        List<SelectedDisc> wanted = new ArrayList<>();
        if (extra == 0) {
            return wanted;
        }
        ResourceLocation own = MihMaids.standIdOf(maid);
        for (DiscBackpack.Entry entry : DiscBackpack.front(maid, FRONT_SCAN)) {
            ItemStack disc = entry.disc();
            StandInstance stand = DiscBackpack.isStandDisc(disc) ? DiscBackpack.standOf(disc) : null;
            if (stand == null || !stand.standExists() || StandUtil.isStandBanned(stand.getStandType(), false)
                    || NEVER_TAKEN_UP.contains(stand.getStandId()) || sameAsAny(stand, own, wanted)
                    || !StandUniquenessApi.canGain(maid, stand.getStandId())) {
                continue;
            }
            wanted.add(new SelectedDisc(entry.id(), stand));
            if (wanted.size() == extra) {
                break;
            }
        }
        return wanted;
    }

    /** Forgets the in-memory state (server stop). */
    public static void reset() {
        OPEN_PAGES.clear();
        PENDING.clear();
        SHOWING.clear();
    }

    // ---- the take-up ----

    private static void request(Mob maid, int delay, @Nullable ServerPlayer owner) {
        if (available() && PENDING.add(maid.getUUID())) {
            MihScheduler.later(delay, () -> attempt(maid, 1, owner));
        }
    }

    private static void attempt(Mob stale, int tries, @Nullable ServerPlayer owner) {
        Mob maid = current(stale);
        if (maid == null || isPageOpen(maid) || !mayChange(maid)) {
            PENDING.remove(stale.getUUID());
            return;
        }
        List<StandInstance> wanted = slotLayout(maid, MihVessel.protectedSlot(maid));
        StandPower power = StandPower.get(maid);
        if (!needsTakeUp(maid, wanted) || !hasDiscAction(power)) {
            // nothing to give her, or a job Stand without Whitesnake's disc action (C-Moon, Made in Heaven): no show
            fill(maid, owner);
            PENDING.remove(maid.getUUID());
            return;
        }
        StandEntity stand = power.getSummonedStandEntity();
        boolean summoned = false;
        if (stand == null && MobStandAI.maySummon(maid, power) && power.getPowerType() instanceof EntityStandType type
                && type.summon(maid, power)) {
            summoned = true;
            stand = power.getSummonedStandEntity();
        }
        if (stand == null) {
            // her Stand cannot come out now (an unconscious Love Train vessel's either): no show to play
            fill(maid, owner);
            PENDING.remove(maid.getUUID());
            return;
        }
        if (WhitesnakeDiscShows.isPlaying(stand)) {
            retry(maid, tries, owner);
            return;
        }
        boolean putAway = summoned;
        StandEntity performer = stand;
        MihShowHold.begin(maid, performer, summoned);
        if (!WhitesnakeDiscShows.play(performer, maid, Kind.GIVE, WhitesnakeDiscShows.DEFAULT_WINDUP_TICKS,
                outcome -> answered(maid, performer, outcome, tries, putAway, owner))) {
            MihShowHold.end(maid, performer);
            if (summoned) {
                MihOperations.putAway(maid);
            }
            retry(maid, tries, owner);
            return;
        }
        SHOWING.add(maid.getUUID());
    }

    private static void answered(Mob maid, StandEntity performer, Outcome outcome, int tries, boolean putAway,
            @Nullable ServerPlayer owner) {
        SHOWING.remove(maid.getUUID());
        MihShowHold.end(maid, performer);
        if (putAway) {
            MihScheduler.later(MihOperations.PUT_AWAY_TICKS, () -> MihOperations.putAway(maid));
        }
        if (outcome == Outcome.PERFORMED && current(maid) == maid && !isPageOpen(maid)) {
            fill(maid, owner);
            PENDING.remove(maid.getUUID());
            return;
        }
        retry(maid, tries, owner);
    }

    private static void retry(Mob maid, int tries, @Nullable ServerPlayer owner) {
        if (tries >= MAX_TRIES || current(maid) == null || isPageOpen(maid)) {
            PENDING.remove(maid.getUUID());
            return;
        }
        MihScheduler.later(RETRY_TICKS, () -> attempt(maid, tries + 1, owner));
    }

    /**
     * Her slots as they should be now: slots holding another Stand than the one wanted there are cleared, the count is
     * the cap less her own Stand, and every wanted Stand goes into its slot, raised to her online owner's growth with it.
     */
    private static void fill(Mob maid, @Nullable ServerPlayer actor) {
        int protectedSlot = MihVessel.protectedSlot(maid);
        List<StandInstance> wanted = slotLayout(maid, protectedSlot);
        if (wanted.isEmpty()) {
            release(maid, actor);
            return;
        }
        int slots = StandSlots.extraSlots(maid);
        for (int k = 1; k <= slots; k++) {
            StandPower power = StandSlots.power(maid, k);
            Optional<StandInstance> held = power != null ? power.getStandInstance() : Optional.empty();
            StandInstance desired = k <= wanted.size() ? wanted.get(k - 1) : null;
            if (held.isPresent() && (desired == null || !held.get().getStandId().equals(desired.getStandId()))) {
                clear(maid, k, protectedSlot, actor);
            }
        }
        int extra = Math.max(protectedSlot, extraSlotsWanted(maid));
        if (slots != extra && !StandSlots.enable(maid, SLOTS_OWNER, extra)) {
            return;
        }
        ServerPlayer owner = MihMaids.onlineOwner(maid);
        StandPower his = owner != null ? StandPower.get(owner) : null;
        TransitionContext context = context("take_up", actor);
        for (int k = 1; k <= wanted.size(); k++) {
            StandInstance desired = wanted.get(k - 1);
            if (desired == null) {
                continue;
            }
            StandPower power = StandSlots.power(maid, k);
            ResourceLocation id = desired.getStandId();
            if (power == null || power.getStandInstance().isPresent()
                    || !StandPowerTransitions.insert(power, desired, context).applied()
                    || !holds(power, id) || his == null) {
                continue;
            }
            StandProgression.peek(his, id).ifPresent(growth -> StandProgression.raiseTo(power, id, growth));
        }
        StandSlots.setSpacing(maid, MihConfig.standSpacing());
    }

    // ---- putting down ----

    private static void putDown(Mob maid, @Nullable ServerPlayer owner) {
        if (!mayChange(maid)) {
            return;
        }
        int protectedSlot = MihVessel.protectedSlot(maid);
        for (int k = StandSlots.extraSlots(maid); k >= 1; k--) {
            clear(maid, k, protectedSlot, owner);
        }
    }

    private static void release(Mob maid, @Nullable ServerPlayer owner) {
        if (StandSlots.extraSlots(maid) > 0 && mayChange(maid)) {
            putDown(maid, owner);
            StandSlots.disable(maid, SLOTS_OWNER);
        }
    }

    private static void clear(Mob maid, int slot, int protectedSlot, @Nullable ServerPlayer owner) {
        if (slot == protectedSlot) {
            return;
        }
        StandPower power = StandSlots.power(maid, slot);
        if (power != null && power.getStandInstance().isPresent()) {
            StandPowerTransitions.clear(power, context("put_down", owner));
        }
    }

    // ---- checks ----

    private static int extraSlotsWanted(Mob maid) {
        if (!MihConfig.allowDiscStandsForMaid() || !maid.isAlive() || !MihMaids.hasJobStand(maid)) {
            return 0;
        }
        return Math.max(0, Math.min(StandSlots.MAX_EXTRA_SLOTS, MihConfig.maxStandsAtOnce() - 1));
    }

    private static List<StandInstance> slotLayout(Mob maid, int protectedSlot) {
        int capacity = extraSlotsWanted(maid);
        List<SelectedDisc> wanted = slotDiscs(maid, protectedSlot, capacity);
        if (protectedSlot == 0) {
            return wanted.stream().map(SelectedDisc::stand).toList();
        }
        List<StandInstance> layout = new ArrayList<>(Collections.nCopies(Math.max(capacity, protectedSlot), null));
        layout.set(protectedSlot - 1, StandSlots.power(maid, protectedSlot).getStandInstance().orElseThrow());
        var others = wanted.iterator();
        for (int slot = 1; slot <= layout.size() && others.hasNext(); slot++) {
            if (slot != protectedSlot) {
                layout.set(slot - 1, others.next().stand());
            }
        }
        return layout;
    }

    private static List<SelectedDisc> slotDiscs(Mob maid, int protectedSlot, int capacity) {
        List<SelectedDisc> front = frontDiscs(maid, capacity);
        if (protectedSlot == 0) {
            return front;
        }
        return front.stream().filter(disc -> !MihVessel.isTicket(disc.stand()))
                .limit(Math.max(0, capacity - 1)).toList();
    }

    private static boolean needsTakeUp(Mob maid, List<StandInstance> wanted) {
        for (int k = 1; k <= wanted.size(); k++) {
            StandInstance desired = wanted.get(k - 1);
            if (desired != null && !holds(StandSlots.power(maid, k), desired.getStandId())) {
                return true;
            }
        }
        return false;
    }

    private static boolean holds(@Nullable StandPower power, ResourceLocation id) {
        return power != null && power.getStandInstance().map(StandInstance::getStandId).filter(id::equals).isPresent();
    }

    private static boolean sameAsAny(StandInstance stand, @Nullable ResourceLocation own, List<SelectedDisc> taken) {
        if (own != null && StandUniquenessApi.isSameStand(own, stand.getStandId())) {
            return true;
        }
        for (SelectedDisc other : taken) {
            if (StandUniquenessApi.isSameStand(other.stand().getStandId(), stand.getStandId())) {
                return true;
            }
        }
        return false;
    }

    // StandSlots names no owner: enabling the count she has again is refused only for slots another add-on enabled, and
    // changes nothing on hers
    private static boolean mayChange(Mob maid) {
        int slots = StandSlots.extraSlots(maid);
        return slots == 0 || StandSlots.enable(maid, SLOTS_OWNER, slots);
    }

    // the moveset: StandPower.getAbility warns in the log of every Stand that has no such move
    private static boolean hasDiscAction(@Nullable StandPower power) {
        return power != null && power.hasPower() && power.getMoveset().getAbility(WhitesnakeDiscShows.ABILITY) != null;
    }

    /** The maid under her UUID in her level now (she may have been unloaded and loaded again), or null. */
    @Nullable
    private static Mob current(Mob maid) {
        if (maid.isAlive() && !maid.isRemoved()) {
            return maid;
        }
        return maid.level() instanceof ServerLevel level && level.getEntity(maid.getUUID()) instanceof Mob loaded
                && loaded.isAlive() ? loaded : null;
    }

    @Nullable
    private static StandEntity summonedStand(Mob maid) {
        StandPower power = StandPower.get(maid);
        return power != null ? power.getSummonedStandEntity() : null;
    }

    private static TransitionContext context(String action, @Nullable ServerPlayer owner) {
        return new TransitionContext(MaidInHeavenAddon.id(action), owner);
    }
}
