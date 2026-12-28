package rotp.addons.sexpistols.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.sexpistols.SexPistolsIds;
import rotp.addons.sexpistols.content.revolver.entity.RevolverBulletEntity;
import rotp.addons.sexpistols.content.revolver.state.RevolverState;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsCoordinator;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsMemberState;
import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsDataComponents;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import rotp.addons.sexpistols.registry.SexPistolsStands;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TrajectoryHitGameTests {
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty", batch = "sexPistolsTrajectory")
    public static void previewMatchesImpacts(GameTestHelper helper) {
        checkShot(helper, 0, false);
        checkShot(helper, 45, false);
        checkShot(helper, 45, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty", batch = "sexPistolsGuidance")
    public static void previewFollowsForcedShots(GameTestHelper helper) {
        guidedShot(helper, false, false);
        guidedShot(helper, true, false);
        guidedShot(helper, true, true);
        helper.succeed();
    }

    private static void guidedShot(GameTestHelper helper, boolean blocked, boolean relay) {
        var level = helper.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "guide-" + blocked + relay);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var owner = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        var origin = helper.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(origin);
        var feet = Vec3.atBottomCenterOf(chunk.getBlockAt(2, origin.getY() + 12, 2));
        var target = EntityType.VILLAGER.create(level);
        var wall = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        var hits = new ArrayList<Vec3>();
        Consumer<ProjectileImpactEvent> observe = event -> {
            if (event.getProjectile().getOwner() != owner) return;
            var result = event.getRayTraceResult();
            if (result instanceof EntityHitResult entityHit && entityHit.getEntity() == target) {
                var from = event.getProjectile().position();
                hits.add(target.getBoundingBox().inflate(0.3F)
                        .clip(from, from.add(event.getProjectile().getDeltaMovement())).orElseThrow());
            }
            else hits.add(result.getLocation());
        };
        level.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, ProjectileImpactEvent.class, observe);
        try {
            owner.setGameMode(GameType.SURVIVAL);
            owner.moveTo(feet, 0, 0);
            var power = StandPower.get(owner);
            power.setStand(SexPistolsStands.SEX_PISTOLS.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(SexPistolsStands.SEX_PISTOLS.get().summon(owner, power), "Swarm did not summon");
            var swarm = SexPistolsAttachments.coordinator(owner);
            for (int i = 0; i < 3; i++) swarm.cycleTargetMode(owner, false); // PLAYERS to ALL
            var first = swarm.member(level, 1);
            var second = swarm.member(level, 2);
            Vec3 bend = owner.getEyePosition().add(0, 0, 3);
            first.setMemberState(SexPistolsMemberState.SCOUTING);
            first.setPos(bend);
            if (relay) {
                second.setMemberState(SexPistolsMemberState.SCOUTING);
                second.setPos(bend.add(0, 0, 8));
            }
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setPos(bend.add(9, -target.getBbHeight() / 2, blocked ? 8 : 0));
            helper.assertTrue(level.addFreshEntity(target), "Villager did not join");
            helper.assertTrue(swarm.toggleForcedTarget(owner, target, null, 1) == SexPistolsCoordinator.ForcedToggle.ADDED,
                    "Villager was not marked");
            // Always block the owner's direct view. Only the second layout also screens No. 1.
            for (int z = blocked ? 9 : 3; z <= (blocked ? 12 : 4); z++) {
                var pos = chunk.getBlockAt(9, BlockPos.containing(bend).getY(), z);
                wall.put(pos, level.getBlockState(pos));
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
            var gun = SexPistolsItems.REVOLVER.get();
            var stack = gun.getDefaultInstance();
            stack.set(SexPistolsDataComponents.REVOLVER_STATE.get(), RevolverState.EMPTY.withChamber(0, RevolverState.Chamber.LIVE));
            owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var config = SexPistolsClientConfigSnapshot.snapshot();
            var shot = RevolverTrajectory.heldSpec(owner, 1, config.maxRicochetCount());
            var path = shot.simulate(level, owner, swarm, RevolverTrajectory.members(level, owner, swarm), config, 1, 1);
            helper.assertTrue(path.points().getFirst().distanceTo(owner.getEyePosition().add(-0.22, -0.1, 0.78)) < 1E-6,
                    "The preview missed the muzzle");
            helper.assertTrue(gun.fire(level, owner, stack), "Guided shot did not fire");
            var bullet = level.getEntitiesOfClass(RevolverBulletEntity.class, owner.getBoundingBox().inflate(3),
                    b -> b.getOwner() == owner).getFirst();
            bullet.shootFromRotation(owner, 0, 0, 0, gun.stats().bulletSpeed(), 0);
            float before = target.getHealth();
            for (int i = 0; i < 6 && bullet.isAlive(); i++) bullet.tick();
            int kicks = relay ? 2 : 1;
            helper.assertTrue(!bullet.isAlive() && hits.size() == kicks + 1 && path.memberRedirects() == kicks
                            && hits.getFirst().equals(bend) && (!relay || hits.get(1).equals(second.position()))
                            && hits.stream().allMatch(hit -> path.points().stream().anyMatch(p -> p.distanceTo(hit) < 1E-6))
                            && path.points().getLast().distanceTo(hits.getLast()) < 1E-6
                            && (blocked && !relay ? target.getHealth() == before && wall.containsKey(BlockPos.containing(hits.getLast()))
                                    : target.getHealth() < before),
                    "Guided impacts " + hits + ", predicted end " + path.points().getLast());
        }
        finally {
            NeoForge.EVENT_BUS.unregister(observe);
            wall.forEach(level::setBlockAndUpdate);
            target.discard();
            SexPistolsAttachments.coordinator(owner).cleanup(level, owner);
            owner.connection.disconnect(Component.literal("Trajectory GameTest complete"));
        }
    }

    private static void checkShot(GameTestHelper helper, int pitch, boolean bounce) {
        var level = helper.getLevel();
        var owner = helper.makeMockPlayer(GameType.SURVIVAL);
        var origin = helper.absolutePos(new BlockPos(1, 12, 1));
        owner.moveTo(Vec3.atBottomCenterOf(origin).add(0, 0.2, 0), 0, pitch);
        var gun = SexPistolsItems.REVOLVER.get();
        var stack = gun.getDefaultInstance();
        stack.set(SexPistolsDataComponents.REVOLVER_STATE.get(), RevolverState.EMPTY.withChamber(0, RevolverState.Chamber.LIVE));
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var floor = origin.offset(0, -1, 2);
        var wall = origin.offset(0, bounce ? 6 : 1, 9);
        var oldFloor = level.getBlockState(floor);
        var oldWall = level.getBlockState(wall);
        var hits = new ArrayList<Vec3>();
        Consumer<ProjectileImpactEvent> observe = event -> {
            if (event.getProjectile().getOwner() == owner) hits.add(event.getRayTraceResult().getLocation());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, ProjectileImpactEvent.class, observe);
        try {
            level.setBlockAndUpdate(floor, (bounce ? Blocks.OBSIDIAN : Blocks.STONE).defaultBlockState());
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var config = SexPistolsClientConfigSnapshot.snapshot();
            var shot = RevolverTrajectory.heldSpec(owner, 1, config.maxRicochetCount());
            var path = shot.simulate(level, owner, SexPistolsAttachments.coordinator(owner), List.of(), config, 1, 1);
            helper.assertTrue(gun.fire(level, owner, stack), "Revolver did not fire");
            var bullet = level.getEntitiesOfClass(RevolverBulletEntity.class, new AABB(origin).inflate(3),
                    b -> b.getOwner() == owner).getFirst();
            helper.assertTrue(shot.start().distanceTo(bullet.position()) < 1E-6, "Preview launch point differs");
            // Keep the real spawn and restore the pre-recoil aim with zero random spread.
            bullet.shootFromRotation(owner, pitch, 0, 0, gun.stats().bulletSpeed(), 0);
            for (int i = 0; i < 3 && bullet.isAlive(); i++) bullet.tick();
            helper.assertTrue(!bullet.isAlive() && hits.size() == (bounce ? 2 : 1)
                    && path.ricochets() == (bounce ? 1 : 0) && path.ricochets() == bullet.ricochetCount()
                    && path.points().stream().anyMatch(p -> p.distanceTo(hits.getFirst()) < 1E-6)
                    && path.points().getLast().distanceTo(hits.getLast()) < 1E-6,
                    "Pitch " + pitch + ", bounce " + bounce + ", hits " + hits + ", end " + path.points().getLast());
        }
        finally {
            NeoForge.EVENT_BUS.unregister(observe);
            RevolverBulletEntity.discardOwnedBy(level, owner.getUUID());
            level.setBlockAndUpdate(floor, oldFloor);
            level.setBlockAndUpdate(wall, oldWall);
        }
    }
}
