package rotp.addons.twoh;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.world.FinishedChunks;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

final class TwohFistErasure {
    private static final int TICKS_PER_SECOND = 20;
    private static final int BLOCKS_PER_SECOND = 16;
    private static final double MAX_HARDNESS = 50;
    private static final long OPENING_COST = 17;
    private static final long SECOND_COST = 3;
    private static final TagKey<Block> IMMUNE_BLOCK = TagKey.create(
            Registries.BLOCK, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final TagKey<EntityType<?>> IMMUNE_ENTITY = TagKey.create(
            Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final Predicate<Entity> ERASABLE_LIFE = classifier();
    private static final Map<ServerPlayer, Active> ACTIVE = new IdentityHashMap<>();
    private static long nextId = 1L << 34;

    enum Start { STARTED, DISABLED, ALREADY_RUNNING, NO_SOULS }

    private TwohFistErasure() {}

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(TwohFistErasure::onLevelTick);
        bus.addListener(TwohFistErasure::onLogout);
        bus.addListener(TwohFistErasure::onDimensionChange);
        bus.addListener(EventPriority.LOWEST, TwohFistErasure::onDeath);
        bus.addListener(TwohFistErasure::onServerStopping);
    }

    static long openingCost(ServerPlayer owner) {
        return quote(owner, OPENING_COST, BigDecimal.ZERO).souls();
    }

    static Start start(ServerPlayer owner) {
        return start(owner, 0);
    }

    static Start start(ServerPlayer owner, int holdSeconds) {
        if (holdSeconds < 0 || !enabled(owner)) {
            return Start.DISABLED;
        }
        if (ACTIVE.containsKey(owner)) {
            return Start.ALREADY_RUNNING;
        }
        var payment = quote(owner, OPENING_COST, BigDecimal.ZERO);
        if (!TwohSoulEnergy.trySpend(owner, payment.souls())) {
            return Start.NO_SOULS;
        }
        ACTIVE.put(owner, new Active(owner, nextId++, owner.serverLevel().getGameTime(), holdSeconds, payment.carry()));
        return Start.STARTED;
    }

    static long processId(ServerPlayer owner) {
        var active = ACTIVE.get(owner);
        return active == null ? -1 : active.id;
    }

    static @Nullable OverwriteWire.Process pageProcess(ServerPlayer owner) {
        var active = ACTIVE.get(owner);
        if (active == null) {
            return null;
        }
        long elapsed = elapsedTicks(active);
        return new OverwriteWire.Process(active.id, TheWorldOverHeavenAddon.id("fist_erase"),
                quote(owner, SECOND_COST, active.carry).souls(), (int) (elapsed / TICKS_PER_SECOND),
                active.remainingTicks(elapsed));
    }

    static boolean end(ServerPlayer owner, long id) {
        var active = ACTIVE.get(owner);
        if (active == null || active.id != id) {
            return false;
        }
        finish(active);
        return true;
    }

    static boolean canEraseTarget(StandEntity stand, Entity contact) {
        Entity target = TargetContacts.owner(contact);
        var active = forStrike(stand);
        return active != null && contact.level() == stand.level() && contact.isAlive() && !contact.isSpectator()
                && target != active.owner && target.level() == stand.level()
                && target.isAlive() && !target.isSpectator()
                && !target.getType().is(IMMUNE_ENTITY) && !HostileWrites.hasWholeCorpse(active.owner, target)
                && ERASABLE_LIFE.test(target)
                && !ownProjectile(stand, active.owner, target)
                && !(target instanceof LivingEntity living && StandEntity.isStandAttackInvulnerable(living))
                && target.getSelfAndPassengers().noneMatch(Player.class::isInstance)
                && !ObjectErasure.protectedContents(active.owner, target);
    }

    /** Call at an admitted direct stand strike, before its ordinary damage. True consumes the entity impact. */
    static boolean entityHit(StandEntity stand, @Nullable Entity contact) {
        if (contact == null || !canEraseTarget(stand, contact)) {
            return false;
        }
        Entity target = TargetContacts.owner(contact);
        var active = ACTIVE.get(stand.getUser());
        var being = ConversionService.being(active.owner.serverLevel(), target).filter(RecordView::vessel);
        if (being.isPresent()) {
            active.spare(being.get());
            return true;
        }
        target.ejectPassengers();
        if (target.isVehicle()) {
            return false;
        }
        active = ACTIVE.get(stand.getUser());
        if (active == null || !active.run.take(target)) {
            return false;
        }
        TwohWriteFx.erased(active.owner, target, target.position());
        return true;
    }

    /** True consumes an active fist's block impact even when the erasure is refused. */
    static boolean blockHit(StandEntity stand, BlockPos pos) {
        var active = forStrike(stand);
        if (active == null) {
            return false;
        }
        var level = active.owner.serverLevel();
        long now = level.getGameTime();
        while (!active.erasedBlocks.isEmpty() && active.erasedBlocks.getFirst() <= now - TICKS_PER_SECOND) {
            active.erasedBlocks.removeFirst();
        }
        if (active.erasedBlocks.size() >= BLOCKS_PER_SECOND || EraseProbe.isProbing()
                || level.isOutsideBuildHeight(pos) || !FinishedChunks.isReady(level, pos)
                || !level.getWorldBorder().isWithinBounds(pos)) {
            return true;
        }
        // A walking block that has settled is still the being it is.
        var settled = Walkers.settledAt(level, pos);
        if (settled != null) {
            return entityHit(stand, settled);
        }
        var being = ConversionService.being(level, pos);
        if (being.isPresent()) {
            active.spare(being.get());
            return true;
        }

        var block = level.getBlockState(pos);
        float hardness = block.getDestroySpeed(level, pos);
        if (!block.isAir() && !block.hasBlockEntity() && block.getFluidState().isEmpty() && !block.is(IMMUNE_BLOCK)
                && hardness >= 0 && hardness <= MAX_HARDNESS
                && !StandProof.protects(block.getBlock().asItem().getDefaultInstance())
                && !TwohWorldRuleHooks.deniesBlockChange(level, pos, Denial.BLOCK_BREAK, active.owner)
                && EraseProbe.allows(level, pos, block, active.owner)
                && ACTIVE.get(active.owner) == active && level.getBlockState(pos) == block
                && StandBlockBreaking.hit(level, pos, active.owner)
                && active.run.erase(pos)) {
            active.run.finish();
            active.erasedBlocks.addLast(now);
            TwohWriteFx.erased(active.owner, null, Vec3.atCenterOf(pos));
        }
        return true;
    }

    private static boolean ownProjectile(StandEntity stand, ServerPlayer owner, Entity target) {
        return target instanceof Projectile projectile && (projectile.getOwner() == owner || projectile.getOwner() == stand);
    }

    private static @Nullable Active forStrike(StandEntity stand) {
        if (!(stand.getUser() instanceof ServerPlayer owner) || !stand.isAlive() || stand.level() != owner.level()
                || !owner.server.isSameThread()) {
            return null;
        }
        var active = ACTIVE.get(owner);
        var power = StandPower.get(owner);
        return active != null && power != null && power.getSummonedStandEntity() == stand && advance(active)
                ? active : null;
    }

    private static boolean enabled(ServerPlayer owner) {
        return owner.server.isSameThread() && owner.isAlive() && !owner.isRemoved() && !owner.isSpectator()
                && TwohConfig.enabled() && TheWorldOverHeavenAddon.isTwoh(owner)
                && !TwohConfig.overwriteBlocked(owner.level());
    }

    private static double realmFactor(ServerPlayer owner) {
        return RealmPricing.processFactor(owner);
    }

    private static TwohOvertimePricing.Payment quote(ServerPlayer owner, long price, BigDecimal carry) {
        return TwohOvertimePricing.quote(price, TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER),
                realmFactor(owner), carry);
    }

    private static long elapsedTicks(Active active) {
        return Math.max(0, active.owner.serverLevel().getGameTime() - active.started);
    }

    private static boolean advance(Active active) {
        long elapsed = elapsedTicks(active);
        if (!enabled(active.owner) || elapsed > active.limitTicks()) {
            finish(active);
            return false;
        }
        // The opening debit owns ticks 1 through 20. Renew before the first impact of the next second.
        long requiredSeconds = 1 + Math.max(0, elapsed - 1) / TICKS_PER_SECOND;
        while (active.paidSeconds < requiredSeconds) {
            var payment = quote(active.owner, SECOND_COST, active.carry);
            if (!TwohSoulEnergy.trySpend(active.owner, payment.souls())) {
                finish(active);
                return false;
            }
            active.paidSeconds++;
            active.carry = payment.carry();
        }
        return true;
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        for (var active : List.copyOf(ACTIVE.values())) {
            if (active.owner.level() == level && advance(active) && elapsedTicks(active) >= active.limitTicks()) {
                end(active.owner, active.id);
            }
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) {
            stop(owner);
        }
    }

    private static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) {
            stop(owner);
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) {
            stop(owner);
        }
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.keySet().removeIf(owner -> owner.server == event.getServer());
    }

    private static void stop(ServerPlayer owner) {
        var active = ACTIVE.get(owner);
        if (active != null) {
            finish(active);
        }
    }

    private static void finish(Active active) {
        ACTIVE.remove(active.owner, active);
    }

    private static Predicate<Entity> classifier() {
        try {
            return C11.resolve();
        } catch (NoClassDefFoundError | NoSuchMethodError absent) {
            // The older core supplies no entity-level verdict. Only clear nonliving entities are eligible there.
            return target -> !(target instanceof LivingEntity) && !(target instanceof PartEntity<?>);
        }
    }

    private static final class C11 {
        private static Predicate<Entity> resolve() {
            Function<Entity, LifeClassifier.Verdict> verdict = LifeClassifier::of;
            return target -> switch (verdict.apply(target)) {
                case CONSTRUCT, NOT_LIVING -> true;
                case LIFE, PLAYER, STAND -> false;
            };
        }
    }

    private static final class Active {
        private final ServerPlayer owner;
        private final long id;
        private final long started;
        private final int holdSeconds;
        /** All that these fists erase is one row of his list. */
        private final WriteRun run;
        private final ArrayDeque<Long> erasedBlocks = new ArrayDeque<>(BLOCKS_PER_SECOND);
        private final Set<UUID> spared = new HashSet<>();
        private int paidSeconds = 1;
        private BigDecimal carry;

        private Active(ServerPlayer owner, long id, long started, int holdSeconds, BigDecimal carry) {
            this.owner = owner;
            this.id = id;
            this.started = started;
            this.holdSeconds = holdSeconds;
            this.carry = carry;
            run = new WriteRun(owner, TheWorldOverHeavenAddon.id("fist_erase"), null);
        }

        /** These fists erase only what is not alive, and this thing is. He is told once, not at every blow. */
        private void spare(RecordView being) {
            if (spared.add(being.subject())) {
                owner.displayClientMessage(Component.translatable("overwrite.rotp_twoh.state.being_inside"), true);
            }
        }

        private long limitTicks() {
            int cap = TwohConfig.value(TwohConfig.FIST_ERASE_MAX_SECONDS);
            return (long) TICKS_PER_SECOND * (holdSeconds == 0 ? cap : Math.min(holdSeconds, cap));
        }

        private long remainingTicks(long elapsed) {
            return holdSeconds == 0 ? -1 : Math.max(0, limitTicks() - elapsed);
        }
    }
}
