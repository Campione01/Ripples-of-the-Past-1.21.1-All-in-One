package rotp.addons.frosttraveler.gametest;

import static rotp.addons.frosttraveler.overwrite.CreamStarterOverwriteProvider.DEFORM_ENTRY;
import static rotp.addons.frosttraveler.overwrite.CreamStarterOverwriteProvider.HANDLER_ID;
import static rotp.addons.frosttraveler.overwrite.CreamStarterOverwriteProvider.HEAL_WINDOW;
import static rotp.addons.frosttraveler.overwrite.CreamStarterOverwriteProvider.SPRAY_CHARGES;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.FrostTravelerEvents;
import rotp.addons.frosttraveler.ability.CreamStandActionAbility.Operation;
import rotp.addons.frosttraveler.gametest.FrostStandTaskGameTests.Scene;
import rotp.addons.frosttraveler.overwrite.SprayDoseOverwriteProvider;
import rotp.addons.frosttraveler.state.CreamStarterService;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.powersystem.ability.controls.InputMethod;

@GameTestHolder("frost_injection")
@PrefixGameTestTemplate(false)
public final class CreamStarterOverwriteGameTests {
    private static final String AREA = "fixture_area";
    private static final TierView TIER = new TierView(Set.of(), Map.of(), Map.of(), false);

    private CreamStarterOverwriteGameTests() {}

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void creamProvidersAcceptEveryRegisteredOperation(GameTestHelper helper) {
        var registry = OverwriteProviders.snapshot();
        var owner = registry.find(FrostTravelerAddon.id("cream_starter")).orElseThrow();
        var spray = registry.find(FrostTravelerAddon.id("spray_dose")).orElseThrow();
        helper.assertTrue(owner.owner().equals("rotp_zcs") && spray.owner().equals("rotp_zcs")
                        && owner.schemas().keySet().equals(Set.of(SPRAY_CHARGES, HEAL_WINDOW, DEFORM_ENTRY))
                        && spray.schemas().keySet().equals(Set.of(SprayDoseOverwriteProvider.ATTACK_DOSE,
                                SprayDoseOverwriteProvider.HEALING_DOSE)),
                "Both Cream Starter handlers must expose all five operations");
        for (var kind : List.of(Kind.SELF, Kind.PLAYER)) {
            var doses = owner.schemas().get(SPRAY_CHARGES);
            helper.assertTrue(doses.accepts(kind, args(0, "")) && doses.accepts(kind, args(60, ""))
                            && !doses.accepts(kind, args(61, "")), "Dose range must be 0–60");
            var window = owner.schemas().get(HEAL_WINDOW);
            helper.assertTrue(window.accepts(kind, args(0, "end")) && window.accepts(kind, args(20, "shorten"))
                            && window.accepts(kind, args(1, "extend")) && !window.accepts(kind, args(21, "extend")),
                    "Treatment options or limits differ");
        }
        var passage = owner.schemas().get(DEFORM_ENTRY);
        helper.assertTrue(passage.accepts(Kind.SELF, args(0, "")) && passage.accepts(Kind.PLAYER, args(0, ""))
                        && owner.schemas().values().stream().flatMap(schema -> schema.modes().values().stream())
                                .allMatch(mode -> mode.selfAccess() == OperationSchema.SelfAccess.DIRECT),
                "Cream Starter must address the selected sprayer owner directly, including Slip Through");
        for (var schema : spray.schemas().values()) {
            helper.assertTrue(schema.accepts(Kind.PROJECTILE, args(0, "")), "Invalid shot " + schema.operationId());
        }
        helper.succeed();
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void zeroDosesClearTheCanAndUndoFitsRemainingFlesh(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, true)) {
            var user = (ServerPlayer) scene.player;
            var state = CreamStarterService.state(user);
            var can = user.getMainHandItem();
            var clear = self(user, SPRAY_CHARGES, 0, "");
            helper.assertTrue(provider().plan(clear) instanceof Refusal, "An empty can accepted an overwrite");
            var medicine = new PotionContents(Potions.SWIFTNESS);
            state.infuse(medicine);
            CreamStarterService.syncStateToStack(user, can);
            var ready = preview(helper, clear);
            helper.assertTrue(state.infusion().shots() == 60 && state.infusion().equals(can.get(FrostTravelerAddon.SPRAY_INFUSION)),
                    "A preview spent medicine");
            Applied write = commit(helper, clear, ready);
            helper.assertTrue(state.infusion() == null && can.get(FrostTravelerAddon.SPRAY_INFUSION) == null,
                    "Zero must remove the infusion from the attachment and the can");
            var access = helper.getLevel().registryAccess();
            state.deserializeNBT(access, state.serializeNBT(access));
            state.setAmmo(7);
            helper.assertTrue(provider().reconcile(write.context(), write.receipt()) == RestoreOutcome.ACTIVE,
                    "The zero-dose receipt lost ownership across a save");
            helper.assertTrue(write.undo() == RestoreOutcome.RESTORED && state.infusion().shots() == 7
                            && state.infusion().potion().equals(medicine) && state.ammo() == 7
                            && state.infusion().equals(can.get(FrostTravelerAddon.SPRAY_INFUSION))
                            && user.getInventory().countItem(Items.GLASS_BOTTLE) == 0 && scene.bottles().isEmpty(),
                    "Undo must restore the saved medicine within the present tank without creating bottles");
            helper.assertTrue(write.undo() != RestoreOutcome.RESTORED
                            && provider().plan(self(user, SPRAY_CHARGES, 8, "")) instanceof Refusal
                            && state.infusion().shots() == 7, "A second undo or over-capacity plan changed the tank");
            helper.succeed();
        }
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void anotherOwnersSprayerRejectsAStaleInfusion(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, true)) {
            var owner = (ServerPlayer) scene.player;
            var writer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SprayWriter"));
            var state = CreamStarterService.state(owner);
            var medicine = new PotionContents(Potions.POISON);
            state.infuse(medicine);
            var can = owner.getMainHandItem();
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var set = request(writer, owner, Kind.PLAYER, SPRAY_CHARGES, args(12, ""), WriteRequest.Evidence.NONE);
            helper.assertTrue(provider().plan(set) instanceof Refusal && state.infusion().shots() == 60,
                    "A missing owned can accepted a write");
            owner.setItemInHand(InteractionHand.OFF_HAND, can);
            CreamStarterService.syncStateToStack(owner, can);
            var stale = preview(helper, set);
            state.infuse(medicine);
            helper.assertTrue(provider().apply(context(set, stale), stale) instanceof Refusal
                            && state.infusion().shots() == 60, "A same-potion reload must invalidate a preview");
            Applied write = commit(helper, set, preview(helper, set));
            helper.assertTrue(state.infusion().shots() == 12 && state.infusion().equals(can.get(FrostTravelerAddon.SPRAY_INFUSION))
                            && !writer.hasData(FrostTravelerAddon.CREAM_STATE),
                    "The new dose count must reach the selected owner's offhand only");
            state.infuse(new PotionContents(Potions.SWIFTNESS));
            CreamStarterService.syncStateToStack(owner, can);
            helper.assertTrue(write.undo() == RestoreOutcome.SUPERSEDED
                            && state.infusion().potion().equals(new PotionContents(Potions.SWIFTNESS)),
                    "Undo replaced a later infusion");
            helper.succeed();
        }
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void undoGivesBackOnlyTheDosesNotSprayedSinceTheWrite(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, true)) {
            var owner = (ServerPlayer) scene.player;
            var writer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DoseWriter"));
            var state = CreamStarterService.state(owner);
            state.infuse(new PotionContents(Potions.POISON));
            CreamStarterService.syncStateToStack(owner, owner.getMainHandItem());
            helper.assertTrue(state.infusion().shots() == 60, "setup: the can did not hold 60 doses");
            var set = request(writer, owner, Kind.PLAYER, SPRAY_CHARGES, args(12, ""), WriteRequest.Evidence.NONE);
            Applied write = commit(helper, set, preview(helper, set));
            for (int shot = 0; shot < 5; shot++) {
                state.onSprayEmitted(state.infusion().potion(), false);
            }
            helper.assertTrue(state.infusion().shots() == 7, "setup: five sprays did not spend five doses");
            helper.assertTrue(write.undo() == RestoreOutcome.RESTORED && state.infusion().shots() == 55,
                    "Undo gave back doses sprayed since the write: " + state.infusion().shots() + " instead of 55, flesh "
                            + state.ammo());
            helper.succeed();
        }
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void treatmentUndoChangesOnlyPendingPaidTime(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, true)) {
            var user = (ServerPlayer) scene.player;
            var state = CreamStarterService.state(user);
            var heal = scene.ability(FrostTravelerAddon.CS_HEAL_NAME, Operation.HEAL);
            var shorten = self(user, HEAL_WINDOW, 20, "shorten");
            helper.assertTrue(provider().plan(shorten) instanceof Refusal, "Idle user gained a treatment");
            user.setHealth(5);
            int ammo = state.ammo();
            float stamina = scene.power.getStamina();
            var hold = scene.press(heal, InputMethod.HOLD);
            scene.tick(5);
            helper.assertTrue(provider().plan(self(user, HEAL_WINDOW, 1, "extend")) instanceof Refusal
                            && hold.getPhaseTicksLeft() == 55, "Extension exceeded the total 60-tick cap");
            var ready = preview(helper, shorten);
            var resisted = new ApplyContext(shorten, UUID.randomUUID(), shorten.gameTime(),
                    OptionalLong.of(shorten.gameTime() + 15), Optional.empty());
            Applied write = commit(helper, resisted, ready);
            helper.assertTrue(hold.getPhaseTicksLeft() == 35 && hold.getPhaseTick() == 5,
                    "Shortening the window changed the number of grafts already paid");
            scene.tick(15);
            helper.assertTrue(write.expire() == RestoreOutcome.RESTORED && hold.getPhaseTicksLeft() == 40
                            && user.getHealth() == 10 && state.ammo() == ammo - 100
                            && scene.power.getStamina() == stamina - 160,
                    "Early expiry must reveal pending time with 20 grafts costing 100 flesh and 160 stamina for 5 HP");
            Applied shorter = commit(helper, shorten, preview(helper, shorten));
            var extend = self(user, HEAL_WINDOW, 20, "extend");
            Applied longer = commit(helper, extend, preview(helper, extend));
            helper.assertTrue(hold.getPhaseTicksLeft() == 40 && shorter.undo() == RestoreOutcome.SUPERSEDED,
                    "A previous receipt overwrote a newer treatment window");
            scene.tick(1);
            helper.assertTrue(longer.undo() == RestoreOutcome.RESTORED && hold.getPhaseTicksLeft() == 19
                            && user.getHealth() == 10.25F && state.ammo() == ammo - 105,
                    "Undo of an extension replayed or refunded the paid tick");
            var end = self(user, HEAL_WINDOW, 0, "end");
            Applied ended = commit(helper, end, preview(helper, end));
            scene.tick(1);
            helper.assertTrue(hold.isOver() && scene.power.getAbilityCooldown(heal.name()) == 20
                            && ended.undo() == RestoreOutcome.FINISHED && user.getHealth() == 10.25F,
                    "Ending treatment must retain cooldown without reviving a completed hold");
            helper.succeed();
        }
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void aHeavyHitEndsTheEditedTreatment(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, true)) {
            var user = (ServerPlayer) scene.player;
            var writer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "GraftWriter"));
            var heal = scene.ability(FrostTravelerAddon.CS_HEAL_NAME, Operation.HEAL);
            user.setHealth(10);
            var action = scene.press(heal, InputMethod.HOLD);
            var edit = request(writer, user, Kind.PLAYER, HEAL_WINDOW, args(10, "shorten"), WriteRequest.Evidence.NONE);
            Applied write = commit(helper, edit, preview(helper, edit));
            scene.tick(1);
            float stamina = scene.power.getStamina();
            int ammo = CreamStarterService.state(user).ammo();
            var stale = preview(helper, edit);
            FrostTravelerEvents.onIncomingDamage(new LivingIncomingDamageEvent(user,
                    new DamageContainer(user.damageSources().generic(), 10.5F)));
            scene.tick(1);
            helper.assertTrue(action.isOver() && scene.power.getAbilityCooldown(heal.name()) == 20
                            && provider().apply(context(edit, stale), stale) instanceof Refusal
                            && write.undo() == RestoreOutcome.FINISHED && scene.power.getStamina() == stamina
                            && CreamStarterService.state(user).ammo() == ammo && user.getHealth() == 10.25F,
                    "A heavy hit must end the same hold, with no later graft, refund or stale restart");
            helper.succeed();
        }
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void passageUndoUsesTheOriginalOpeningAndCharge(GameTestHelper helper) {
        var user = new TransitPlayer(helper);
        try (Scene scene = new Scene(helper, user)) {
            BlockPos bars = scene.block(2, 13, 1);
            BlockPos exit = bars.east();
            var level = helper.getLevel();
            level.setBlockAndUpdate(bars, Blocks.IRON_BARS.defaultBlockState());
            level.setBlockAndUpdate(exit.below(), Blocks.STONE.defaultBlockState());
            try {
                var cancel = self(user, DEFORM_ENTRY, 0, "");
                helper.assertTrue(provider().plan(cancel) instanceof Refusal, "An idle user gained a transit");
                var deform = scene.ability(FrostTravelerAddon.CS_DEFORM_NAME, Operation.DEFORM);
                scene.turn(-90, 0);
                var charge = scene.press(deform, InputMethod.HOLD);
                scene.tick(3);
                int ammo = CreamStarterService.state(user).ammo();
                float stamina = scene.power.getStamina();
                var ready = preview(helper, cancel);
                helper.assertTrue(ready.durationTicks() == 12 && ready.price().resourceCosts().isEmpty(),
                        "Cancellation must stay free and fit the original charge");
                Applied write = commit(helper, cancel, ready);
                scene.tick(2);
                scene.turn(180, 0);
                helper.assertTrue(write.undo() == RestoreOutcome.RESTORED && charge.getPhaseTicksLeft() == 10,
                        "Restoring the original direction restarted the charge");
                scene.runToEnd(charge);
                helper.assertTrue(user.teleports == 1 && user.exit.distanceToSqr(Vec3.atBottomCenterOf(exit)) < 1.0E-6D
                                && CreamStarterService.state(user).ammo() == ammo && scene.power.getStamina() == stamina,
                        "Slip Through must perform once at the original exit without payment");
                scene.turn(-90, 0);
                charge = scene.press(deform, InputMethod.HOLD);
                Applied cancelled = commit(helper, cancel, preview(helper, cancel));
                scene.runToEnd(charge);
                helper.assertTrue(user.teleports == 1 && cancelled.undo() == RestoreOutcome.FINISHED,
                        "A cancelled or completed passage teleported the user again");
            } finally {
                level.setBlockAndUpdate(bars, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(exit.below(), Blocks.AIR.defaultBlockState());
            }
            helper.succeed();
        }
    }

    @GameTest(template = AREA, templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void passageTargetsSelectedPlayerAndRechecksCollision(GameTestHelper helper) {
        var user = new TransitPlayer(helper);
        var level = helper.getLevel();
        var writer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PassageWriter"));
        try (Scene scene = new Scene(helper, user); Scene author = new Scene(helper, writer)) {
            writer.setPos(Vec3.atBottomCenterOf(scene.block(5, 12, 1)));
            author.power.getSummonedStandEntity().setPos(writer.position());
            var bars = scene.block(2, 13, 1);
            level.setBlockAndUpdate(bars, Blocks.IRON_BARS.defaultBlockState());
            try {
                scene.turn(-90, 0);
                var deform = scene.ability(FrostTravelerAddon.CS_DEFORM_NAME, Operation.DEFORM);
                var charge = scene.press(deform, InputMethod.HOLD);
                scene.tick(3);
                var marked = new WriteRequest.Evidence(Optional.of(user.getUUID()), Optional.empty(),
                        Optional.empty(), Optional.empty());
                var cancel = request(writer, user, Kind.PLAYER, DEFORM_ENTRY, args(0, ""), marked);
                var plan = preview(helper, cancel);
                helper.assertTrue(plan.participants().getFirst().subject().equals(cancel.target())
                                && provider().plan(request(writer, user, Kind.SELF, DEFORM_ENTRY, args(0, ""),
                                        WriteRequest.Evidence.NONE)) instanceof Refusal
                                && charge.getPhaseTicksLeft() == 12,
                        "Slip Through must preview the selected player and reject a borrowed self identity");
                level.setBlockAndUpdate(bars.east(), Blocks.GLASS.defaultBlockState());
                helper.assertTrue(provider().apply(context(cancel, plan), plan) instanceof Refusal,
                        "A newly blocked exit accepted an earlier preview");
                level.setBlockAndUpdate(bars.east(), Blocks.AIR.defaultBlockState());
                Applied write = commit(helper, cancel, plan);
                helper.assertTrue(!CreamStarterService.heldOwnedSprayer(user).isEmpty()
                                && !CreamStarterService.heldOwnedSprayer(writer).isEmpty()
                                && provider().reconcile(write.context(), write.receipt()) == RestoreOutcome.ACTIVE,
                        "The selected charge must be cancelled without moving either sprayer");
                level.setBlockAndUpdate(bars.east(), Blocks.GLASS.defaultBlockState());
                helper.assertTrue(write.undo() == RestoreOutcome.CONFLICT, "Undo ignored a new obstacle");
                scene.runToEnd(charge);
                helper.assertTrue(user.teleports == 0 && write.undo() == RestoreOutcome.FINISHED
                                && provider().apply(context(cancel, plan), plan) instanceof Refusal,
                        "Blocked entrance survived interruption");
                level.setBlockAndUpdate(bars.east(), Blocks.AIR.defaultBlockState());
                charge = scene.press(deform, InputMethod.HOLD);
                Applied released = commit(helper, cancel, preview(helper, cancel));
                scene.release();
                helper.assertTrue(charge.isOver() && released.undo() == RestoreOutcome.FINISHED && user.teleports == 0,
                        "Undo resurrected a released passage");
            } finally {
                level.setBlockAndUpdate(bars, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(bars.east(), Blocks.AIR.defaultBlockState());
            }
            helper.succeed();
        }
    }

    private static WriteRequest.Parameters args(double magnitude, String option) {
        return new WriteRequest.Parameters(magnitude, option, "", false, Map.of());
    }

    private static WriteRequest self(ServerPlayer user, ResourceLocation op, int magnitude, String option) {
        return request(user, user, Kind.SELF, op, args(magnitude, option), WriteRequest.Evidence.NONE);
    }

    private static WriteRequest request(ServerPlayer writer, ServerPlayer owner, Kind kind, ResourceLocation op,
            WriteRequest.Parameters parameters, WriteRequest.Evidence evidence) {
        var level = owner.serverLevel();
        var target = new SubjectRef.Entity(kind, level.dimension().location(), owner.getUUID());
        return new WriteRequest(level, writer, level.getGameTime(), op, HANDLER_ID, target,
                kind == Kind.SELF ? WriteRequest.Route.SELF : WriteRequest.Route.MARK, parameters, TIER, evidence);
    }

    private static OverwriteProvider provider() {
        return OverwriteProviders.find(HANDLER_ID).orElseThrow().provider();
    }

    private static WritePlan.Ready preview(GameTestHelper helper, WriteRequest request) {
        var plan = provider().plan(request);
        helper.assertTrue(plan instanceof WritePlan.Ready && plan.equals(provider().plan(request)),
                "Expected a stable preview for " + request.operationId() + ", got " + plan);
        return (WritePlan.Ready) plan;
    }

    private static ApplyContext context(WriteRequest request, WritePlan.Ready ready) {
        return new ApplyContext(request, UUID.randomUUID(), request.gameTime(), ready.durationTicks() == 0
                ? OptionalLong.empty() : OptionalLong.of(request.gameTime() + ready.durationTicks()), Optional.empty());
    }

    private static Applied commit(GameTestHelper helper, WriteRequest request, WritePlan.Ready ready) {
        return commit(helper, context(request, ready), ready);
    }

    private static Applied commit(GameTestHelper helper, ApplyContext applied, WritePlan.Ready ready) {
        WriteRequest request = applied.request();
        var result = provider().apply(applied, ready);
        helper.assertTrue(result instanceof Receipt, "Commit refused for " + request.operationId() + ", got " + result);
        var receipt = (Receipt) result;
        var restore = new RestoreContext(request.server(), applied.recordId(), request.writer().getUUID(),
                request.operationId(), HANDLER_ID, ready.effective(), ready.participants(), ready.dependency(),
                applied.gameTime(), applied.expiresAt(), applied.realmSession(), request.gameTime(), Optional.empty(),
                RestoreContext.Reason.MANUAL);
        return new Applied(restore, new Receipt(receipt.version(), receipt.data()));
    }

    private record Applied(RestoreContext context, Receipt receipt) {
        RestoreOutcome undo() {
            return provider().restore(context, receipt);
        }

        RestoreOutcome expire() {
            return provider().restore(new RestoreContext(context.server(), context.recordId(), context.authorId(),
                    context.operationId(), context.handlerId(), context.effective(), context.participants(),
                    context.dependency(), context.createdAt(), context.expiresAt(), context.realmSession(),
                    context.expiresAt().orElseThrow(), Optional.empty(), RestoreContext.Reason.EXPIRED), receipt);
        }
    }

    /** The fake connection drops teleport packets. Capture the actual destination requested by the server. */
    private static final class TransitPlayer extends FakePlayer {
        private int teleports;
        private Vec3 exit;

        private TransitPlayer(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "PassageUser"));
        }

        @Override
        public void teleportTo(double x, double y, double z) {
            teleports++;
            exit = new Vec3(x, y, z);
        }
    }
}
