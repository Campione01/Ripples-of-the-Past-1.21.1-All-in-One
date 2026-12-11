package rotp.addons.bdth;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.addons.bdth.room.GhostCreatureVisits;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(BdthAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BdthCreatureVisitGameTests {
    @GameTest(template = "empty", batch = "bdth_creature_visit", timeoutTicks = 260)
    public static void aCreatureHidesForFiveSecondsAndReturnsHealed(GameTestHelper helper) {
        var scene = new Fixture(helper);
        try {
            scene.owner.setHealth(8.0F);
            helper.assertTrue(GhostCreatureVisits.enter(scene.owner, scene.target), "The creature did not enter its ghost room");
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        helper.startSequence().thenWaitUntil(() -> scene.awaitHidden(helper)).thenIdle(85)
                .thenExecute(() -> scene.assertHidden(helper)).thenIdle(25).thenExecute(() -> {
            try {
                var returned = scene.returned(helper);
                helper.assertTrue(returned.getHealth() == 12.0F && returned.position().distanceTo(scene.entry) < 0.05D,
                        "The creature did not return healed at its entry position");
                helper.assertTrue(!returned.isInvisible() && !returned.isInvulnerable() && returned.isNoAi(),
                        "The return did not restore the original entity flags");
                helper.assertTrue(scene.target.getHealth() == 10.0F, "A defensive visit hurt the target");
            }
            finally {
                scene.close();
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "bdth_lost_creature_entrance", timeoutTicks = 360)
    public static void aVisitorWhoseEntranceIsGoneStillComesBack(GameTestHelper helper) {
        lostEntranceRecovery(helper, false);
    }

    @GameTest(template = "empty", batch = "bdth_unloaded_creature_room", timeoutTicks = 360)
    public static void anUnloadedVisitorStillComesBack(GameTestHelper helper) {
        lostEntranceRecovery(helper, true);
    }

    @GameTest(template = "empty", batch = "bdth_contact_nullification", timeoutTicks = 360)
    public static void contactNullificationSafelyReturnsOnlyTheSelectedCreature(GameTestHelper helper) {
        var selected = new Fixture(helper);
        var bystander = new Fixture(helper);
        Cow caster = EntityType.COW.create(selected.ghost);
        try {
            selected.owner.setNoAi(false);
            selected.owner.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
            selected.owner.setHealth(8.0F);
            helper.assertTrue(GhostCreatureVisits.enter(selected.owner, selected.target), "Fixture could not begin a creature visit");
        }
        catch (RuntimeException failure) {
            selected.close();
            bystander.close();
            caster.discard();
            throw failure;
        }
        RuntimeException[] contactFailure = {null};
        helper.startSequence().thenWaitUntil(() -> selected.awaitHidden(helper)).thenExecute(() -> {
            var entrance = selected.source.getEntitiesOfClass(GhostCrackEntity.class,
                    new AABB(selected.entry, selected.entry).inflate(3.0D), crack -> selected.id.equals(crack.getOwnerId())).getFirst();
            var hidden = entrance.getCreatureVisitor();
            bystander.target.setPos(entrance.position());
            StandNullificationEvent.postContact(selected.target, List.of(bystander.target), BdthAddon.id("gametest_entrance_contact"));
            helper.assertTrue(entrance.isRemoved() && hidden.isAlive() && hidden.level() == selected.ghost,
                    "Contact with the entrance did not close it independently of the visit");

            helper.assertTrue(GhostCreatureVisits.enter(bystander.owner, bystander.target), "Fixture could not begin a second visit");
            caster.setNoAi(true);
            caster.setNoGravity(true);
            caster.setPos(hidden.position().add(3.0D, 0, 0));
            helper.assertTrue(selected.ghost.addFreshEntity(caster), "Fixture contact caster did not spawn");
        }).thenWaitUntil(() -> bystander.awaitHidden(helper)).thenExecute(() -> {
            try {
                var hidden = selected.ghost.getEntity(selected.id);
                var other = selected.ghost.getEntity(bystander.id);
                helper.assertTrue(hidden instanceof Husk && other instanceof Husk, "Fixture visitors are not both live");
                other.setPos(hidden.position());
                StandNullificationEvent.postContact(caster, List.of((Husk) hidden), BdthAddon.id("gametest_visitor_contact"));

                var returned = selected.returned(helper);
                helper.assertTrue(returned.getHealth() == 12.0F && returned.position().distanceTo(selected.entry) < 0.05D
                        && !returned.isNoAi() && !returned.isInvisible() && !returned.isInvulnerable(),
                        "Nullification did not restore the visit's original position and flags");
                bystander.assertHidden(helper);
            }
            catch (RuntimeException failure) {
                contactFailure[0] = failure;
            }
        }).thenIdle(110).thenExecute(() -> {
            try {
                // Let F2 retire the bystander's visit before the next test reuses the shelter.
                helper.assertTrue(bystander.source.getEntity(bystander.id) instanceof Husk
                        && bystander.ghost.getEntity(bystander.id) == null,
                        "The bystander's ordinary visit did not finish");
                if (contactFailure[0] != null) {
                    throw contactFailure[0];
                }
            }
            finally {
                selected.close();
                bystander.close();
                caster.discard();
            }
        }).thenSucceed();
    }

    private static void lostEntranceRecovery(GameTestHelper helper, boolean unloadRoom) {
        var scene = new Fixture(helper);
        scene.owner.setNoAi(false);
        scene.owner.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        scene.owner.setHealth(8.0F);
        helper.assertTrue(GhostCreatureVisits.enter(scene.owner, scene.target), "Fixture could not begin a creature visit");
        helper.startSequence().thenWaitUntil(() -> scene.awaitHidden(helper))
                .thenExecute(() -> trackLostEntranceRecovery(helper, scene, unloadRoom));
    }

    private static void trackLostEntranceRecovery(GameTestHelper helper, Fixture scene, boolean unloadRoom) {
        var entrance = scene.source.getEntitiesOfClass(GhostCrackEntity.class,
                new AABB(scene.entry, scene.entry).inflate(3.0D), crack -> scene.id.equals(crack.getOwnerId())).getFirst();
        var hidden = entrance.getCreatureVisitor();
        var portal = hidden.blockPosition();
        var ghostChunk = new ChunkPos(portal);
        var recovery = helper.startSequence().thenIdle(45).thenExecute(() -> {
            entrance.setCreatureVisitor(null);
            entrance.discard();
            if (unloadRoom) {
                scene.ghost.getChunkSource().removeRegionTicket(TicketType.PORTAL, ghostChunk, 3, portal);
            }
        });
        if (unloadRoom) {
            recovery.thenIdle(45).thenExecute(() -> helper.assertTrue(hidden.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK
                    && !scene.ghost.areEntitiesLoaded(ghostChunk.toLong()), "Fixture did not unload the visitor's chunk before its return was due"));
        }
        recovery.thenWaitUntil(() -> scene.awaitReturned(helper)).thenExecute(() -> {
            try {
                var returned = scene.returned(helper);
                helper.assertTrue(returned.position().distanceTo(scene.entry) < 0.05D && returned.getHealth() == 12.0F,
                        "The fallback did not return the healed creature to its entry");
                helper.assertTrue(!returned.isNoAi() && !returned.isInvisible() && !returned.isInvulnerable(),
                        "The fallback did not restore the creature's original flags");
            }
            finally {
                scene.close();
                if (!hidden.isRemoved()) {
                    hidden.discard();
                }
            }
        }).thenSucceed();
    }

    @SuppressWarnings("deprecation")
    static ServerLevel fixtureGhostLevel(ServerLevel source) {
        var server = source.getServer();
        ServerLevel existing = server.getLevel(BdthAddon.GHOST_ROOM);
        if (existing != null) {
            return existing;
        }
        if (!(server instanceof GameTestServer)) {
            throw new IllegalStateException("Missing the Burning Down the House datapack dimension");
        }
        // GameTestServer bakes the flat preset without datapack dimensions.
        var types = source.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE);
        var type = types.getHolderOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, BdthAddon.id("ghost_room")));
        var stem = new LevelStem(type, source.getChunkSource().getGenerator());
        try {
            var storage = LevelStorageSource.createDefault(server.getWorldPath(LevelResource.ROOT).resolve("bdth-fixture"))
                    .createAccess("ghost");
            var ghost = new ServerLevel(server, Util.backgroundExecutor(), storage,
                    new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()),
                    BdthAddon.GHOST_ROOM, stem, LoggerChunkProgressListener.createCompleted(), false, 0L, List.of(), false, null);
            server.forgeGetWorldMap().put(BdthAddon.GHOST_ROOM, ghost);
            server.markWorldsDirty();
            NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
                if (event.getServer() == server) {
                    try {
                        storage.close();
                    }
                    catch (IOException failure) {
                        throw new UncheckedIOException(failure);
                    }
                }
            });
            return ghost;
        }
        catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public static final class Fixture {
        final ServerLevel source;
        final ServerLevel ghost;
        final Vec3 entry;
        final UUID id;
        public final Husk owner;
        public final Cow target;
        public final StandPower power;

        public Fixture(GameTestHelper helper) {
            source = helper.getLevel();
            ghost = fixtureGhostLevel(source);
            var chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
            entry = new Vec3(chunk.getMiddleBlockX() + 0.5D, helper.absolutePos(BlockPos.ZERO).getY() + 45,
                    chunk.getMiddleBlockZ() + 0.5D);
            owner = EntityType.HUSK.create(source);
            target = EntityType.COW.create(source);
            owner.setPos(entry);
            target.setPos(entry.add(4.0D, 0.0D, 0.0D));
            for (var entity : List.of(owner, target)) {
                entity.setNoAi(true);
                entity.setNoGravity(true);
                helper.assertTrue(source.addFreshEntity(entity), "Fixture spawn failed");
            }
            id = owner.getUUID();
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BdthAddon.BURNING_DOWN_THE_HOUSE.get())).applied(),
                    "Fixture could not give Burning Down the House");
        }

        public void assertHidden(GameTestHelper helper) {
            var sourceEntity = source.getEntity(id);
            var cracks = source.getEntitiesOfClass(GhostCrackEntity.class,
                    new AABB(entry, entry).inflate(3.0D), crack -> id.equals(crack.getOwnerId()));
            var hidden = cracks.size() == 1 ? cracks.getFirst().getCreatureVisitor() : null;
            helper.assertTrue(sourceEntity == null && hidden != null && hidden.level() == ghost && hidden.isAlive(),
                    "Dimension transfer: source=" + sourceEntity + ", ghost=" + hidden);
            helper.assertTrue(hidden.isInvisible() && hidden.isInvulnerable() && GhostUtil.isBurningDownTheHouseUser(hidden),
                    "Ghost state: invisible=" + hidden.isInvisible() + ", invulnerable=" + hidden.isInvulnerable()
                            + ", holds Stand=" + GhostUtil.isBurningDownTheHouseUser(hidden));
        }

        public void awaitHidden(GameTestHelper helper) {
            if (ghost.getEntity(id) == null) {
                LockSupport.parkNanos(25_000_000L);
            }
            assertHidden(helper);
        }

        void awaitReturned(GameTestHelper helper) {
            if (source.getEntity(id) == null) {
                LockSupport.parkNanos(25_000_000L);
            }
            returned(helper);
        }

        public Husk returned(GameTestHelper helper) {
            var found = source.getEntity(id);
            helper.assertTrue(found instanceof Husk && ghost.getEntity(id) == null,
                    "The creature did not return from the ghost dimension");
            return (Husk) found;
        }

        public void close() {
            for (ServerLevel level : List.of(source, ghost)) {
                var found = level.getEntity(id);
                if (found != null) {
                    found.discard();
                }
            }
            source.getEntitiesOfClass(GhostCrackEntity.class,
                    new AABB(entry, entry).inflate(3.0D), crack -> id.equals(crack.getOwnerId()))
                    .forEach(crack -> {
                        var visitor = crack.getCreatureVisitor();
                        if (visitor != null && !visitor.isRemoved()) {
                            visitor.discard();
                        }
                        crack.discard();
                    });
            target.discard();
        }
    }
}
