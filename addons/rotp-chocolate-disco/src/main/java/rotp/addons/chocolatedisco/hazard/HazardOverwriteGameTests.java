package rotp.addons.chocolatedisco.hazard;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;
import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;
import static rotp.addons.chocolatedisco.OverwriteTest.*;
import static rotp.core.api.overwrite.RestoreOutcome.*;
import static rotp.core.api.overwrite.SubjectRef.Kind.*;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Route;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class HazardOverwriteGameTests {
    private static final String HANDLER = "hazard";

    private HazardOverwriteGameTests() {}

    private static Vec3 exit(GameTestHelper test) {
        return test.absoluteVec(new Vec3(4.5, 5, 6.5));
    }

    private static TierView tier(String part, String key, double value) {
        return new TierView(Set.of(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + part)),
                Map.of(key, value), Map.of(), false);
    }

    private static void expire(GameTestHelper test, Applied write) {
        var c = write.restoreContext();
        var end = new RestoreContext(c.server(), c.recordId(), c.authorId(), c.operationId(), c.handlerId(),
                c.effective(), c.participants(), c.dependency(), c.createdAt(), c.expiresAt(), c.realmSession(),
                c.expiresAt().orElseThrow(), Optional.empty(), RestoreContext.Reason.EXPIRED);
        test.assertTrue(provider(HANDLER).restore(end, write.receipt()) == FINISHED, "Deadline was not honored");
    }

    private static List<IronNail> burst(GameTestHelper test, LivingEntity user) {
        Vec3 at = exit(test);
        var level = test.getLevel();
        test.assertTrue(HazardDrop.drop(level, user, at), "Native nail release failed");
        var nails = level.getEntitiesOfClass(IronNail.class, AABB.ofSize(at, 1, 1, 1),
                nail -> nail.getOwner() == user && nail.isAlive());
        test.assertTrue(nails.size() == 3, "Expected exactly three live nails");
        return nails;
    }

    private static WriteRequest spread(ServerPlayer writer, double value) {
        return request(writer, HANDLER, "nail_spread", subject(SELF, writer), "", value, Map.of(), base(), Route.SELF);
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty")
    public static void nailSpreadUsesOnlyTheWritersLiveLayer(GameTestHelper test) {
        var writer = writer(test);
        try {
            writer.getAbilities().instabuild = false;
            writer.setItemInHand(MAIN_HAND, new ItemStack(Items.IRON_NUGGET, 3));
            writer.setItemInHand(OFF_HAND, new ItemStack(Items.SNOWBALL));
            var wide = spread(writer, 0.35);
            test.assertTrue(provider(HANDLER).plan(spread(writer, 0.36)) instanceof Refusal
                    && ready(wide).durationTicks() == 600 && HazardOverwrites.spread(test.getLevel(), writer) < 0,
                    "Invalid spread or preview wrote a layer");
            var first = apply(wide);
            var nails = burst(test, writer);
            test.assertTrue(nails.stream().allMatch(n -> Math.abs(n.position().distanceTo(exit(test)) - 0.35) < 1e-6)
                    && writer.getMainHandItem().getCount() == 2, "Spread or native nugget cost changed");
            nails.forEach(Entity::discard);
            var narrow = apply(spread(writer, 0));
            test.assertTrue(first.restore() == RESTORED, "Could not revoke the older spread");
            nails = burst(test, writer);
            test.assertTrue(nails.stream().allMatch(n -> n.position().equals(exit(test))),
                    "Removing an older spread erased the active one");
            nails.forEach(Entity::discard);
            expire(test, narrow);
            nails = burst(test, writer);
            test.assertTrue(nails.stream().allMatch(n -> n.position().distanceTo(exit(test)) > 0.19
                    && n.position().distanceTo(exit(test)) < 0.21) && writer.getMainHandItem().isEmpty()
                    && writer.getOffhandItem().is(Items.SNOWBALL), "Expiry changed native spread or ammunition");
            nails.forEach(Entity::discard);
        } finally {
            writer.discard();
        }
        test.succeed();
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty")
    public static void heldHazardSealGuardsBothAttemptsWithoutSpending(GameTestHelper test) {
        var writer = writer(test);
        var other = writer(test);
        try {
            var level = test.getLevel();
            var mob = test.spawnWithNoFreeWill(EntityType.PIG, 2, 2, 2);
            var seal = request(writer, HANDLER, "held_hazard_seal", subject(MOB, mob), "", 0, Map.of(),
                    base(), Route.CONTACT);
            test.assertTrue(provider(HANDLER).plan(seal) instanceof Refusal && mob.getMainHandItem().isEmpty(),
                    "An empty hand counted as a held hazard");
            mob.setItemInHand(OFF_HAND, new ItemStack(Items.IRON_NUGGET, 2));
            test.assertTrue(ready(seal).durationTicks() == 200 && HazardDrop.canDrop(mob),
                    "Preview changed the native action");
            var applied = apply(seal);
            test.assertTrue(!HazardDrop.canDrop(mob) && !HazardDrop.drop(level, mob, exit(test))
                    && mob.getOffhandItem().getCount() == 2, "A sealed offhand released a payload");
            test.assertTrue(applied.restore() == RESTORED && HazardDrop.canDrop(mob), "Mob remained sealed");
            burst(test, mob).forEach(Entity::discard);
            test.assertTrue(mob.getOffhandItem().getCount() == 1, "Restore duplicated the held item");

            other.setItemInHand(MAIN_HAND, new ItemStack(Items.TNT));
            var eye = request(writer, HANDLER, "held_hazard_seal", subject(PLAYER, other), "", 0, Map.of(),
                    tier("right_eye", "duration_ticks", 600), Route.MARK);
            test.assertTrue(ready(eye).durationTicks() == 600, "Right Eye did not extend the seal");
            var marked = apply(eye);
            test.assertTrue(!HazardDrop.canDrop(other) && !HazardDrop.drop(level, other, exit(test))
                    && other.getMainHandItem().is(Items.TNT), "A marked player spent a sealed item");
            expire(test, marked);
            test.assertTrue(HazardDrop.canDrop(other), "Player seal outlived its deadline");
        } finally {
            other.discard();
            writer.discard();
        }
        test.succeed();
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty")
    public static void aPlayersClientSealFollowsRespawnLoginAndDimension(GameTestHelper test) {
        var writer = writer(test);
        var other = writer(test);
        try {
            var level = test.getLevel();
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            var cookie = CommonListenerCookie.createInitial(other.getGameProfile(), false);
            other.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, other, cookie) {
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            var nether = level.getServer().getLevel(Level.NETHER);
            test.assertTrue(nether != null, "Fixture: the server has no Nether");
            other.setItemInHand(MAIN_HAND, new ItemStack(Items.TNT));
            var marked = apply(request(writer, HANDLER, "held_hazard_seal", subject(PLAYER, other), "", 0, Map.of(),
                    tier("right_eye", "duration_ticks", 600), Route.MARK));
            Long until = other.getExistingDataOrNull(HazardOverwrites.SEALED_UNTIL);
            test.assertTrue(until != null && until > level.getGameTime(), "Fixture: the seal never reached the client copy");
            // A new body and a new login start without the copy while the server still holds the seal.
            for (var event : List.of(new PlayerEvent.PlayerRespawnEvent(other, false), new PlayerEvent.PlayerLoggedInEvent(other))) {
                other.removeData(HazardOverwrites.SEALED_UNTIL);
                NeoForge.EVENT_BUS.post(event);
                test.assertTrue(until.equals(other.getExistingDataOrNull(HazardOverwrites.SEALED_UNTIL)),
                        "The client lost a live seal on " + event.getClass().getSimpleName());
            }
            Vec3 home = other.position();
            other.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 200, 0.5), Vec3.ZERO, 0, 0,
                    DimensionTransition.DO_NOTHING));
            test.assertTrue(other.level() == nether && HazardDrop.canDrop(other)
                    && other.getExistingDataOrNull(HazardOverwrites.SEALED_UNTIL) == null,
                    "The client kept a seal that does not hold in the Nether");
            other.changeDimension(new DimensionTransition(level, home, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
            test.assertTrue(other.level() == level && !HazardDrop.canDrop(other)
                    && until.equals(other.getExistingDataOrNull(HazardOverwrites.SEALED_UNTIL)),
                    "The client lost the seal on its way back");
            expire(test, marked);
        } finally {
            other.discard();
            writer.discard();
        }
        test.succeed();
    }

    private static WriteRequest direction(ServerPlayer writer, IronNail nail, BlockPos destination) {
        var point = point(writer.serverLevel(), destination);
        return request(writer, HANDLER, "volley_direction", subject(PROJECTILE, nail), "", 0,
                Map.of("destination", new WriteRequest.Related(point)), base(), Route.CROSSHAIR);
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty")
    public static void volleyDirectionBindsOnlyTheNativeTriplet(GameTestHelper test) {
        var writer = writer(test);
        try {
            var level = test.getLevel();
            var owner = test.spawnWithNoFreeWill(EntityType.PIG, 2, 2, 2);
            owner.setItemInHand(MAIN_HAND, new ItemStack(Items.IRON_NUGGET, 2));
            var nails = burst(test, owner);
            test.assertTrue(HazardDrop.drop(level, owner, exit(test)), "Second burst failed");
            var other = level.getEntitiesOfClass(IronNail.class, AABB.ofSize(exit(test), 1, 1, 1),
                    nail -> !nails.contains(nail));
            var selected = nails.get(1);
            var destination = test.absolutePos(new BlockPos(9, 2, 6));
            var turn = direction(writer, selected, destination);
            var before = selected.getDeltaMovement();
            for (var nail : nails) nail.tickCount = 13;
            var plan = ready(turn);
            test.assertTrue(plan.participants().size() == 3 && plan.price().units() == 1 && plan.durationTicks() == 0
                    && other.size() == 3 && !other.getFirst().volley().equals(selected.volley())
                    && nails.stream().allMatch(n -> n.getDeltaMovement().equals(before)), "Unstable burst identity");
            var applied = apply(turn);
            for (var nail : nails) {
                var expected = Vec3.atCenterOf(destination).subtract(nail.position()).normalize().scale(before.length());
                test.assertTrue(nail.getDeltaMovement().distanceToSqr(expected) < 1e-10 && nail.tickCount == 13
                        && nail.getOwner() == owner && level.getEntity(nail.getUUID()) == nail,
                        "Direction, speed, owner, age or identity changed incorrectly");
            }
            test.assertTrue(other.stream().allMatch(n -> n.getDeltaMovement().equals(before))
                    && owner.getMainHandItem().isEmpty(), "An adjacent volley or the hand changed");
            var copy = new IronNail(HazardDrop.IRON_NAIL.get(), level);
            copy.load(selected.saveWithoutId(new CompoundTag()));
            test.assertTrue(copy.volley().equals(selected.volley()) && copy.owns(applied.context().recordId())
                    && copy.tickCount == 13, "Save lost flight identity, remaining life or rollback ownership");
            test.assertTrue(applied.restore() == RESTORED && nails.stream().allMatch(n -> n.getDeltaMovement().equals(before))
                    && applied.restore() == FINISHED, "Group undo was incomplete or replayed");

            var stale = ready(turn);
            nails.getFirst().discard();
            var commit = new ApplyContext(turn, UUID.randomUUID(), turn.gameTime(), OptionalLong.empty(), Optional.empty());
            test.assertTrue(provider(HANDLER).apply(commit, stale) instanceof Refusal
                    && provider(HANDLER).plan(turn) instanceof Refusal
                    && nails.stream().allMatch(n -> n.getDeltaMovement().equals(before)), "A partial triplet turned");
            var spent = apply(direction(writer, other.getFirst(), destination));
            other.getFirst().discard();
            test.assertTrue(spent.restore() == RESTORED && other.getFirst().isRemoved()
                    && other.stream().filter(Entity::isAlive).allMatch(n -> n.getDeltaMovement().equals(before)),
                    "Undo recreated a spent nail or missed a surviving one");
            nails.forEach(Entity::discard);
            other.forEach(Entity::discard);
        } finally {
            writer.discard();
        }
        test.succeed();
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty")
    public static void exitSuppressionBlocksOnlyNewFluidAndFallingExits(GameTestHelper test) {
        var writer = writer(test);
        try {
            var level = test.getLevel();
            var center = point(level, writer.blockPosition());
            var base = request(writer, HANDLER, "exit_suppression", center, "", 0, Map.of(), base(), Route.WORLD);
            var invalid = request(writer, HANDLER, "exit_suppression", center, "", 0, Map.of(), base(), Route.SELF);
            var at = exit(test);
            var existing = new BlockPos(5, 2, 5);
            test.setBlock(existing, Blocks.STONE);
            test.assertTrue(provider(HANDLER).plan(invalid) instanceof Refusal && ready(base).durationTicks() == 300
                    && !HazardOverwrites.suppressed(level, at), "Wrong route or preview created a field");
            var applied = apply(base);
            var edge = Vec3.atCenterOf(center.origin()).add(11, 0, 0);
            test.assertTrue(!HazardOverwrites.suppressed(level, edge), "Base field exceeded eight blocks");
            var head = apply(request(writer, HANDLER, "exit_suppression", center, "", 0, Map.of(),
                    tier("head", "radius", 12), Route.WORLD));
            test.assertTrue(HazardOverwrites.suppressed(level, edge)
                    && !HazardOverwrites.suppressed(level, edge.add(1.01, 0, 0)), "Head radius mismatch");
            expire(test, head);
            test.assertTrue(!HazardOverwrites.suppressed(level, edge) && HazardOverwrites.suppressed(level, at),
                    "Expiry removed an overlapping source");
            var user = test.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            for (var item : List.of(Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.CHIPPED_ANVIL)) {
                user.setItemInHand(MAIN_HAND, new ItemStack(item));
                test.assertTrue(!HazardDrop.drop(level, user, at) && user.getMainHandItem().is(item)
                        && level.isEmptyBlock(BlockPos.containing(at)) && test.getBlockState(existing).is(Blocks.STONE)
                        && level.getEntitiesOfClass(FallingBlockEntity.class, AABB.ofSize(at, 1, 1, 1)).isEmpty(),
                        "Suppression changed a held hazard or world block");
            }
            user.setItemInHand(MAIN_HAND, new ItemStack(Items.TNT));
            test.assertTrue(HazardDrop.drop(level, user, at), "TNT is not a falling block");
            var charges = level.getEntitiesOfClass(PrimedTnt.class, AABB.ofSize(at, 1, 1, 1));
            test.assertTrue(charges.size() == 1 && charges.getFirst().getFuse() == 80, "TNT fuse changed");
            charges.forEach(Entity::discard);
            user.setItemInHand(MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            test.assertTrue(applied.restore() == RESTORED && HazardDrop.drop(level, user, at)
                    && user.getMainHandItem().is(Items.BUCKET) && level.getBlockState(BlockPos.containing(at)).is(Blocks.WATER),
                    "Restoring the field failed to resume native placement");
            test.setBlock(new BlockPos(4, 5, 6), Blocks.AIR);
        } finally {
            writer.discard();
        }
        test.succeed();
    }
}
