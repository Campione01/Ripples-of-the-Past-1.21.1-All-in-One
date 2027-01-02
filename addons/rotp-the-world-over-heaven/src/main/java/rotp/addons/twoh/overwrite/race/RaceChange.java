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
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

/** Phase two native race transaction. Call release from the existing server-side charge scheduler. */
public final class RaceChange {
    public static final ResourceLocation ID = TheWorldOverHeavenAddon.id("race_change");
    public static final ResourceLocation HUMAN = TheWorldOverHeavenAddon.id("human");
    private static final ResourceLocation RESTORE = TheWorldOverHeavenAddon.id("restore_truth");
    static final ResourceLocation VAMPIRE = ResourceLocation.parse("jojo_ripples:vampirism");
    static final ResourceLocation ZOMBIE = ResourceLocation.parse("jojo_ripples:zombie");
    static final ResourceLocation PILLAR = ResourceLocation.parse("jojo_ripples:pillarman");
    static final ResourceLocation ULTIMATE = ResourceLocation.parse("rotp_ul:ultimate_lifeform");
    static final ResourceLocation HAMON = ResourceLocation.parse("jojo_ripples:hamon");
    private static final Set<ResourceLocation> MOB_RACES = Set.of(VAMPIRE, PILLAR, ZOMBIE, HAMON);
    private static final Set<ResourceLocation> PLAYER_ONLY = Set.of(ULTIMATE, ResourceLocation.parse("rotp_spin:spin"),
            ResourceLocation.parse("rotp_sp:speedwagon"));
    private static final Set<UUID> EXCHANGING = new HashSet<>();

    /**
     * What goes for the destination is {@link RaceRule}'s to say.
     *
     * @param expected  the power the page showed as his, null for a human; he has to hold it still
     * @param permanent written in his own Dark Dimension it lasts, for the full price
     * @param alone     only the expected one goes and nothing comes, whatever it is
     */
    public record Order(@Nullable ResourceLocation expected, @Nullable ResourceLocation destination,
            boolean fullVampire, int pillarStage, PillarmanMode mode, boolean permanent, boolean alone) {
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
            if (alone && (expected == null || destination != null)) {
                throw new IllegalArgumentException("Only a power that is held can be taken by itself");
            }
        }

        /** To take this one power away and leave all the others. */
        public static Order taking(ResourceLocation power, boolean permanent) {
            return new Order(power, null, false, 1, PillarmanMode.NONE, permanent, true);
        }

        public Order(@Nullable ResourceLocation expected, @Nullable ResourceLocation destination,
                boolean fullVampire, int pillarStage, PillarmanMode mode, boolean permanent) {
            this(expected, destination, fullVampire, pillarStage, mode, permanent, false);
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

    /** The races that would change something for the target, {@link #HUMAN} for one without a body of another. */
    static List<ResourceLocation> destinations(LivingEntity target) {
        var held = RaceHeld.of(target);
        return installedRaces(target instanceof ServerPlayer).stream()
                .filter(race -> RaceRule.changes(held, HUMAN.equals(race) ? null : race)).toList();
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
            var mode = freshUltimate ? ultimateMode(target, order) : PillarmanMode.NONE;
            if (freshUltimate && !UltimateModeHook.available(mode)) return Code.UNAVAILABLE;
            if (!TwohSoulEnergy.trySpend(author, price)) return Code.NOT_ENOUGH_SOULS;
            var exchange = new RaceExchange(target, plan.change().outgoing());
            try {
                var archive = plan.change().archiveToInstall();
                if (!(archive.isPresent() ? exchange.run(List.of(archive.get()), Set.of()) : exchange.run(plan.replacement()))) {
                    TwohSoulEnergy.add(author, price);
                    return Code.WRONG_POWER;
                }
                exchange.choose(order.destination());
                if (order.startsTrained()) applyEntryTraining(target, order);
                if (mode != PillarmanMode.NONE) UltimateModeHook.apply(data(target, order.destination()), target, mode);
                if (!archives.commitChange(plan.change(), exchange.taken(), price, installed(target, order.destination()),
                        author.server.overworld().getGameTime(), plan.quote().arena())) {
                    throw new IllegalStateException("Race archive changed during its native exchange");
                }
            } catch (RuntimeException failure) {
                TwohSoulEnergy.add(author, price);
                try {
                    exchange.undo();
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw failure;
                }
                if (failure instanceof UltimateModeHook.Unavailable) return Code.UNAVAILABLE;
                throw failure;
            }
        } finally { EXCHANGING.remove(target.getUUID()); }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, ID, target, price));
        return Code.OK;
    }

    private static void applyEntryTraining(LivingEntity target, Order order) {
        float health = target.getHealth();
        if (order.fullVampire()) {
            ((VampirismData) data(target, order.destination())).setVampireFullPower(true, target);
        } else {
            var pillar = (PillarmanData) data(target, order.destination());
            pillar.setEvolutionStage(order.pillarStage(), target);
            pillar.setMode(order.mode(), target);
        }
        if (target.getHealth() != health) target.setHealth(Math.min(health, target.getMaxHealth()));
    }

    private static @Nullable PowerData data(LivingEntity target, @Nullable ResourceLocation power) {
        return PlayerPower.get(target).getDataForPowerType(power);
    }

    /** The power that was written as it is now; empty for a human. */
    private static Optional<RaceArchives.Slot> installed(LivingEntity target, @Nullable ResourceLocation written) {
        if (written == null) return Optional.empty();
        var power = PlayerPower.get(target).heldPower(PlayerPowerType.fromId(written));
        return PlayerPowerTransitions.snapshotCurrent(power).orElseThrow().power()
                .map(slot -> new RaceArchives.Slot(slot.powerTypeId(), slot.powerDataNbt()));
    }

    private static PillarmanMode ultimateMode(LivingEntity target, Order order) {
        return PlayerPower.getPowerData(target, ModPlayerPowers.PILLAR_MAN)
                .map(pillar -> Objects.requireNonNullElse(pillar.getMode(), PillarmanMode.NONE)).orElse(order.mode());
    }

    private static Plan prepare(ServerPlayer author, LivingEntity target, Order order) {
        Code access = RaceOverwrites.validateTarget(author, target, ID, false);
        if (access != Code.OK) return rejected(access);
        if (HostileWrites.hasWholeCorpse(author, target)) return rejected(Code.PROTECTED);
        if (!(target instanceof ServerPlayer) && !(target instanceof Mob)) return rejected(Code.TARGET_LOST);
        if (!HostileWrites.allowed(author, target)) return rejected(Code.PVP_OFF);
        var held = RaceHeld.of(target);
        // Not compared with his main power: he may choose another one while this is being written.
        boolean asShown = order.expected() != null ? held.has(order.expected()) : held.types().isEmpty();
        if (EXCHANGING.contains(target.getUUID()) || !asShown) return rejected(Code.WRONG_POWER);
        var power = PlayerPower.get(target);
        if (power != null && PlayerPowerTransitions.snapshotCurrent(power).isEmpty()) return rejected(Code.WRONG_POWER);
        var archives = RaceArchives.get(author.server);
        var planned = order.alone() ? archives.planTaking(target.getUUID(), author.getUUID(), held, order.expected())
                : archives.planChange(target.getUUID(), author.getUUID(), held, order.destination());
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
                && !UltimateModeHook.available(ultimateMode(target, order))) return rejected(Code.UNAVAILABLE);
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
        var plan = archives.planAuthorRestore(target.getUUID(), author.getUUID(), RaceHeld.of(target));
        if (plan.isEmpty()) return Code.OWNED_RECORD;
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, RESTORE, target, 0)).isCanceled()) return Code.PROTECTED;
        if (!archives.isCurrent(plan.get(), RaceHeld.of(target))) return Code.QUOTE_CHANGED;
        var query = new Query(target, author, PowerClass.STAND, RESTORE, Kind.RESTORE, Intent.NEUTRAL, false, null);
        if (PowerEffectImmunity.resolve(query) != Verdict.PASS) return Code.IMMUNE;
        if (!restoreNative(archives, target, plan.get())) return Code.WRONG_POWER;
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, RESTORE, target, 0));
        return Code.OK;
    }

    static boolean restoreSystem(LivingEntity target) {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        var archives = RaceArchives.get(level.getServer());
        return archives.planSystemRestore(target.getUUID(), RaceHeld.of(target))
                .filter(plan -> restoreNative(archives, target, plan)).isPresent();
    }

    /** Gives back the race from before the change that was to end with this arena, if his powers can be exchanged now. */
    static void endRealm(LivingEntity target, UUID session) {
        if (!(target.level() instanceof ServerLevel level)) return;
        observeNativeRace(target);
        var archives = RaceArchives.existing(level.getServer());
        // Asked after that: what lasted under it goes on when it has ended by itself.
        if (archives != null && archives.arena(target.getUUID()).equals(Optional.of(session))) restoreSystem(target);
    }

    /** An operator's undo. Where nothing of it is left on the being, only the record is left to end. */
    static boolean revoke(LivingEntity target, RaceArchives.Rewrite rewrite) {
        if (rewrite.remaining(RaceHeld.of(target)).filter(left -> left.id().equals(rewrite.id())).isPresent()) return restoreSystem(target);
        return !EXCHANGING.contains(target.getUUID())
                && RaceArchives.get(((ServerLevel) target.level()).getServer()).endNativeChange(target.getUUID(), rewrite.id());
    }

    private static boolean restoreNative(RaceArchives archives, LivingEntity target, RaceArchives.Restore plan) {
        var held = RaceHeld.of(target);
        if (!archives.isCurrent(plan, held) || !EXCHANGING.add(target.getUUID())) return false;
        try {
            var exchange = new RaceExchange(target, plan.written());
            if (!exchange.run(plan.original(), plan.alone())) return false;
            exchange.choose(plan.main());
            if (archives.commitRestore(plan, held, exchange.taken(), exchange.given())) return true;
            exchange.undo();
            return false;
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
        if (archives == null || archives.view(target.getUUID()).rewrite().isEmpty()) return;
        var power = PlayerPower.get(target);
        if (power != null && PlayerPowerTransitions.snapshotCurrent(power).isPresent()) {
            archives.observe(target.getUUID(), RaceHeld.of(target));
        }
    }

    /** For a being that was just read from the disk: it and its archive can be from different moments if the server died. */
    static void settle(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var archives = RaceArchives.existing(level.getServer());
        if (archives == null || !archives.knows(target.getUUID())) return;
        var power = PlayerPower.get(target);
        // A passing form hides the race he has. He is asked when he is loaded the next time.
        if (power == null || PlayerPowerTransitions.snapshotCurrent(power).isPresent()) {
            archives.settle(target.getUUID(), RaceHeld.of(target));
        }
    }

    /** The one power the page names as his race: his main one, null without any. */
    static @Nullable ResourceLocation current(LivingEntity target) {
        return RaceHeld.of(target).main();
    }

    /** Writes on somebody whom a rewind has put back to before it what was written on him then. */
    static boolean resumeRewoundSlot(LivingEntity target, RaceArchives.Rewrite rewrite) {
        var held = RaceHeld.of(target);
        if (rewrite.standsWhole(held)) return true;
        if (!rewrite.resumable() || !EXCHANGING.add(target.getUUID())) return false;
        try {
            var missing = rewrite.installed().stream().filter(slot -> !held.has(slot.power())).toList();
            return new RaceExchange(target, rewrite.displaced(held)).run(missing, Set.of());
        } finally { EXCHANGING.remove(target.getUUID()); }
    }
}
