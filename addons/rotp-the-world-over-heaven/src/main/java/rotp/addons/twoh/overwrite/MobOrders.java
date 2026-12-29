package rotp.addons.twoh.overwrite;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Written orders on bodies that ask neither their goals nor {@link Mob#getTarget()}, as most bosses do. */
public final class MobOrders {
    /** How far a body can get by rounding alone, in blocks. */
    private static final double SLACK = 1.0E-3;
    private static final Map<Mob, Held> HELD = new WeakHashMap<>();
    /** How held bodies stood when a creature that may place them began its tick. */
    private static final Map<Mob, Map<Mob, Held>> LED = new WeakHashMap<>();

    private MobOrders() {}

    static void register(IEventBus gameBus) {
        gameBus.addListener(MobOrders::onJoin);
        gameBus.addListener(MobOrders::onExplosion);
        gameBus.addListener(MobOrders::onLeaderTick);
        gameBus.addListener(MobOrders::onTickEnd);
        gameBus.addListener(ServerStoppedEvent.class, event -> {
            LED.clear();
            HELD.clear();
        });
    }

    /** Pacified, or forbidden to attack. */
    public static boolean calm(@Nullable Entity entity) {
        if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel)) return false;
        var records = OverwriteStates.records(mob);
        if (records.isEmpty() || !LivingOverwriteHandlers.enforcing()) return false;
        for (var record : records) {
            if ((record.handler() == Handler.WILL_PACIFY
                    || record.handler() == Handler.WILL_FORBID && record.option().equals("attack"))
                    && OverwriteStates.active(mob, record)) {
                return true;
            }
        }
        return false;
    }

    /** Forbidden to move, or stopped: it goes nowhere by itself. What others do to it still moves it. */
    public static boolean stays(LivingEntity body) {
        return body.level() instanceof ServerLevel && LivingOverwriteHandlers.enforcing()
                && OverwriteStates.records(body).stream().anyMatch(record -> (record.handler() == Handler.WILL_STOP
                        || record.handler() == Handler.WILL_FORBID && record.option().equals("move"))
                        && OverwriteStates.active(body, record));
    }

    /** The dragon flies by its phases and never runs a goal; neither it nor the Wither ever jumps. */
    public static boolean canObey(LivingEntity target, Handler handler, String option) {
        return switch (handler) {
            case WILL_ALLY, WILL_ENRAGE -> !(target instanceof EnderDragon);
            case WILL_FORBID -> !option.equals("jump") || !(target instanceof EnderDragon || target instanceof WitherBoss);
            default -> true;
        };
    }

    static void tick(Mob mob) {
        if (OverwriteStates.records(mob).isEmpty()) {
            HELD.remove(mob);
            return;
        }
        if (calm(mob)) quiet(mob);
        if (stays(mob)) {
            HELD.put(mob, new Held(mob));
        } else {
            HELD.remove(mob);
        }
    }

    private static void quiet(Mob mob) {
        if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
            mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
        if (mob instanceof WitherBoss wither) {
            for (int head = 0; head < 3; head++) wither.setAlternativeTarget(head, 0);
        }
        if (mob instanceof EnderDragon dragon) {
            // A destroyed crystal starts the strafe without asking for a target.
            var phases = dragon.getPhaseManager();
            var phase = phases.getCurrentPhase().getPhase();
            if (phase == EnderDragonPhase.STRAFE_PLAYER || phase == EnderDragonPhase.CHARGING_PLAYER) {
                phases.setPhase(EnderDragonPhase.HOLDING_PATTERN);
            } else if (phase == EnderDragonPhase.SITTING_ATTACKING || phase == EnderDragonPhase.SITTING_FLAMING) {
                phases.setPhase(EnderDragonPhase.SITTING_SCANNING);
            }
        }
    }

    /**
     * What the body did to its place and its motion since its tick began is taken back; pushes, gravity and water stay, and
     * they alone may carry it on.
     */
    public static void travel(LivingEntity body, Vec3 input, Consumer<Vec3> travel) {
        // Entities compare by id: the client's copy would find the server's entry. Its thread may not even ask a WeakHashMap for its size.
        Held held = body.level().isClientSide || HELD.isEmpty() || !(body instanceof Mob) || !body.isAlive() ? null : HELD.get(body);
        if (held == null) {
            travel.accept(input);
            return;
        }
        held.putBack(body);
        still(body, held.velocity);
        Vec3 motion = body.getDeltaMovement();
        travel.accept(Vec3.ZERO);
        held.travelled = true;
        if (carried(body, body.position().subtract(held.place), motion)) {
            held.place = body.position();
            held.velocity = body.getDeltaMovement();
        }
    }

    private static boolean carried(LivingEntity body, Vec3 way, Vec3 motion) {
        return way.horizontalDistance() <= motion.horizontalDistance() + SLACK
                && way.y <= Math.max(motion.y, 0) + body.maxUpStep() + SLACK
                && way.y >= Math.min(motion.y, 0) - body.getGravity() - SLACK;
    }

    /** Bodies that set their place themselves, or teleport, do it here at the latest; many never travel at all. */
    private static void onTickEnd(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || HELD.isEmpty() && LED.isEmpty()) return;
        Held held = HELD.get(mob);
        if (held != null && mob.isAlive()) {
            held.putBack(mob);
            if (held.travelled) still(mob, held.velocity);
            else mob.setDeltaMovement(Vec3.ZERO);
        }
        var led = LED.remove(mob);
        if (led != null) led.forEach(MobOrders::putBackLed);
    }

    /** Some bosses are several creatures, and one of them places the others in its own tick. */
    private static void onLeaderTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob leader) || leader.level().isClientSide || HELD.isEmpty()) return;
        String mod = mod(leader);
        if (mod.equals(ResourceLocation.DEFAULT_NAMESPACE)) return;
        var led = new HashMap<Mob, Held>();
        for (Mob body : HELD.keySet()) {
            if (body != leader && body.level() == leader.level() && mod(body).equals(mod)) led.put(body, new Held(body));
        }
        if (!led.isEmpty()) LED.put(leader, led);
    }

    private static void putBackLed(Mob body, Held held) {
        if (body.isAlive() && stays(body)) {
            held.putBack(body);
            body.setDeltaMovement(held.velocity);
        }
    }

    private static String mod(Mob mob) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace();
    }

    private static void still(LivingEntity body, Vec3 before) {
        double y = body.getDeltaMovement().y;
        if (!body.isInWater() && !body.isInFluidType()) y = Mth.clamp(y, before.y, Math.max(before.y, 0));
        body.setDeltaMovement(before.x, y, before.z);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() && event.getEntity() instanceof Projectile shot && calm(shot.getOwner())) {
            event.setCanceled(true);
        }
    }

    private static void onExplosion(ExplosionEvent.Start event) {
        if (calm(event.getExplosion().getDirectSourceEntity()) || calm(event.getExplosion().getIndirectSourceEntity())) {
            event.setCanceled(true);
        }
    }

    private static final class Held {
        private final BodyPlace start;
        private Vec3 place;
        private Vec3 velocity;
        private boolean travelled;

        private Held(Mob body) {
            start = BodyPlace.of(body);
            place = body.position();
            velocity = body.getDeltaMovement();
        }

        private void putBack(LivingEntity body) {
            // Its seat places a rider.
            if (!body.isPassenger() && !body.position().equals(place)) start.putBack(body, place);
        }
    }
}
