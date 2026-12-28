package rotp.addons.twoh.overwrite.race;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Params;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Status;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

/** Phase two native race transaction. Call release from the existing server-side charge scheduler. */
public final class RaceChange {
    public static final ResourceLocation ID = TheWorldOverHeavenAddon.id("race_change");
    public static final ResourceLocation HUMAN = TheWorldOverHeavenAddon.id("human");
    private static final ResourceLocation RESTORE = TheWorldOverHeavenAddon.id("restore_truth");
    private static final ResourceLocation VAMPIRE = ResourceLocation.parse("jojo_ripples:vampirism");
    private static final ResourceLocation PILLAR = ResourceLocation.parse("jojo_ripples:pillarman");
    private static final ResourceLocation ULTIMATE = ResourceLocation.parse("rotp_ul:ultimate_lifeform");
    private static final Set<ResourceLocation> MOB_RACES = Set.of(VAMPIRE, PILLAR,
            ResourceLocation.parse("jojo_ripples:hamon"), ResourceLocation.parse("jojo_ripples:zombie"));
    private static final Set<ResourceLocation> PLAYER_ONLY = Set.of(ULTIMATE, ResourceLocation.parse("rotp_spin:spin"),
            ResourceLocation.parse("rotp_sp:speedwagon"));
    private static final Set<UUID> EXCHANGING = new HashSet<>();

    /** @param permanent written in his own Dark Dimension it lasts, for the full price */
    public record Order(@Nullable ResourceLocation expected, @Nullable ResourceLocation destination,
            boolean fullVampire, int pillarStage, PillarmanMode mode, boolean permanent) {
        public Order {
            if (HUMAN.equals(expected)) expected = null;
            if (HUMAN.equals(destination)) destination = null;
            Objects.requireNonNull(mode);
            if (fullVampire && !VAMPIRE.equals(destination) || pillarStage < 1 || pillarStage > 4
                    || pillarStage != 1 && !PILLAR.equals(destination)
                    || mode != PillarmanMode.NONE && !ULTIMATE.equals(destination)
                    && (!PILLAR.equals(destination) || pillarStage < 3)) {
                throw new IllegalArgumentException("Invalid race entry training");
            }
        }

        public Order(@Nullable ResourceLocation expected, @Nullable ResourceLocation destination,
                boolean fullVampire, int pillarStage, PillarmanMode mode) {
            this(expected, destination, fullVampire, pillarStage, mode, false);
        }

        public Order(@Nullable ResourceLocation expected, @Nullable ResourceLocation destination) {
            this(expected, destination, false, 1, PillarmanMode.NONE);
        }

        boolean startsTrained() { return fullVampire || pillarStage > 1; }
    }

    /** @param arena the Dark Dimension it is to end with; empty if it lasts */
    public record Quote(Code code, long souls, boolean archived, long revision, Optional<UUID> arena) {}
    private record Plan(Quote quote, RaceArchives.Change change, @Nullable PlayerPowerType<?> replacement, Query immunity) {}

    private RaceChange() {}

    public static List<ResourceLocation> installedRaces(boolean player) {
        var types = new HashSet<>(MOB_RACES);
        if (player) types.addAll(PLAYER_ONLY);
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(HUMAN), types.stream().sorted()
                .filter(type -> PlayerPowerType.fromId(type) != null)).toList();
    }

    public static Quote preview(ServerPlayer author, LivingEntity target, Order order) {
        return prepare(author, target, order).quote();
    }

    public static Code release(ServerPlayer author, LivingEntity target, Order order, Quote atArm) {
        var plan = prepare(author, target, order);
        if (plan.quote().code() != Code.OK) return plan.quote().code();
        if (!plan.quote().equals(atArm)) return Code.QUOTE_CHANGED;
        long price = plan.quote().souls();
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, ID, target, price)).isCanceled()) return Code.PROTECTED;
        plan = prepare(author, target, order);
        if (plan.quote().code() != Code.OK) return plan.quote().code();
        if (!plan.quote().equals(atArm)) return Code.QUOTE_CHANGED;
        if (PowerEffectImmunity.resolve(plan.immunity()) != Verdict.PASS) return Code.IMMUNE;
        var archives = RaceArchives.get(author.server);
        if (!archives.isCurrent(plan.change()) || !EXCHANGING.add(target.getUUID())) return Code.TARGET_LOST;
        try {
            boolean freshUltimate = !plan.quote().archived() && ULTIMATE.equals(order.destination());
            var mode = freshUltimate
                    ? ultimateMode(PlayerPower.get(target), order) : PillarmanMode.NONE;
            if (freshUltimate && !UltimateModeHook.available(mode)) return Code.UNAVAILABLE;
            if (!TwohSoulEnergy.trySpend(author, price)) return Code.NOT_ENOUGH_SOULS;
            var power = PowerClass.PLAYER_POWER.attachGet(target);
            Optional<SlotSnapshot> outgoing;
            try {
                var archive = plan.change().archiveToInstall();
                outgoing = archive.isPresent() ? PlayerPowerTransitions.exchangeArchived(power, order.expected(), toNative(archive.get()))
                        : PlayerPowerTransitions.exchangeFresh(power, order.expected(), plan.replacement());
            } catch (RuntimeException failure) {
                TwohSoulEnergy.add(author, price);
                throw failure;
            }
            if (outgoing.isEmpty()) {
                TwohSoulEnergy.add(author, price);
                return Code.WRONG_POWER;
            }
            try {
                if (order.startsTrained()) applyEntryTraining(target, power, order);
                if (mode != PillarmanMode.NONE) UltimateModeHook.apply(power.getCurTypeData(), target, mode);
                var installed = PlayerPowerTransitions.snapshotCurrent(power).orElseThrow();
                if (!archives.commitChange(plan.change(), fromNative(outgoing.get()), price, Optional.of(fromNative(installed)),
                        author.server.overworld().getGameTime(), plan.quote().arena())) {
                    throw new IllegalStateException("Race archive changed during its native exchange");
                }
            } catch (RuntimeException failure) {
                TwohSoulEnergy.add(author, price);
                var rollback = PlayerPowerTransitions.exchangeArchived(power, order.destination(), outgoing.get());
                if (rollback.isEmpty()) failure.addSuppressed(new IllegalStateException("Could not roll back race exchange"));
                else if (failure instanceof UltimateModeHook.Unavailable) return Code.UNAVAILABLE;
                throw failure;
            }
        } finally { EXCHANGING.remove(target.getUUID()); }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, ID, target, price));
        return Code.OK;
    }

    private static void applyEntryTraining(LivingEntity target, PlayerPower power, Order order) {
        float health = target.getHealth();
        if (order.fullVampire()) {
            ((VampirismData) power.getCurTypeData()).setVampireFullPower(true, target);
        } else {
            var pillar = (PillarmanData) power.getCurTypeData();
            pillar.setEvolutionStage(order.pillarStage(), target);
            pillar.setMode(order.mode(), target);
        }
        if (target.getHealth() != health) target.setHealth(Math.min(health, target.getMaxHealth()));
    }

    private static PillarmanMode ultimateMode(@Nullable PlayerPower power, Order order) {
        if (power != null && power.getCurTypeData() instanceof PillarmanData pillar) {
            return Objects.requireNonNullElse(pillar.getMode(), PillarmanMode.NONE);
        }
        return order.mode();
    }

    private static Plan prepare(ServerPlayer author, LivingEntity target, Order order) {
        Code access = RaceOverwrites.validateTarget(author, target, ID, false);
        if (access != Code.OK) return rejected(access);
        if (HostileWrites.hasWholeCorpse(author, target)) return rejected(Code.PROTECTED);
        if (!(target instanceof ServerPlayer) && !(target instanceof Mob)) return rejected(Code.TARGET_LOST);
        if (!HostileWrites.allowed(author, target)) return rejected(Code.PVP_OFF);
        if (EXCHANGING.contains(target.getUUID()) || !Objects.equals(current(target), order.expected())) return rejected(Code.WRONG_POWER);
        var power = PlayerPower.get(target);
        if (power != null && PlayerPowerTransitions.snapshotCurrent(power).isEmpty()) return rejected(Code.WRONG_POWER);
        var archives = RaceArchives.get(author.server);
        var planned = archives.planChange(target.getUUID(), author.getUUID(), order.expected(), order.destination());
        if (planned.isEmpty()) return rejected(Code.NO_CHANGE);
        var change = planned.get();
        boolean archived = change.archiveToInstall().isPresent();
        var destination = order.destination();
        PlayerPowerType<?> replacement = destination != null ? PlayerPowerType.fromId(destination) : null;
        if (destination != null && (replacement == null || (!(target instanceof ServerPlayer) && !MOB_RACES.contains(destination))
                || !archived && !MOB_RACES.contains(destination) && !PLAYER_ONLY.contains(destination))) return rejected(Code.WRONG_POWER);
        if (archived && (order.startsTrained() || order.mode() != PillarmanMode.NONE)) return rejected(Code.WRONG_POWER);
        if (!TwohCorpseLimits.limitsFor(author, ID).enabled("race_stage_two")) return rejected(Code.UNAVAILABLE);
        boolean own = target == author || RaceOverwrites.owns(author, target);
        if (!own && denied(author, "marked_other") || !archived && (
                order.fullVampire() && denied(author, "full_vampire")
                || PILLAR.equals(destination) && denied(author, order.pillarStage() == 4 ? "pillar_peak" : "pillar")
                || ULTIMATE.equals(destination) && denied(author, "ultimate"))) return rejected(Code.CORPSE_LIMIT);
        var query = new Query(target, author, PowerClass.STAND, ID, Kind.POWER,
                target == author ? Intent.NEUTRAL : Intent.HARMFUL, false, null);
        if (PowerEffectImmunity.test(query) != Verdict.PASS) return rejected(Code.IMMUNE);
        if (!archived && ULTIMATE.equals(destination)
                && !UltimateModeHook.available(ultimateMode(power, order))) return rejected(Code.UNAVAILABLE);
        double base = VAMPIRE.equals(destination) ? 200 : PILLAR.equals(destination) ? 300 : ULTIMATE.equals(destination) ? 480 : 120;
        double entry = order.fullVampire() ? 300 : 240D * (order.pillarStage() - 1);
        var realm = RealmPricing.written(author, RealmPrice.BOUND, target, null, order.permanent());
        long price = realm.of(RacePricing.quote(author, target, base + entry, own));
        return new Plan(new Quote(Code.OK, price, archived, change.revision(), realm.binding()), change, replacement, query);
    }

    private static boolean denied(ServerPlayer author, String variant) {
        return TwohCorpseLimits.check(author, ID, new Params(1, variant, 1)).status() == Status.DENY;
    }

    private static Plan rejected(Code code) {
        return new Plan(new Quote(code, 0, false, 0, Optional.empty()), null, null, null);
    }

    public static Code restore(ServerPlayer author, LivingEntity target) {
        Code access = RaceOverwrites.validateTarget(author, target, RESTORE, false);
        if (access != Code.OK) return access;
        var archives = RaceArchives.get(author.server);
        var plan = archives.planAuthorRestore(target.getUUID(), author.getUUID(), current(target));
        if (plan.isEmpty()) return Code.OWNED_RECORD;
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, RESTORE, target, 0)).isCanceled()) return Code.PROTECTED;
        if (!archives.isCurrent(plan.get()) || !Objects.equals(current(target), plan.get().expectedCurrent())) return Code.QUOTE_CHANGED;
        var query = new Query(target, author, PowerClass.STAND, RESTORE, Kind.RESTORE, Intent.NEUTRAL, false, null);
        if (PowerEffectImmunity.resolve(query) != Verdict.PASS) return Code.IMMUNE;
        if (!restoreNative(archives, target, plan.get())) return Code.WRONG_POWER;
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, RESTORE, target, 0));
        return Code.OK;
    }

    static boolean restoreSystem(LivingEntity target) {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        var archives = RaceArchives.get(level.getServer());
        return archives.planSystemRestore(target.getUUID(), current(target)).filter(plan -> restoreNative(archives, target, plan)).isPresent();
    }

    /** Gives back the race from before the change that was to end with this arena, if the slot can be exchanged now. */
    static void endRealm(LivingEntity target, UUID session) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var archives = RaceArchives.existing(level.getServer());
        if (archives == null || !archives.arena(target.getUUID()).equals(Optional.of(session))) return;
        observeNativeRace(target);
        restoreSystem(target);
    }

    /** An operator's undo. Where the being has come to another race since, only the record is left to end. */
    static boolean revoke(LivingEntity target, RaceArchives.Rewrite rewrite) {
        if (Objects.equals(rewrite.current(), current(target))) return restoreSystem(target);
        return !EXCHANGING.contains(target.getUUID())
                && RaceArchives.get(((ServerLevel) target.level()).getServer()).endNativeChange(target.getUUID(), rewrite.id());
    }

    private static boolean restoreNative(RaceArchives archives, LivingEntity target, RaceArchives.Restore plan) {
        if (!archives.isCurrent(plan) || !EXCHANGING.add(target.getUUID())) return false;
        try {
            var power = PowerClass.PLAYER_POWER.attachGet(target);
            if (plan.expectedCurrent() == null && plan.original().power() == null) {
                return PlayerPowerTransitions.snapshotCurrent(power).filter(slot -> slot.power().isEmpty()).isPresent()
                        && archives.commitRestore(plan, RaceArchives.Slot.empty());
            }
            var outgoing = PlayerPowerTransitions.exchangeArchived(power, plan.expectedCurrent(), toNative(plan.original()));
            if (outgoing.isEmpty()) return false;
            if (!archives.commitRestore(plan, fromNative(outgoing.get()))) {
                var rollback = PlayerPowerTransitions.exchangeArchived(power, plan.original().power(), outgoing.get());
                if (rollback.isEmpty()) throw new IllegalStateException("Could not roll back race restore");
                return false;
            }
            return true;
        } finally { EXCHANGING.remove(target.getUUID()); }
    }

    public static boolean discardOwnArchive(ServerPlayer holder, ResourceLocation power) {
        return holder.server.isSameThread() && !EXCHANGING.contains(holder.getUUID())
                && RaceArchives.get(holder.server).discardArchive(holder.getUUID(), power);
    }

    public static void observeNativeRace(LivingEntity target) {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel level) || EXCHANGING.contains(target.getUUID())) return;
        // Read without creating a SavedData file in worlds that never use race overwrites.
        var archives = RaceArchives.existing(level.getServer());
        if (archives == null) return;
        archives.view(target.getUUID()).rewrite().filter(row -> !Objects.equals(row.current(), current(target))).ifPresent(row -> {
            var power = PlayerPower.get(target);
            if (power != null && PlayerPowerTransitions.snapshotCurrent(power).isPresent()) {
                archives.endNativeChange(target.getUUID(), row.id());
            }
        });
    }

    /** For a being that was just read from the disk: it and its archive can be from different moments if the server died. */
    static void settle(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var archives = RaceArchives.existing(level.getServer());
        if (archives == null || !archives.knows(target.getUUID())) return;
        var power = PlayerPower.get(target);
        // A passing form hides the race he has. He is asked when he is loaded the next time.
        if (power == null || PlayerPowerTransitions.snapshotCurrent(power).isPresent()) {
            archives.settle(target.getUUID(), current(target));
        }
    }

    static @Nullable ResourceLocation current(LivingEntity target) {
        var power = PlayerPower.get(target);
        return power == null || power.getPowerType() == null ? null : power.getPowerType().getId();
    }

    static boolean resumeRewoundSlot(LivingEntity target, RaceArchives.Rewrite rewrite) {
        var before = current(target);
        if (Objects.equals(before, rewrite.current())) return true;
        var installed = rewrite.installed();
        if (installed.isEmpty() || !EXCHANGING.add(target.getUUID())) return false;
        try {
            return PlayerPowerTransitions.exchangeArchived(PowerClass.PLAYER_POWER.attachGet(target), before,
                    toNative(installed.get())).isPresent();
        } finally { EXCHANGING.remove(target.getUUID()); }
    }

    private static SlotSnapshot toNative(RaceArchives.Slot slot) {
        return slot.power() == null ? SlotSnapshot.empty() : SlotSnapshot.of(slot.power(), slot.data());
    }

    private static RaceArchives.Slot fromNative(SlotSnapshot slot) {
        return slot.power().map(power -> new RaceArchives.Slot(power.powerTypeId(), power.powerDataNbt())).orElseGet(RaceArchives.Slot::empty);
    }
}
