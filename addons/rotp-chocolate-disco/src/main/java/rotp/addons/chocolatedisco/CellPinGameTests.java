package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;
import static rotp.addons.chocolatedisco.OverwriteTest.*;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Route;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class CellPinGameTests {
    private static final String HANDLER = "cell_pin";
    private static final TierView HEAD = new TierView(
            Set.of(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_head")),
            Map.of("duration_ticks", 600D, "max_targets", 6D, "radius", 12D), Map.of(), false);

    private CellPinGameTests() {}

    private static WriteRequest write(ServerPlayer writer, Mob mob, String mode, TierView tier, Route route) {
        return request(writer, HANDLER, "mob_cell_pin", subject(SubjectRef.Kind.MOB, mob),
                mode, 0, Map.of(), tier, route);
    }

    private static void push(Mob mob, Vec3 position) {
        mob.setPos(position);
        mob.setDeltaMovement(1, 0.25, -1);
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(mob));
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void mobCellPinKeepsTheStruckCell(GameTestHelper test) {
        var writer = writer(test);
        try {
            var mob = test.spawnWithNoFreeWill(EntityType.PIG, 5, 2, 6);
            var other = test.spawnWithNoFreeWill(EntityType.PIG, 7, 2, 6);
            var home = mob.blockPosition();
            var away = mob.position().add(2, 0, 1);
            var request = write(writer, mob, "pin", base(), Route.CONTACT);
            var quote = ready(request);
            test.assertTrue(quote.participants().size() == 1 && quote.durationTicks() == 300
                    && quote.price().units() == 1 && quote.equals(ready(request)), "Unstable single-cell preview");
            var applied = apply(request);
            var record = applied.restoreContext().recordId();
            CellPinState.get(test.getLevel()).remove(record, Set.of(mob.getUUID()));
            test.assertTrue(provider(HANDLER).reconcile(applied.restoreContext(), applied.receipt())
                    == RestoreOutcome.ACTIVE, "Could not rebuild the active pin from its receipt");
            push(mob, away);
            test.assertTrue(mob.blockPosition().equals(home) && mob.getDeltaMovement().equals(new Vec3(0, 0.25, 0)),
                    "The mob left its original cell or lost vertical motion");
            push(other, away);
            test.assertTrue(other.position().equals(away), "An unselected mob was pinned");
            var second = apply(write(writer, mob, "pin", HEAD, Route.MARK));
            test.assertTrue(second.context().expiresAt().getAsLong() == request.gameTime() + 300,
                    "Head without a domain extended a single pin");
            test.assertTrue(applied.restore() == RestoreOutcome.RESTORED && applied.restore() == RestoreOutcome.FINISHED,
                    "Repeated undo touched another record");
            push(mob, away);
            test.assertTrue(mob.blockPosition().equals(home), "Undo erased the other live pin");
            test.assertTrue(second.restore() == RestoreOutcome.RESTORED, "Could not release the last pin");
            push(mob, away);
            test.assertTrue(mob.position().equals(away), "Movement stayed constrained after undo");
        } finally {
            writer.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aWideMobAgainstAWallKeepsItsCell(GameTestHelper test) {
        var writer = writer(test);
        try {
            var mob = test.spawnWithNoFreeWill(EntityType.SPIDER, 5, 2, 6);
            BlockPos wall = test.absolutePos(new BlockPos(4, 2, 6));
            BlockPos home = wall.east();
            // The spider rests flush with the wall, where its centered body would overlap the stone.
            mob.setPos(home.getX() + 0.71, home.getY(), home.getZ() + 0.5);
            test.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var applied = apply(write(writer, mob, "pin", base(), Route.CONTACT));
            push(mob, mob.position().add(2, 0, 1));
            test.assertTrue(mob.blockPosition().equals(home), "A wide mob beside a wall walked out of its cell");
            test.assertTrue(applied.restore() == RestoreOutcome.RESTORED, "Could not release the pin");
        } finally {
            writer.discard();
        }
        test.succeed();
    }

    private static Snowball fire(GameTestHelper test, Mob owner) {
        Vec3 start = owner.position().add(0, 1, 0);
        var shot = new Snowball(test.getLevel(), start.x, start.y, start.z);
        shot.setOwner(owner);
        shot.setDeltaMovement(2, 0, 0);
        test.assertTrue(test.getLevel().addFreshEntity(shot), "Could not spawn test projectile");
        return shot;
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void mobCellShotsFollowTheSavedCellOnlyForNewShots(GameTestHelper test) {
        var writer = writer(test);
        try {
            var mob = test.spawnWithNoFreeWill(EntityType.SNOW_GOLEM, 5, 2, 6);
            var prior = fire(test, mob);
            var exit = Vec3.atBottomCenterOf(mob.blockPosition()).add(0, 3, 0);
            var away = mob.position().add(2, 0, 1);
            var applied = apply(write(writer, mob, "shots", base(), Route.MARK));
            push(mob, away);
            test.assertTrue(mob.position().equals(away), "A shot redirect also pinned the shooter");
            var shot = fire(test, mob);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(prior));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(shot));
            test.assertTrue(!DiscoGrid.redirected(prior) && DiscoGrid.redirected(shot) && shot.getOwner() == mob
                    && shot.position().equals(exit) && shot.getDeltaMovement().equals(new Vec3(0, -2, 0)),
                    "The wrong projectile, owner, speed or cell was used");
            var pending = fire(test, mob);
            test.assertTrue(applied.restore() == RestoreOutcome.RESTORED, "Shot redirect undo failed");
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(pending));
            var after = fire(test, mob);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(after));
            test.assertTrue(!DiscoGrid.redirected(pending) && !DiscoGrid.redirected(after)
                    && DiscoGrid.redirected(shot), "Undo replayed a shot or left a new redirect active");
        } finally {
            writer.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void mobCellDomainRefusesStaleGroupsAndHonorsMemberExpiry(GameTestHelper test) {
        var writer = writer(test);
        try {
            var struck = test.spawnWithNoFreeWill(EntityType.PIG, 9, 2, 6);
            var neighbor = test.spawnWithNoFreeWill(EntityType.PIG, 6, 2, 5);
            for (int x = 4; x <= 8; x++) test.spawnWithNoFreeWill(EntityType.PIG, x, 2, 7);
            var provider = provider(HANDLER);
            test.assertTrue(provider.plan(write(writer, struck, "pin", base(), Route.DOMAIN)) instanceof Refusal
                    && provider.plan(write(writer, struck, "pin", HEAD, Route.CROSSHAIR)) instanceof Refusal,
                    "Unqualified domain or unmarked crosshair accepted");
            var request = write(writer, struck, "pin", HEAD, Route.DOMAIN);
            var absent = new WriteRequest(request.level(), writer, request.gameTime(), request.operationId(),
                    request.handlerId(), request.target(), request.route(), request.parameters(), HEAD,
                    new WriteRequest.Evidence(request.evidence().mark(), Optional.empty(), Optional.empty(), Optional.empty()));
            test.assertTrue(provider.plan(absent) instanceof Refusal, "A domain without a session was accepted");
            var shortRange = new TierView(HEAD.heldParts(), Map.of("max_targets", 6D, "radius", 2D), Map.of(), false);
            test.assertTrue(provider.plan(write(writer, struck, "pin", shortRange, Route.DOMAIN)) instanceof Refusal,
                    "The struck mob outside the domain radius was pinned");
            var quote = ready(request);
            var nearest = subject(SubjectRef.Kind.MOB, neighbor);
            test.assertTrue(quote.participants().size() == 6 && quote.durationTicks() == 600 && quote.price().units() == 6
                    && quote.participants().getFirst().subject().equals(request.target())
                    && quote.participants().stream().anyMatch(p -> p.subject().equals(nearest)),
                    "Domain lost its struck member, nearest neighbors or tier limits");
            var now = request.gameTime();
            var context = new ApplyContext(request, UUID.randomUUID(), now, OptionalLong.of(now + 600),
                    request.evidence().realmSession());
            var origin = neighbor.position();
            neighbor.setPos(origin.add(0, 0, -2));
            test.assertTrue(provider.apply(context, quote) instanceof Refusal, "A stale cell was silently replaced");
            var home = struck.position();
            var away = home.add(1, 0, 1);
            push(struck, away);
            test.assertTrue(struck.position().equals(away), "Refused group left a partial pin");
            struck.setPos(home);
            neighbor.setPos(origin);

            var members = new ArrayList<>(quote.participants());
            var first = members.getFirst();
            members.set(0, new WritePlan.Participant(first.subject(), first.conflictKey(), first.generation(),
                    OptionalLong.of(300)));
            var adjusted = new WritePlan.Ready(quote.effective(), 600, quote.price(), members, quote.dependency(),
                    quote.preview(), quote.nativePlan());
            var receipt = (Receipt) provider.apply(context, adjusted);
            push(struck, away);
            test.assertTrue(struck.blockPosition().equals(BlockPos.containing(home)),
                    "First member was never pinned");
            var restore = new RestoreContext(request.server(), context.recordId(), writer.getUUID(), request.operationId(),
                    request.handlerId(), adjusted.effective(), members, adjusted.dependency(), now, context.expiresAt(),
                    context.realmSession(), now + 300, Optional.empty(), RestoreContext.Reason.JOIN);
            test.assertTrue(provider.reconcile(restore, receipt) == RestoreOutcome.ACTIVE, "Whole group expired early");
            push(struck, away);
            push(neighbor, away);
            test.assertTrue(struck.position().equals(away) && neighbor.blockPosition().equals(BlockPos.containing(origin)),
                    "Mixed deadlines were flattened");
            test.assertTrue(provider.restore(restore, receipt) == RestoreOutcome.RESTORED, "Group undo failed");
            push(neighbor, away);
            test.assertTrue(neighbor.position().equals(away), "Group undo retained a live member");
        } finally {
            writer.discard();
        }
        test.succeed();
    }
}
