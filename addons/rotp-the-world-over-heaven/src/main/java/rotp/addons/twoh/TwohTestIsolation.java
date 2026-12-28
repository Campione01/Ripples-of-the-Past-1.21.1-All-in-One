package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Keeps creatures from outside one GameTest away from that test's users and targets. The test grid is never cleared,
 * so mobs left by earlier tests (some of them given Stands at spawn) still roam beside later ones, hunt a survival
 * user, answer a hit from an area attack, or stand in an attack's way.
 * <p>
 * Anything but a player that came into the world before this test's batch and stands near a guarded creature is
 * cleared away when the creature is guarded and again every tick. A guarded creature also takes no damage, no target lock and no effect from a creature that
 * is not one of the test's own members, nor owned by one through a Stand, a projectile or a tamed bond. Attacks
 * without a creature behind them (the world, an ownerless effect) still land, and so do a player's: the GameTest
 * server has no players but the tests' own.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohTestIsolation implements GameTestListener {
    private static final double SWEEP_RADIUS = 24;
    /** Tests of one batch start up to the 20-tick chunk wait apart; a creature older than this predates the batch. */
    private static final long BATCH_SPREAD = 40;
    private static final Map<UUID, Long> FIRST_JOINED = new HashMap<>();
    private static final Map<GameTestInfo, TwohTestIsolation> ACTIVE = new IdentityHashMap<>();
    private static boolean listening;

    private final long batchStart;
    private final Set<UUID> members = new HashSet<>();
    private final Set<UUID> guarded = new HashSet<>();
    private final List<LivingEntity> watched = new ArrayList<>();

    private TwohTestIsolation(long batchStart) {
        this.batchStart = batchStart;
    }

    public static TwohTestIsolation of(GameTestHelper helper) {
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, TwohTestIsolation::onDamage);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, TwohTestIsolation::onTarget);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, TwohTestIsolation::onEffect);
            NeoForge.EVENT_BUS.addListener(TwohTestIsolation::onTick);
        }
        return ACTIVE.computeIfAbsent(helper.testInfo, info -> {
            var isolation = new TwohTestIsolation(helper.getLevel().getGameTime() - helper.getTick() - BATCH_SPREAD);
            info.addListener(isolation);
            return isolation;
        });
    }

    /** Shields these creatures from outsiders and clears leftovers around them; they also count as the test's own. */
    public TwohTestIsolation guard(LivingEntity... entities) {
        for (var entity : entities) {
            guarded.add(entity.getUUID());
            members.add(entity.getUUID());
            watched.add(entity);
            sweepAround(entity);
        }
        return this;
    }

    /** Marks creatures the test itself sets on its guarded ones, so their attacks still land. */
    public TwohTestIsolation allow(Entity... entities) {
        for (var entity : entities) {
            members.add(entity.getUUID());
        }
        return this;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && GameTestHooks.isGametestServer()) {
            FIRST_JOINED.putIfAbsent(event.getEntity().getUUID(), event.getLevel().getGameTime());
        }
    }

    private boolean isLeftover(Entity entity) {
        Long joined = FIRST_JOINED.get(entity.getUUID());
        return !(entity instanceof Player) && !members.contains(entity.getUUID()) && (joined == null || joined < batchStart);
    }

    private void sweepAround(LivingEntity entity) {
        if (!entity.isRemoved() && entity.level() instanceof ServerLevel level) {
            for (var leftover : level.getEntities((Entity) null, entity.getBoundingBox().inflate(SWEEP_RADIUS), this::isLeftover)) {
                leftover.discard();
            }
        }
    }

    private boolean shuts(LivingEntity victim, @Nullable Entity actor) {
        if (actor == null || !guarded.contains(victim.getUUID())) {
            return false;
        }
        Entity link = actor;
        for (int depth = 0; link != null && depth < 8; depth++) {
            if (members.contains(link.getUUID()) || link instanceof Player) {
                return false;
            }
            Entity owner = link instanceof StandEntity stand ? stand.getUser()
                    : link instanceof TraceableEntity traced ? traced.getOwner()
                    : link instanceof OwnableEntity tamed ? tamed.getOwner() : null;
            if (owner == null || owner == link) {
                return link instanceof LivingEntity;
            }
            link = owner;
        }
        return true;
    }

    private static boolean shut(LivingEntity victim, @Nullable Entity actor) {
        for (var isolation : List.copyOf(ACTIVE.values())) {
            if (isolation.shuts(victim, actor)) {
                return true;
            }
        }
        return false;
    }

    private static void onTick(ServerTickEvent.Pre event) {
        for (var isolation : List.copyOf(ACTIVE.values())) {
            List.copyOf(isolation.watched).forEach(isolation::sweepAround);
        }
    }

    private static void onDamage(LivingIncomingDamageEvent event) {
        var source = event.getSource();
        if (shut(event.getEntity(), source.getEntity() != null ? source.getEntity() : source.getDirectEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onTarget(LivingChangeTargetEvent event) {
        var target = event.getNewAboutToBeSetTarget();
        if (target != null && shut(target, event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onEffect(MobEffectEvent.Applicable event) {
        if (shut(event.getEntity(), event.getEffectSource())) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private void close(GameTestInfo test) {
        ACTIVE.remove(test);
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(test); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(test); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
}
