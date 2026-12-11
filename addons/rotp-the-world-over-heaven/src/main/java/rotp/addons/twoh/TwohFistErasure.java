package rotp.addons.twoh;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import rotp.addons.twoh.net.TwohOvertimePayload;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

final class TwohFistErasure {
    private static final int TICKS_PER_SECOND = 20;
    private static final int BLOCKS_PER_SECOND = 16;
    private static final double MAX_HARDNESS = 50;
    private static final long OPENING_COST = 100;
    private static final long SECOND_COST = 20;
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
        bus.addListener(EventPriority.LOWEST, TwohFistErasure::onDeath);
        bus.addListener(TwohFistErasure::onServerStopping);
    }

    static long openingCost(ServerPlayer owner) {
        return quote(owner, OPENING_COST, BigDecimal.ZERO).souls();
    }

    static Start start(ServerPlayer owner) {
        if (!enabled(owner)) {
            return Start.DISABLED;
        }
        if (ACTIVE.containsKey(owner)) {
            return Start.ALREADY_RUNNING;
        }
        var payment = quote(owner, OPENING_COST, BigDecimal.ZERO);
        if (!TwohSoulEnergy.trySpend(owner, payment.souls())) {
            return Start.NO_SOULS;
        }
        var active = new Active(owner, nextId++, owner.serverLevel().getGameTime(), payment.carry());
        ACTIVE.put(owner, active);
        publish(active, true);
        TwohPayloads.syncOverwrites(owner);
        return Start.STARTED;
    }

    static long processId(ServerPlayer owner) {
        var active = ACTIVE.get(owner);
        return active == null ? -1 : active.id;
    }

    static long drainPerSecond(ServerPlayer owner) {
        var active = ACTIVE.get(owner);
        return active == null ? 0 : quote(owner, SECOND_COST, active.carry).souls();
    }

    static @Nullable OverwriteWire.Process pageProcess(ServerPlayer owner) {
        var active = ACTIVE.get(owner);
        return active == null ? null : new OverwriteWire.Process(active.id, TheWorldOverHeavenAddon.id("fist_erase"),
                quote(owner, SECOND_COST, active.carry).souls(), (int) (elapsedTicks(active) / TICKS_PER_SECOND));
    }

    static boolean end(ServerPlayer owner, long id) {
        var active = ACTIVE.get(owner);
        if (active == null || active.id != id) {
            return false;
        }
        finish(active);
        return true;
    }

    static boolean canEraseTarget(StandEntity stand, Entity target) {
        var active = forStrike(stand);
        return active != null && target != active.owner && target.level() == stand.level()
                && target.isAlive() && !target.isSpectator()
                && !target.getType().is(IMMUNE_ENTITY) && ERASABLE_LIFE.test(target)
                && !ownProjectile(stand, active.owner, target)
                && !(target instanceof LivingEntity living && StandEntity.isStandAttackInvulnerable(living))
                && target.getSelfAndPassengers().noneMatch(Player.class::isInstance)
                && !StandProof.carriesProtected(target);
    }

    /** Call at an admitted direct stand strike, before its ordinary damage. True consumes the entity impact. */
    static boolean entityHit(StandEntity stand, @Nullable Entity target) {
        if (target == null || !canEraseTarget(stand, target)) {
            return false;
        }
        target.ejectPassengers();
        if (target.isVehicle()) {
            return false;
        }
        target.discard();
        return target.isRemoved();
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
                || level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)
                || !level.getWorldBorder().isWithinBounds(pos)) {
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
                && SilentBlocks.set(level, pos, Blocks.AIR.defaultBlockState())) {
            active.erasedBlocks.addLast(now);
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
                && !TwohConfig.value(TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS)
                        .contains(owner.level().dimension().location().toString());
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

    private static long capTicks() {
        return TICKS_PER_SECOND * (long) TwohConfig.value(TwohConfig.FIST_ERASE_MAX_SECONDS);
    }

    private static boolean advance(Active active) {
        long elapsed = elapsedTicks(active);
        if (!enabled(active.owner) || elapsed > capTicks()) {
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
            publish(active, true);
        }
        return true;
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        for (var active : List.copyOf(ACTIVE.values())) {
            if (active.owner.level() == level && advance(active) && elapsedTicks(active) >= capTicks()) {
                finish(active);
            }
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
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
        if (ACTIVE.remove(active.owner, active)) {
            publish(active, false);
            TwohPayloads.syncOverwrites(active.owner);
        }
    }

    private static void publish(Active process, boolean active) {
        var owner = process.owner;
        int seconds = (int) (Math.min(elapsedTicks(process), capTicks()) / TICKS_PER_SECOND);
        TwohPayloads.sendOvertime(owner, new TwohOvertimePayload(TwohOvertimePayload.Kind.FIST_ERASE, active,
                seconds, active ? quote(owner, SECOND_COST, process.carry).souls() : 0,
                0, 0, active && realmFactor(owner) < 1.0, TwohSoulEnergy.get(owner), 0));
        TwohSoulEnergy.sync(owner);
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
        private final ArrayDeque<Long> erasedBlocks = new ArrayDeque<>(BLOCKS_PER_SECOND);
        private int paidSeconds = 1;
        private BigDecimal carry;

        private Active(ServerPlayer owner, long id, long started, BigDecimal carry) {
            this.owner = owner;
            this.id = id;
            this.started = started;
            this.carry = carry;
        }
    }
}
