package rotp.addons.bnrwk;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PinOverwriteGameTests {
    private static final WriteRequest.Parameters DEFAULT = new WriteRequest.Parameters(0, "", "", false, Map.of());
    private static final TierView BASE = new TierView(Set.of(), Map.of("duration_ticks", 100D), Map.of(), false);

    private PinOverwriteGameTests() {}

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID)
    public static void pinPauseSchemasAreRegistered(GameTestHelper h) {
        var reg = OverwriteProviders.snapshot().find(PinOverwrite.HANDLER).orElseThrow();
        h.assertTrue(reg.owner().equals(BnrwkAddon.MOD_ID)
                && reg.schemas().keySet().equals(Set.of(PinOverwrite.HELD, PinOverwrite.CLOCK))
                && reg.schemas().get(PinOverwrite.HELD).accepts(SubjectRef.Kind.SELF, DEFAULT)
                && reg.schemas().get(PinOverwrite.HELD).accepts(SubjectRef.Kind.PLAYER, DEFAULT)
                && reg.schemas().get(PinOverwrite.HELD).accepts(SubjectRef.Kind.HELD_ITEM, DEFAULT)
                && reg.schemas().get(PinOverwrite.CLOCK).accepts(SubjectRef.Kind.ITEM_ENTITY, DEFAULT)
                && reg.schemas().get(PinOverwrite.CLOCK).accepts(SubjectRef.Kind.MOB, DEFAULT),
                "Missing pin provider, operation or example target");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_held_overwrite")
    public static void touchPausesOnlyOnePinAndLeavesNativeHoldAlone(GameTestHelper h) {
        ServerPlayer writer = player(h, "PinWriter", 0);
        ServerPlayer victim = player(h, "PinCarrier", 2.5);
        victim.yBodyRot = 180;
        var provider = provider();
        var stack = armed(writer, 2);
        victim.setItemInHand(InteractionHand.OFF_HAND, stack);
        var untouched = stack.copy();
        var other = new SubjectRef.Entity(SubjectRef.Kind.PLAYER, h.getLevel().dimension().location(), victim.getUUID());
        var noTouch = request(writer, PinOverwrite.HELD, other, WriteRequest.Route.MARK, WriteRequest.Evidence.NONE);
        h.assertTrue(provider.plan(noTouch) instanceof Refusal && ItemStack.matches(untouched, stack),
                "A marked player exposed a pin without hand contact");
        var evidence = new WriteRequest.Evidence(Optional.empty(),
                Optional.of(HeldItemTouch.grip(victim, InteractionHand.OFF_HAND)), Optional.empty(), Optional.empty());
        var req = request(writer, PinOverwrite.HELD, other, WriteRequest.Route.CONTACT, evidence);
        var ready = (WritePlan.Ready) provider.plan(req);
        var commit = context(req);
        var receipt = (Receipt) provider.apply(commit, ready);
        var pins = ArmedItems.getPins(stack);
        h.assertTrue(ready.durationTicks() == 100 && PinPause.read(pins.getCompound(0)).left() == 80
                && pins.getCompound(1).equals(ArmedItems.getPins(untouched).getCompound(1)), "Wrong pin or count");
        BnrwkEvents.tickStack(victim, stack, true, req.gameTime() + 10);
        var undo = restore(commit, ready, 20);
        h.assertTrue(provider.restore(undo, receipt) == RestoreOutcome.RESTORED
                && ArmedItems.getPins(stack).getCompound(0).getInt("Frozen") == 80,
                "Undo removed the native Use hold");
        BnrwkEvents.tickStack(victim, stack, false, req.gameTime() + 21);
        var first = ArmedItems.getPins(stack).getCompound(0);
        h.assertTrue(first.getLong("Detonate") == req.gameTime() + 101 && first.getUUID("Owner").equals(writer.getUUID()),
                "Releasing Use lost the remaining fuse or the owner");

        var own = armed(writer, 1);
        writer.setItemInHand(InteractionHand.MAIN_HAND, own);
        var self = request(writer, PinOverwrite.HELD,
                new SubjectRef.Entity(SubjectRef.Kind.SELF, other.dimension(), writer.getUUID()),
                WriteRequest.Route.SELF, WriteRequest.Evidence.NONE);
        var selfPlan = (WritePlan.Ready) provider.plan(self);
        var selfCommit = context(self);
        var selfReceipt = (Receipt) provider.apply(selfCommit, selfPlan);
        BnrwkEvents.tickStack(writer, own, false, self.gameTime() + 100);
        h.assertTrue(ArmedItems.getPins(own).getCompound(0).getLong("Detonate") == self.gameTime() + 180
                && provider.restore(restore(selfCommit, selfPlan, 100), selfReceipt) == RestoreOutcome.FINISHED,
                "Expiry did not resume the self pin exactly once");
        victim.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        writer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.succeed();
    }

    /** The host has its writer charge for what is on his body and not for what is in his hand, and goes by these names. */
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_own_pin_overwrite")
    public static void aPinInHisHandIsNamedApartFromOneInHisBody(GameTestHelper h) {
        ServerPlayer writer = player(h, "PinBody", 0);
        var level = h.getLevel();
        var himself = new SubjectRef.Entity(SubjectRef.Kind.SELF, level.dimension().location(), writer.getUUID());
        var req = request(writer, PinOverwrite.HELD, himself, WriteRequest.Route.SELF, WriteRequest.Evidence.NONE);
        writer.setItemInHand(InteractionHand.OFF_HAND, armed(writer, 1));
        var held = ((WritePlan.Ready) provider().plan(req)).participants();
        h.assertTrue(held.size() == 1 && held.getFirst().subject() instanceof SubjectRef.Item item
                && item.kind() == SubjectRef.Kind.HELD_ITEM && item.holder().equals(writer.getUUID()),
                "A pin on a thing in his hand is told as " + held);
        writer.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);

        var pin = new ClockBombEntity(level);
        pin.configure(BnrwkAbility.ITEM_DAMAGE, BnrwkAbility.ITEM_RADIUS, 80, false);
        pin.setOwner(writer);
        pin.attachTo(writer, writer.getBoundingBox().getCenter(), Direction.UP, false);
        h.assertTrue(level.addFreshEntity(pin), "No pin in his body");
        try {
            var stuck = ((WritePlan.Ready) provider().plan(req)).participants();
            h.assertTrue(stuck.size() == 1 && stuck.getFirst().subject().equals(himself), "A pin in his body is told as " + stuck);
        } finally {
            pin.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_drop_overwrite")
    public static void pausedClockFollowsItsItemThroughRearmAndPickup(GameTestHelper h) {
        ServerPlayer writer = player(h, "PinClock", 0);
        var provider = provider();
        var level = h.getLevel();
        Zombie mob = EntityType.ZOMBIE.create(level);
        mob.moveTo(writer.position().add(2, 0, 0));
        mob.setNoAi(true);
        h.assertTrue(level.addFreshEntity(mob), "No equipment carrier");
        var drop = new ItemEntity(level, writer.getX(), writer.getY(), writer.getZ(), armed(writer, 1));
        drop.setNoPickUpDelay();
        h.assertTrue(level.addFreshEntity(drop), "No dropped item");
        try {
            var req = request(writer, PinOverwrite.CLOCK,
                    new SubjectRef.Entity(SubjectRef.Kind.ITEM_ENTITY, level.dimension().location(), drop.getUUID()),
                    WriteRequest.Route.CROSSHAIR, WriteRequest.Evidence.NONE);
            var stale = (WritePlan.Ready) provider.plan(req);
            var replacement = armed(writer, 1);
            drop.setItem(replacement);
            var commit = context(req);
            var old = ArmedItems.getPins(replacement).getCompound(0);
            h.assertTrue(provider.apply(commit, stale) instanceof Refusal
                    && PinPause.read(ArmedItems.getPins(drop.getItem()).getCompound(0)) == null,
                    "Stale preview paused a replacement pin");
            var ready = (WritePlan.Ready) provider.plan(req);
            var receipt = (Receipt) provider.apply(commit, ready);
            BnrwkEvents.rearm(drop);
            var live = level.getEntitiesOfClass(ClockBombEntity.class, drop.getBoundingBox().inflate(1),
                    p -> p.isAttachedTo(drop)).getFirst();
            live.tick();
            h.assertTrue(live.pause() != null && live.isHeld() && live.getFuseLeft() == 80
                    && live.pinUid() == old.getLong("Uid"), "Rearm lost the pause or restarted the clock");
            int pickupSlot = writer.getInventory().getFreeSlot();
            drop.playerTouch(writer);
            var undo = restore(commit, ready, 12);
            h.assertTrue(drop.isRemoved() && provider.reconcile(undo, receipt) == RestoreOutcome.ACTIVE
                    && provider.restore(undo, receipt) == RestoreOutcome.RESTORED, "Undo lost the picked-up item");
            var carried = ArmedItems.getPins(writer.getInventory().getItem(pickupSlot)).getCompound(0);
            h.assertTrue(carried.getLong("Uid") == old.getLong("Uid") && PinPause.read(carried) == null
                    && carried.getUUID("Owner").equals(writer.getUUID())
                    && carried.getLong("Detonate") == req.gameTime() + 92, "Pickup changed pin identity or time");
            writer.getInventory().removeItemNoUpdate(pickupSlot);

            mob.setItemSlot(EquipmentSlot.MAINHAND, armed(writer, 1));
            var equipped = request(writer, PinOverwrite.CLOCK,
                    new SubjectRef.Entity(SubjectRef.Kind.MOB, req.target().dimension(), mob.getUUID()),
                    WriteRequest.Route.MARK, WriteRequest.Evidence.NONE);
            var mobPlan = (WritePlan.Ready) provider.plan(equipped);
            var mobCommit = context(equipped);
            var mobReceipt = (Receipt) provider.apply(mobCommit, mobPlan);
            BnrwkEvents.tickStack(mob, mob.getMainHandItem(), false, equipped.gameTime() + 100);
            h.assertTrue(ArmedItems.getPins(mob.getMainHandItem()).getCompound(0).getLong("Detonate")
                    == equipped.gameTime() + 180 && provider.restore(restore(mobCommit, mobPlan, 100), mobReceipt)
                    == RestoreOutcome.FINISHED, "Equipment pause did not expire");
        } finally {
            mob.discard();
            drop.discard();
        }
        h.succeed();
    }

    private static OverwriteProvider provider() {
        return OverwriteProviders.find(PinOverwrite.HANDLER).orElseThrow().provider();
    }

    private static ServerPlayer player(GameTestHelper h, String name, double dz) {
        var player = BnrwkInputPacketGameTests.mockPlayer(h, name);
        BlockPos base = h.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(base);
        player.setNoGravity(true);
        player.teleportTo(h.getLevel(), chunk.getMiddleBlockX() + 0.5, base.getY() + 30,
                chunk.getMiddleBlockZ() + 0.5 + dz, 180, 0);
        return player;
    }

    private static ItemStack armed(ServerPlayer writer, int count) {
        ListTag pins = new ListTag();
        for (int i = 0; i < count; i++) {
            ClockBombEntity pin = new ClockBombEntity(writer.level());
            pin.configure(BnrwkAbility.ITEM_DAMAGE, BnrwkAbility.ITEM_RADIUS, 80 + i, false);
            pin.setOwner(writer);
            pins.add(pin.writeStored());
        }
        var item = new ItemStack(Items.EMERALD);
        ArmedItems.setPins(item, pins);
        return item;
    }

    private static WriteRequest request(ServerPlayer writer, ResourceLocation op, SubjectRef subject,
            WriteRequest.Route route, WriteRequest.Evidence evidence) {
        return new WriteRequest(writer.serverLevel(), writer, writer.server.overworld().getGameTime(), op,
                PinOverwrite.HANDLER, subject, route, DEFAULT, BASE, evidence);
    }

    private static ApplyContext context(WriteRequest request) {
        return new ApplyContext(request, UUID.randomUUID(), request.gameTime(),
                OptionalLong.of(request.gameTime() + 100), Optional.empty());
    }

    private static RestoreContext restore(ApplyContext commit, WritePlan.Ready plan, long elapsed) {
        var req = commit.request();
        return new RestoreContext(req.server(), commit.recordId(), req.writer().getUUID(), req.operationId(),
                req.handlerId(), plan.effective(), plan.participants(), plan.dependency(), req.gameTime(),
                commit.expiresAt(), commit.realmSession(), req.gameTime() + elapsed, Optional.empty(), RestoreContext.Reason.MANUAL);
    }
}
