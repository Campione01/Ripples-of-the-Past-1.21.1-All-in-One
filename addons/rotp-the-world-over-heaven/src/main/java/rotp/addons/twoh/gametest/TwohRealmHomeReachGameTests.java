package rotp.addons.twoh;

import java.io.IOException;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * G6-D12 (12-03): in the user's own realm The World Over Heaven's reach is unbound and every attack steps the Stand in
 * front of its target (DESIGN-overwrite-v2 L111; rows TW-RB-2, TW-RF6). A punch aimed at a pig 10 or 30 blocks away
 * in the realm puts the Stand at the pig in the same tick (RealmService.blink, which sends the BLINK cue for the
 * slits, trail and ring), keeps it there and hurts the pig; out of the realm a punch at a pig past the core's
 * farthest reach for The World Over Heaven is a miss and the Stand stays at its user. Owner 12-17 (full strength 12,
 * farthest 20) replaced the 12-03 miss at 10 blocks, written under the old 6/12 and the max range 10 gate. The mock
 * player negotiates no payload channels, so the cue itself is the client contract's and the live check's.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmHomeReachGameTests {
    private static final double AT_TARGET = 3.0;

    private TwohRealmHomeReachGameTests() {}

    @GameTest(template = "empty", batch = "twoh_d12_realm_reach", timeoutTicks = 300)
    public static void d12RealmPunchStepsToAPigTenAway(GameTestHelper helper) throws IOException {
        inRealm(helper, 10);
    }

    @GameTest(template = "empty", batch = "twoh_d12_realm_reach", timeoutTicks = 300)
    public static void d12RealmPunchStepsToAPigThirtyAway(GameTestHelper helper) throws IOException {
        inRealm(helper, 30);
    }

    /**
     * As it went live on 12-03 (the Stand stayed at its user while the widened reach still hurt the pig): the caster
     * falls to the realm's floor and ticks as a connected player does, his own tick after the levels' (a mock player's
     * connection never ticks him); the pig stands on the floor 10 blocks off and the caster looks at it. The punch must
     * put the Stand at the pig and keep it there through the caster's ticks.
     */
    @GameTest(template = "empty", batch = "twoh_d12_realm_reach", timeoutTicks = 300)
    public static void d12AsLiveAPunchAtAPigOnTheFloorStepsAndHolds(GameTestHelper helper) throws IOException {
        asLive(helper, false);
    }

    /** The same with the barrage a held left button gives: the Stand stays at the pig while the barrage lasts. */
    @GameTest(template = "empty", batch = "twoh_d12_realm_reach", timeoutTicks = 300)
    public static void d12AsLiveABarrageAtAPigOnTheFloorStepsAndHolds(GameTestHelper helper) throws IOException {
        asLive(helper, true);
    }

    private static void asLive(GameTestHelper helper, boolean barrage) throws IOException {
        ServerLevel heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var caster = new TwohMockPlayer(helper);
        caster.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        caster.setYRot(-90);
        caster.setYHeadRot(-90);
        helper.getLevel().addNewPlayer(caster);
        stand(helper, caster);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 60) && caster.level() == heaven, "D12_LIVE_SEND");
        helper.onEachTick(() -> {
            if (!caster.isRemoved()) caster.doTick();
        });
        Pig[] pig = new Pig[1];
        var sight = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(caster.onGround(), "D12_LIVE_CASTER_NOT_ON_THE_FLOOR " + caster.position());
            var p = EntityType.PIG.create(heaven);
            helper.assertTrue(p != null, "D12 could not make a pig");
            Vec3 at = caster.position().add(Vec3.directionFromRotation(0, caster.getYRot()).scale(10));
            sight.addAll(forceSight(heaven, caster.getEyePosition(), at));
            p.moveTo(at.x, at.y, at.z, caster.getYRot() + 180, 0);
            p.removeFreeWill();
            var health = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if (health != null) health.setBaseValue(1000);
            p.setHealth(1000);
            helper.assertTrue(heaven.addFreshEntity(p), "D12 could not add the pig");
            pig[0] = p;
        });
        helper.runAfterDelay(10, () -> whenVisible(helper, heaven, pig[0], 120, () -> {
            caster.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                    pig[0].getBoundingBox().getCenter());
            var stand = (StandEntity) PowerClass.STAND.get(caster).getSummonedStandEntity();
            if (barrage) {
                var ability = PowerClass.STAND.get(caster).getMoveset().getAbility("barrage");
                helper.assertTrue(ability != null && rotp.core.powersystem.ability.input.AbilityInput.keyPressMob(ability,
                        caster, null, InputMethod.HOLD) != null, "D12_LIVE_BARRAGE_NOT_PRESSED");
                for (int tick : new int[] {6, 10}) {
                    helper.runAfterDelay(tick, () -> helper.assertTrue(stand.distanceTo(pig[0]) < AT_TARGET,
                            "D12_LIVE_BARRAGE_NOT_HELD_AT_TICK_" + tick + " " + stand.distanceTo(pig[0]) + " stand " + stand.position()));
                }
            } else {
                punch(helper, caster);
            }
            helper.assertTrue(stand.distanceTo(pig[0]) < AT_TARGET, "D12_LIVE_NO_INSTANT_STEP " + stand.distanceTo(pig[0])
                    + " stand " + stand.position() + " pig " + pig[0].position());
            helper.runAfterDelay(1, () -> helper.assertTrue(stand.distanceTo(pig[0]) < AT_TARGET,
                    "D12_LIVE_NOT_HELD_AFTER_THE_PLAYERS_TICK " + stand.distanceTo(pig[0]) + " stand " + stand.position()));
            helper.runAfterDelay(2, () -> helper.assertTrue(stand.distanceTo(pig[0]) < AT_TARGET,
                    "D12_LIVE_NOT_HELD_TWO_TICKS_ON " + stand.distanceTo(pig[0]) + " stand " + stand.position()));
            helper.runAfterDelay(20, () -> {
                unforce(heaven, sight);
                helper.assertTrue(pig[0].getHealth() < pig[0].getMaxHealth(), "D12_LIVE_PIG_NOT_HIT");
                RealmService.back(caster);
                helper.succeed();
            });
        }, caster.blockPosition(), pig[0].blockPosition()));
    }

    /**
     * The arena can finish loading chunks from its own tickets between server ticks. Measure the punch's
     * synchronous chunk reads by starting the attack and advancing it through its first strike in one callback.
     */
    @GameTest(template = "empty", batch = "twoh_d12_realm_reach", timeoutTicks = 300)
    public static void d12AnAimPastTheArenaLoadsNoChunk(GameTestHelper helper) throws IOException {
        ServerLevel heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var caster = caster(helper);
        stand(helper, caster);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 60) && caster.level() == heaven, "D12_SEND");
        // Let the near part of the ray load through the arena ticket before checking the extended reach.
        var near = new ChunkPos(net.minecraft.core.BlockPos.containing(
                caster.getEyePosition().add(caster.getLookAngle().scale(12))));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(heaven.getChunkSource().getChunkNow(near.x, near.z) != null,
                        "D12_NEAR_CHUNK_NOT_READY " + near))
                .thenExecute(() -> assertPunchDoesNotLoadChunks(helper, heaven, caster))
                .thenSucceed();
    }

    private static void assertPunchDoesNotLoadChunks(GameTestHelper helper, ServerLevel heaven, TwohMockPlayer caster) {
        var stand = (StandEntity) PowerClass.STAND.get(caster).getSummonedStandEntity();
        helper.assertTrue(stand != null && stand.level() == heaven, "D12_STAND_NOT_IN_THE_REALM");
        caster.setYRot(-90);
        caster.setYHeadRot(-90);
        caster.setXRot(0);
        double radius = TwohRealm.ownArenaRadius(caster);
        double reach = StandEntityPunchAbility.userAimReach(caster, stand);
        helper.assertTrue(reach > 10 && reach <= 2 * radius + 1, "D12_REACH_NOT_KEPT_TO_THE_ARENA " + reach
                + " radius " + radius);
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        var unloaded = new java.util.LinkedHashMap<ChunkPos, Integer>();
        for (int distance = 0; distance <= 400; distance += 2) {
            var pos = new ChunkPos(net.minecraft.core.BlockPos.containing(eye.add(look.scale(distance))));
            if (heaven.getChunkSource().getChunkNow(pos.x, pos.z) == null) {
                unloaded.putIfAbsent(pos, distance);
            }
        }
        helper.assertTrue(!unloaded.isEmpty(), "D12 every chunk on the aim was loaded before the punch");

        punch(helper, caster);
        var action = stand.getCurStandAction();
        helper.assertTrue(action != null, "D12 punch did not start");
        for (int tick = 0; tick < 20 && (action.getPhase() == ActionPhase.WINDUP
                || action.getPhase() == ActionPhase.PERFORM && action.getPhaseTick() < 1); tick++) {
            stand.getStandActionComponent().tick();
        }
        helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY
                        || action.getPhase() == ActionPhase.PERFORM && action.getPhaseTick() >= 1,
                "D12 punch did not reach its strike: " + action.getPhase());
        for (var chunk : unloaded.entrySet()) {
            var pos = chunk.getKey();
            helper.assertTrue(heaven.getChunkSource().getChunkNow(pos.x, pos.z) == null,
                    "D12_AIM_LOADED_A_CHUNK " + chunk.getValue() + " blocks out at " + pos);
        }
        RealmService.back(caster);
    }

    @GameTest(template = "empty", batch = "twoh_d12_realm_reach", timeoutTicks = 300)
    public static void d12OutsideTheRealmAPigPastTheFarthestReachIsAMiss(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var caster = caster(helper);
        var stand = stand(helper, caster);
        double reach = StandEntityPunchAbility.userAimReach(caster, stand);
        helper.assertTrue(reach < 10, "D12_REACH_WIDENED_OUTSIDE_THE_REALM " + reach);
        var pig = pig(helper, level, caster, 24);
        helper.assertTrue(level.isPositionEntityTicking(pig.blockPosition()),
                "D12 fixture: the pig 24 blocks away is not in an entity-ticking chunk");
        punch(helper, caster);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(pig.isAlive() && pig.getHealth() == pig.getMaxHealth(), "D12_OUTSIDE_PIG_HIT");
            helper.assertTrue(stand.distanceTo(caster) < AT_TARGET, "D12_OUTSIDE_STAND_LEFT_ITS_USER "
                    + stand.distanceTo(caster));
            helper.succeed();
        });
    }

    private static void inRealm(GameTestHelper helper, int distance) throws IOException {
        ServerLevel heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var caster = caster(helper);
        stand(helper, caster);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 60) && caster.level() == heaven, "D12_SEND");
        helper.runAfterDelay(2, () -> {
            var stand = (StandEntity) PowerClass.STAND.get(caster).getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.level() == heaven, "D12_STAND_NOT_IN_THE_REALM");
            // far pigs on the diagonal: a GameTest realm shows the entities of the chunks right round the caster's
            // at once, the next ring only once all of the ring past it is generated, which can outlast the test
            float yaw = distance > 16 ? -45 : -90;
            caster.setYRot(yaw);
            caster.setYHeadRot(yaw);
            double reach = StandEntityPunchAbility.userAimReach(caster, stand);
            helper.assertTrue(reach > distance + 1, "D12_REACH_NOT_UNBOUND " + reach);
            var sight = forceSight(heaven, caster.getEyePosition(),
                    caster.getEyePosition().add(Vec3.directionFromRotation(0, caster.getYRot()).scale(distance + 1)));
            var pig = pig(helper, heaven, caster, distance);
            whenVisible(helper, heaven, pig, 120, () -> {
                punch(helper, caster);
                helper.assertTrue(stand.distanceTo(pig) < AT_TARGET, "D12_NO_INSTANT_STEP " + stand.distanceTo(pig));
                helper.runAfterDelay(1, () -> helper.assertTrue(stand.distanceTo(pig) < AT_TARGET,
                        "D12_NOT_HELD " + stand.distanceTo(pig)));
                helper.runAfterDelay(20, () -> {
                    unforce(heaven, sight);
                    helper.assertTrue(!pig.isAlive() || pig.getHealth() < pig.getMaxHealth(), "D12_PIG_NOT_HIT");
                    RealmService.back(caster);
                    helper.succeed();
                });
            }, caster.blockPosition(), net.minecraft.core.BlockPos.containing(RealmHomeField.inFrontOf(pig, stand)));
        });
    }

    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> SIGHT =
            net.minecraft.server.level.TicketType.create("twoh_d12_sight",
                    java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong));

    /**
     * The chunks from the caster's eyes to where he aims, loaded as a player who sees his target has them (a GameTest's
     * mock player has only the two chunks around him); returns them for {@link #unforce}. A full-chunk ticket, not a
     * forced (entity-ticking) one: a forced chunk's entities stay hidden until every chunk two around it is generated,
     * which a busy GameTest server can take longer than a test lasts for.
     */
    private static List<net.minecraft.world.level.ChunkPos> forceSight(ServerLevel level, Vec3 from, Vec3 to) {
        var held = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        Vec3 step = to.subtract(from).normalize();
        for (double d = 0; d <= from.distanceTo(to) + 2; d += 2) {
            var pos = new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(from.add(step.scale(d))));
            if (!held.contains(pos)) {
                level.getChunkSource().addRegionTicket(SIGHT, pos, 0, pos);
                held.add(pos);
            }
        }
        return held;
    }

    /**
     * Runs {@code then} once {@code entity} is in its level's entity lookup, where every aim finds its targets: a pig a
     * GameTest just put in a chunk that has only now been loaded joins it a few ticks later (a player's target is long
     * there), and a sync chunk load on the way in would hide what the aim's reach does. The chunk's promotion that
     * shows its entities is a task on the level's main-thread queue, which a busy GameTest server leaves waiting (a
     * client's own server drains it between ticks), so every tick of this wait lasts as long as one of that server. A
     * Stand holds its place and strikes only on its own tick, so a caller that needs the Stand to tick names the places
     * it will stand in: their chunks must be entity ticking too.
     */
    private static void whenVisible(GameTestHelper helper, ServerLevel level, net.minecraft.world.entity.Entity entity,
                                    int ticksLeft, Runnable then, net.minecraft.core.BlockPos... ticking) {
        RealmArrivalFixtures.paceTick(level);
        boolean ticks = true;
        for (var pos : ticking) ticks &= level.isPositionEntityTicking(pos);
        if (ticks && !level.getEntities((net.minecraft.world.entity.Entity) null, entity.getBoundingBox(), e -> e == entity).isEmpty()) {
            then.run();
            return;
        }
        var chunk = entity.chunkPosition();
        helper.assertTrue(ticksLeft > 0, "D12 the pig never joined the level's entity lookup: chunk " + chunk
                + " full " + (level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null)
                + " entities loaded " + level.areEntitiesLoaded(chunk.toLong())
                + " entity ticking " + level.isPositionEntityTicking(entity.blockPosition()) + " needed ticking " + ticks
                + " removed " + entity.getRemovalReason() + " by uuid " + (level.getEntity(entity.getUUID()) != null)
                + " at " + entity.position() + " holder " + level.getChunkSource().getChunkDebugData(chunk));
        helper.runAfterDelay(1, () -> whenVisible(helper, level, entity, ticksLeft - 1, then, ticking));
    }

    private static void unforce(ServerLevel level, List<net.minecraft.world.level.ChunkPos> held) {
        for (var pos : held) level.getChunkSource().removeRegionTicket(SIGHT, pos, 0, pos);
    }

    private static TwohMockPlayer caster(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        caster.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        caster.setNoGravity(true);
        caster.setYRot(-90);
        caster.setYHeadRot(-90);
        caster.setXRot(0);
        helper.getLevel().addNewPlayer(caster);
        return caster;
    }

    private static StandEntity stand(GameTestHelper helper, TwohMockPlayer caster) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(caster, power), "D12 could not summon TWOH");
        power.setStamina(power.getMaxStamina());
        return (StandEntity) power.getSummonedStandEntity();
    }

    /** A still pig {@code distance} blocks along the caster's look, level with his eyes' line. */
    private static Pig pig(GameTestHelper helper, ServerLevel level, TwohMockPlayer caster, int distance) {
        var pig = EntityType.PIG.create(level);
        helper.assertTrue(pig != null, "D12 could not make a pig");
        Vec3 ahead = Vec3.directionFromRotation(0, caster.getYRot()).scale(distance);
        Vec3 at = caster.position().add(ahead).add(0, caster.getEyeHeight() - pig.getBbHeight() * 0.5, 0);
        pig.moveTo(at.x, at.y, at.z, caster.getYRot() + 180, 0);
        pig.removeFreeWill();
        pig.setNoGravity(true);
        helper.assertTrue(level.addFreshEntity(pig), "D12 could not add the pig");
        caster.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
        return pig;
    }

    private static void punch(GameTestHelper helper, TwohMockPlayer caster) {
        var ability = PowerClass.STAND.get(caster).getMoveset().getAbility("punch");
        helper.assertTrue(ability != null, "D12 the punch is missing");
        ability.onKeyPress(caster.level(), caster, null, InputMethod.CLICK, 0.0F, BufferingState.clickOnly());
    }
}
