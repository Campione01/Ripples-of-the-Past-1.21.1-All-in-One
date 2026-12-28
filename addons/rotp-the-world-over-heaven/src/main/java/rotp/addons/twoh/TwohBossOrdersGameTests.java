package rotp.addons.twoh;

import java.util.List;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.powersystem.PowerClass;

/** Orders on bodies that never ask their goals or {@link Mob#getTarget()}. Every body is ticked here, never by the level. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBossOrdersGameTests {
    private static final String BATCH = "twoh_boss_orders";
    private static final long SOULS = 20_000;

    private TwohBossOrdersGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aPacifiedDragonLeavesEveryoneAlone(GameTestHelper helper) {
        calmDragon(helper, "will_pacify", "");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aDragonForbiddenToAttackLeavesEveryoneAlone(GameTestHelper helper) {
        calmDragon(helper, "will_forbid", "attack");
    }

    private static void calmDragon(GameTestHelper helper, String operation, String option) {
        var writer = writer(helper);
        var dragon = (EnderDragon) helper.spawn(EntityType.ENDER_DRAGON, new BlockPos(1, 5, 1));
        var cow = helper.spawn(EntityType.COW, new BlockPos(1, 5, 1));
        try {
            helper.assertTrue(TargetingConditions.forCombat().range(64).ignoreLineOfSight().test(dragon, cow)
                    && wingsThrow(dragon, cow), "The fixture's dragon leaves the cow alone by itself");

            write(helper, writer, dragon, operation, option);
            helper.assertTrue(!TargetingConditions.forCombat().range(64).ignoreLineOfSight().test(dragon, cow),
                    "The calmed dragon still picks its victims");
            helper.assertTrue(!wingsThrow(dragon, cow), "The calmed dragon's wings still throw the cow");
            for (var phase : List.of(EnderDragonPhase.STRAFE_PLAYER, EnderDragonPhase.CHARGING_PLAYER,
                    EnderDragonPhase.SITTING_ATTACKING, EnderDragonPhase.SITTING_FLAMING)) {
                dragon.getPhaseManager().setPhase(phase);
                EventHooks.fireEntityTickPre(dragon);
                helper.assertTrue(dragon.getPhaseManager().getCurrentPhase().getPhase() != phase,
                        "The calmed dragon goes on with " + phase);
            }
        } finally {
            dragon.discard();
            cow.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatADragonCannotDoIsRefusedForNothing(GameTestHelper helper) {
        var writer = writer(helper);
        var dragon = (EnderDragon) helper.spawn(EntityType.ENDER_DRAGON, new BlockPos(1, 5, 1));
        try {
            for (var order : List.of(order("will_ally", ""), order("will_enrage", ""), order("will_forbid", "jump"))) {
                refused(helper, writer, dragon, order);
            }
            helper.assertTrue(!LivingOverwriteHandlers.bondRevived(writer, dragon) && OverwriteStates.records(dragon).isEmpty(),
                    "A revived dragon became an ally");
        } finally {
            dragon.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        var wither = helper.spawn(EntityType.WITHER, new BlockPos(1, 3, 1));
        try {
            refused(helper, writer, wither, order("will_forbid", "jump"));
        } finally {
            wither.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCalmedWitherStopsShootingWithEveryHead(GameTestHelper helper) {
        var writer = writer(helper);
        var wither = helper.spawn(EntityType.WITHER, new BlockPos(1, 2, 1));
        var cow = helper.spawn(EntityType.COW, new BlockPos(5, 2, 1));
        try {
            wither.setAlternativeTarget(1, cow.getId());
            wither.setAlternativeTarget(2, cow.getId());
            for (int tick = 0; tick < 30; tick++) tick(wither);
            helper.assertTrue(shots(wither) > 0, "The fixture's Wither does not shoot by itself");

            write(helper, writer, wither, "will_pacify", "");
            for (int head = 0; head < 3; head++) wither.setAlternativeTarget(head, cow.getId());
            // Past the 15 idle rounds after which a side head shoots at a random place.
            for (int tick = 0; tick < 400; tick++) tick(wither);
            helper.assertValueEqual(shots(wither), 0, "The skulls of a calmed Wither");
            wither.performRangedAttack(cow, 1);
            helper.assertValueEqual(shots(wither), 0, "The middle head's skulls of a calmed Wither");
        } finally {
            shots(wither);
            wither.discard();
            cow.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWitherForbiddenToMoveStaysWhereItIs(GameTestHelper helper) {
        var writer = writer(helper);
        var wither = helper.spawn(EntityType.WITHER, new BlockPos(1, 2, 1));
        var cow = helper.spawn(EntityType.COW, new BlockPos(1, 8, 9));
        try {
            helper.assertTrue(flight(wither, cow) > 2, "The fixture's Wither does not fly to its victim by itself");
            wither.setDeltaMovement(Vec3.ZERO);
            write(helper, writer, wither, "will_forbid", "move");
            double flown = flight(wither, cow);
            helper.assertTrue(flown < 0.05, "The Wither forbidden to move flew " + flown + " blocks");
        } finally {
            shots(wither);
            wither.discard();
            cow.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aDragonForbiddenToMoveStaysWhereItIs(GameTestHelper helper) {
        var writer = writer(helper);
        // High above everything its wings could break.
        var dragon = (EnderDragon) helper.spawn(EntityType.ENDER_DRAGON, new BlockPos(1, 60, 1));
        try {
            helper.assertTrue(charge(dragon) > 1, "The fixture's dragon hovers by itself");
            write(helper, writer, dragon, "will_forbid", "move");
            helper.assertTrue(charge(dragon) == 0 && dragon.getDeltaMovement().equals(Vec3.ZERO),
                    "The dragon forbidden to move flew to " + dragon.position());
        } finally {
            dragon.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    /** How far it gets in a second of a charge. */
    private static double charge(EnderDragon dragon) {
        Vec3 start = dragon.position();
        dragon.getPhaseManager().setPhase(EnderDragonPhase.CHARGING_PLAYER);
        dragon.getPhaseManager().getPhase(EnderDragonPhase.CHARGING_PLAYER).setTarget(start.add(0, 0, 40));
        for (int tick = 0; tick < 20; tick++) tick(dragon);
        return dragon.position().distanceTo(start);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBodyThatSetsItsOwnPlaceIsHeldWithItsParts(GameTestHelper helper) {
        var writer = writer(helper);
        var body = new SelfPlacing(helper.getLevel());
        body.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.assertTrue(helper.getLevel().addFreshEntity(body), "The fixture's body did not join");
        try {
            Vec3 start = body.position();
            tick(body);
            helper.assertTrue(body.position().distanceTo(start) > 0.4, "The fixture's body rests by itself");

            write(helper, writer, body, "will_forbid", "move");
            start = body.position();
            for (int tick = 0; tick < 3; tick++) tick(body);
            stands(helper, body, start, "forbidden to move");
            helper.assertTrue(!body.randomTeleport(start.x + 2, start.y, start.z, false) && body.position().equals(start),
                    "Forbidden to move, it teleports to " + body.position());
            OverwriteStates.restore(body, OverwriteStates.records(body).getFirst().id());

            write(helper, writer, body, "pos_anchor", "");
            for (int tick = 0; tick < 20; tick++) tick(body);
            Vec3 edge = body.position();
            helper.assertTrue(edge.distanceTo(start) > 5 && edge.distanceTo(start) <= 6, "It got to " + edge + " from " + start);
            tick(body);
            stands(helper, body, edge, "at the edge of its range");

            body.setPos(edge.add(40, 0, 0));
            body.move(MoverType.SELF, new Vec3(1, 0, 0));
            helper.assertValueEqual(body.position(), edge.add(40, 0, 0), "Where a step away from its range leaves it");
            body.move(MoverType.SELF, new Vec3(-1, 0, 0));
            helper.assertTrue(Math.abs(body.getX() - edge.x - 39) < 0.01, "One step back took it to " + body.position());
            tick(body);
            stands(helper, body, edge, "put outside its range");
        } finally {
            body.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    private static void stands(GameTestHelper helper, SelfPlacing body, Vec3 place, String what) {
        helper.assertTrue(body.position().distanceTo(place) < 1.0E-6 && body.getDeltaMovement().equals(Vec3.ZERO)
                && body.tail.position().distanceTo(place.add(SelfPlacing.TAIL)) < 1.0E-6, "The body " + what + " belongs at " + place
                + " and is at " + body.position() + ", its tail at " + body.tail.position() + ", its speed " + body.getDeltaMovement());
    }

    /** Never travels, as some bosses of other mods: it sets its place, and its part's around it. */
    private static final class SelfPlacing extends Zombie {
        private static final Vec3 TAIL = new Vec3(-2, 1, 0);
        private final Tail tail = new Tail(this);

        private SelfPlacing(Level level) {
            super(EntityType.ZOMBIE, level);
        }

        @Override
        public void tick() {
            setDeltaMovement(0.5, 0.1, 0);
            setPos(position().add(getDeltaMovement()));
            tail.setPos(position().add(TAIL));
        }

        @Override
        public boolean isMultipartEntity() {
            return true;
        }

        @Override
        public PartEntity<?>[] getParts() {
            // The level asks while the body itself is still being made.
            return tail == null ? new PartEntity<?>[0] : new PartEntity<?>[] {tail};
        }
    }

    private static final class Tail extends PartEntity<Zombie> {
        private Tail(Zombie body) {
            super(body);
        }

        @Override
        protected void defineSynchedData(SynchedEntityData.Builder data) {}

        @Override
        protected void readAdditionalSaveData(CompoundTag tag) {}

        @Override
        protected void addAdditionalSaveData(CompoundTag tag) {}
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBodyThatMovesAndShootsByItselfObeysToo(GameTestHelper helper) {
        var writer = writer(helper);
        var level = helper.getLevel();
        var body = new Zombie(EntityType.ZOMBIE, level) {
            @Override
            public void tick() {
                setDeltaMovement(getDeltaMovement().add(0.2, 0.1, 0));
                var shot = new Snowball(level(), this);
                level().addFreshEntity(shot);
                super.tick();
            }

            @Override
            public void aiStep() {
                setDeltaMovement(getDeltaMovement().add(0.2, 0.1, 0));
                super.aiStep();
                setDeltaMovement(getDeltaMovement().add(0.2, 0.1, 0));
            }
        };
        body.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.assertTrue(level.addFreshEntity(body), "The fixture's body did not join");
        try {
            Vec3 start = body.position();
            for (int tick = 0; tick < 5; tick++) tick(body);
            helper.assertTrue(body.position().distanceTo(start) > 1 && shots(body) == 5, "The fixture's body rests by itself");

            write(helper, writer, body, "will_forbid", "attack");
            for (int tick = 0; tick < 5; tick++) tick(body);
            helper.assertValueEqual(shots(body), 0, "What a body forbidden to attack shoots");

            write(helper, writer, body, "will_forbid", "move");
            body.setDeltaMovement(Vec3.ZERO);
            start = body.position();
            for (int tick = 0; tick < 20; tick++) tick(body);
            helper.assertTrue(body.position().subtract(start).horizontalDistance() < 0.05 && body.getY() <= start.y + 0.05,
                    "The body moved from " + start + " to " + body.position());

            // A push is no motion of its own.
            body.setDeltaMovement(0.4, 0, 0);
            tick(body);
            helper.assertTrue(body.getX() > start.x + 0.3, "The held body cannot be pushed: " + body.position());
        } finally {
            shots(body);
            body.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCalmedWardenIsAngryAtNobody(GameTestHelper helper) {
        var writer = writer(helper);
        var warden = Objects.requireNonNull(helper.spawn(EntityType.WARDEN, new BlockPos(1, 2, 1)));
        var cow = helper.spawn(EntityType.COW, new BlockPos(3, 2, 1));
        try {
            helper.assertTrue(warden.canTargetEntity(cow), "The fixture's Warden ignores the cow by itself");
            write(helper, writer, warden, "will_pacify", "");
            helper.assertTrue(!warden.canTargetEntity(cow), "The calmed Warden still hunts the cow");
        } finally {
            warden.discard();
            cow.discard();
            TwohOverwriteRuntime.clear(writer);
        }
        helper.succeed();
    }

    private static boolean wingsThrow(EnderDragon dragon, LivingEntity victim) {
        victim.setPos(dragon.position().add(-3, 0, 0));
        victim.setDeltaMovement(Vec3.ZERO);
        dragon.hurtTime = 0;
        dragon.aiStep();
        return victim.getDeltaMovement().lengthSqr() > 0.01;
    }

    private static double flight(Mob mob, LivingEntity victim) {
        Vec3 start = mob.position();
        for (int tick = 0; tick < 20; tick++) {
            mob.setTarget(victim);
            tick(mob);
        }
        return Math.max(mob.position().subtract(start).horizontalDistance(), mob.getY() - start.y);
    }

    private static void tick(Mob mob) {
        mob.tickCount++;
        if (!EventHooks.fireEntityTickPre(mob).isCanceled()) {
            mob.tick();
            EventHooks.fireEntityTickPost(mob);
        }
    }

    /** Counts the body's shots and takes them out of the level before they fly. */
    private static int shots(Entity owner) {
        var shots = owner.level().getEntitiesOfClass(Projectile.class, owner.getBoundingBox().inflate(48),
                shot -> shot.getOwner() == owner);
        shots.forEach(Entity::discard);
        return shots.size();
    }

    private static TwohOverwriteOrder order(String operation, String option) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.CROSSHAIR, 0, "", option, false, null);
    }

    private static void refused(GameTestHelper helper, TwohMockPlayer writer, Mob target, TwohOverwriteOrder order) {
        String what = order.id().getPath() + " " + order.option() + " on " + target.getType();
        var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
        helper.assertValueEqual(TwohOverwriteChecks.check(writer, bound, order).code(), Code.WRONG_TARGET, what);
        TwohSoulEnergy.set(writer, SOULS);
        var result = TwohOverwriteWrites.write(writer, bound, new TargetRef(TargetKind.CROSSHAIR, -1), order);
        helper.assertTrue(result.code() != ResultCode.SUCCESS && TwohSoulEnergy.get(writer) == SOULS
                && OverwriteStates.records(target).isEmpty(), what + ": " + result);
    }

    private static void write(GameTestHelper helper, TwohMockPlayer writer, Mob target, String operation, String option) {
        TwohSoulEnergy.set(writer, SOULS);
        var result = TwohOverwriteWrites.write(writer, new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false),
                new TargetRef(TargetKind.CROSSHAIR, -1), order(operation, option));
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, operation + " " + option);
    }

    private static TwohMockPlayer writer(GameTestHelper helper) {
        var writer = new TwohMockPlayer(helper, packet -> {});
        NetworkRegistry.configureMockConnection(writer.connection.getConnection());
        helper.getLevel().addNewPlayer(writer);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(writer);
        power.setStand(stand);
        helper.assertTrue(stand.summon(writer, power), "Could not summon the Stand");
        return writer;
    }
}
