package rotp.addons.twoh;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.CorpseInterventions;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** Optional integration with the real D4C provider, from server quote through payment and ledger release. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCustodyGameTests {
    private static final String BATCH = "twoh_custody_views";
    private static final ResourceLocation SPRINGS = id("spring_sight");
    private static final ResourceLocation PARTS = id("companion_parts");
    private static final ResourceLocation DIRECTION = id("companion_direction");
    private static final ResourceLocation RELIEF = id("restore_companion_blessings");
    private static final ResourceLocation LINK = id("vessel_link");
    private static final ResourceLocation SUPPRESS = TheWorldOverHeavenAddon.id("corpse_passive_suppression");

    private TwohCustodyGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_d4c", "sbr/" + path);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void springSightTracksOnlyHeldOriginals(GameTestHelper helper) {
        run(helper, scene -> {
            scene.call("springs");
            var writer = scene.writer();
            var world = new Binding(writer, SPRINGS, TargetKind.WORLD, null);
            scene.refuse(new Binding(writer, SPRINGS, TargetKind.SELF, null));
            var original = scene.custody();
            var id = scene.speak(world);
            scene.call("springView", id);
            writer.setPos(writer.position().add(-1, 0, 0));
            scene.call("tickViews");
            scene.call("noSprings", id);
            writer.setPos(writer.position().add(1, 0, 0));
            scene.call("tickViews");
            scene.call("springView", id);
            scene.undo(id);
            scene.call("cleared", id);
            scene.unchanged(original);

            var next = scene.write(world, 15);
            scene.call("springView", next);
            scene.call("claimSpring");
            var claimed = scene.custody();
            scene.call("tickViews");
            scene.call("noSprings", next);
            scene.expire(next, scene.now() + 1200);
            scene.call("cleared", next);
            scene.unchanged(claimed);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionPartsStayPrivateAndAuthentic(GameTestHelper helper) {
        run(helper, scene -> {
            scene.refuse(scene.mark(PARTS, scene.holder("unrelatedCarrier")));
            scene.refuse(scene.mark(PARTS, scene.holder("bossCarrier")));
            var pet = scene.holder("everyPart");
            scene.refuse(new Binding(scene.writer(), PARTS, TargetKind.MARK, pet.getUUID()));
            var binding = scene.mark(PARTS, pet);
            var original = scene.custody();
            var id = scene.write(binding, 15);
            scene.call("allPartsView", id);
            scene.undo(id);
            scene.call("cleared", id);
            scene.unchanged(original);

            var next = scene.write(binding, 15);
            scene.call("allPartsView", next);
            scene.call("staleEyes");
            var stale = scene.custody();
            scene.call("tickViews");
            scene.call("bodyView", next);
            scene.expire(next, scene.now() + 300);
            scene.call("cleared", next);
            scene.unchanged(stale);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionDirectionTracksMissingParts(GameTestHelper helper) {
        run(helper, scene -> {
            var self = new Binding(scene.writer(), DIRECTION, TargetKind.SELF, null);
            scene.refuse(self);
            var pet = scene.holder("missingEyes");
            var original = scene.custody();
            var id = scene.write(self, 15);
            scene.call("directionView", id);
            pet.setPos(scene.writer().position().add(0, 0, 3));
            scene.call("tickViews");
            scene.call("directionView", id);
            scene.undo(id);
            scene.call("cleared", id);
            scene.unchanged(original);

            var next = scene.write(self, 15);
            scene.call("directionView", next);
            scene.call("completeEyes");
            var complete = scene.custody();
            // The farther companion still has a missing heart. Do not silently switch to it.
            scene.call("tickViews");
            scene.call("cleared", next);
            scene.finished(next);
            scene.unchanged(complete);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionReliefPreservesSuppressionDeadline(GameTestHelper helper) {
        run(helper, scene -> {
            var stranger = scene.observer();
            summon(helper, stranger);
            var pet = scene.holder("heartCarrier");
            var original = scene.custody();
            var relief = scene.mark(RELIEF, pet);
            scene.refuse(relief);
            var prior = scene.suppress(pet);
            long deadline = prior.expiresGameTime();
            long cooldown = scene.cooldown();
            helper.assertTrue(cooldown == prior.createdGameTime() + 900, "Wrong 45 second suppression cooldown");
            scene.refuse(scene.mark(stranger, RELIEF, pet));
            scene.heart(false);
            scene.at(deadline - 227);
            var id = scene.write(relief, 30);
            scene.heart(true);
            helper.assertTrue(OverwriteStates.find(pet, prior.id()) == null && authored(stranger, prior.id())
                            && ExternalLedger.contains(stranger.server, prior.id()),
                    "The earlier author's suppression was lost or remained applied");
            var active = OverwriteStates.visibleFind(pet, id);
            helper.assertTrue(active != null && active.expiresGameTime() == deadline && active.soulsPaid() == 30,
                    "Relief did not inherit the original deadline and paid price");
            scene.at(deadline - 149);
            scene.undo(id);
            scene.heart(false);
            helper.assertValueEqual(OverwriteStates.find(pet, prior.id()), prior,
                    "Undo did not resume the exact suppression with its original author and deadline");
            helper.assertValueEqual(pet.getPersistentData().getCompound("rotp_d4c:passive_suppression"),
                    prior.corpseData(), "Native suppression ID or deadline changed");
            helper.assertTrue(scene.cooldown() == cooldown, "Relief changed the suppressor's cooldown");

            var second = scene.write(relief, 30);
            scene.heart(true);
            scene.expire(second, deadline);
            helper.assertFalse(authored(stranger, prior.id()) || ExternalLedger.contains(stranger.server, prior.id())
                    || OverwriteStates.find(pet, prior.id()) != null, "Expired suppression was resurrected");
            scene.heart(true);
            helper.assertTrue(scene.cooldown() == cooldown
                            && CorpseInterventions.quote(stranger, pet, SUPPRESS, "").code() == Code.ALREADY_EXISTS,
                    "The original author bypassed the suppression cooldown");

            scene.at(cooldown);
            var cancelled = scene.suppress(pet);
            // At 45 seconds the original zero-part mark has expired. Reapply it for this new suppression.
            var third = scene.write(scene.mark(RELIEF, pet), 30);
            helper.assertTrue(ExternalLedger.restoreOwn(stranger, cancelled.id()) == RestoreOutcome.RESTORED,
                    "The suppressor could not cancel the suspended original");
            scene.finished(third);
            helper.assertFalse(authored(stranger, cancelled.id()) || OverwriteStates.find(pet, cancelled.id()) != null,
                    "Cancellation recreated the original");
            scene.heart(true);
            scene.unchanged(original);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselSightFollowsServingLink(GameTestHelper helper) {
        run(helper, scene -> {
            var pet = scene.holder("eligibleVessel");
            var link = scene.mark(LINK, pet);
            scene.refuse(link);
            scene.call("startLink");
            // The Corpse is the user's: Love Train itself takes it and gives it back.
            var inTheTrain = scene.custody();
            var id = scene.write(link, 15);
            scene.call("linkView", id);
            scene.undo(id);
            scene.call("cleared", id);
            scene.unchanged(inTheTrain);

            var next = scene.write(link, 15);
            scene.call("linkView", next);
            scene.call("endLink");
            var returned = scene.custody();
            scene.call("tickViews");
            scene.call("cleared", next);
            scene.finished(next);
            scene.refuse(link);
            scene.unchanged(returned);

            // Nobody writes on a creature with a Stand and the whole Corpse (owner, R775), and in Love Train it still has it.
            scene.call("vesselTakesTheCorpse");
            scene.call("startLink");
            var own = scene.mark(LINK, pet);
            helper.assertValueEqual(TwohOverwriteChecks.check(own.player(), own.bound(), own.order()).code(), Code.PROTECTED,
                    "Quote on a vessel whose own Corpse is in Love Train");
            scene.refuse(own);
            scene.call("endLink");
        });
    }

    private static boolean authored(ServerPlayer player, UUID id) {
        return OverwriteStates.authored(player).stream().anyMatch(row -> row.id().equals(id));
    }

    private static void summon(GameTestHelper helper, ServerPlayer player) {
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "Could not summon TWOH for the custody write");
        TwohSoulEnergy.set(player, 500);
    }

    private static void clean(ServerPlayer player) {
        OverwriteMarks.clear(player);
        TwohOverwriteRuntime.clear(player);
        var power = StandPower.get(player);
        if (power != null && power.isSummoned()) power.getPowerType().forceUnsummon(player, power);
    }

    /** Only fixture methods, using public reflection so either add-on still loads independently. */
    private static void run(GameTestHelper helper, Consumer<Scene> test) {
        if (ModList.get().isLoaded("rotp_d4c")) {
            Consumer<Object> accept = fixture -> {
                var scene = new Scene(helper, fixture);
                long now = scene.now();
                try {
                    summon(helper, scene.writer());
                    test.accept(scene);
                } finally {
                    scene.at(now);
                    clean(scene.writer());
                    clean(scene.observer());
                }
            };
            try {
                Class.forName("rotp.addons.d4c.D4CCustodyTestFixtures")
                        .getMethod("run", GameTestHelper.class, Consumer.class).invoke(null, helper, accept);
            } catch (ReflectiveOperationException failure) {
                throw fixtureFailure("run", failure);
            }
        }
        helper.succeed();
    }

    private static RuntimeException fixtureFailure(String method, ReflectiveOperationException failure) {
        if (failure.getCause() instanceof RuntimeException cause) return cause;
        if (failure.getCause() instanceof Error error) throw error;
        return new IllegalStateException("D4C custody fixture " + method + " failed", failure);
    }

    private record Binding(ServerPlayer player, ResourceLocation operation, TargetKind kind, UUID target) {
        TwohOverwriteRuntime.Bound bound() {
            return new TwohOverwriteRuntime.Bound(kind, target, false);
        }

        TwohOverwriteOrder order() {
            TargetMode mode = switch (kind) {
                case WORLD -> TargetMode.WORLD;
                case SELF -> TargetMode.SELF;
                default -> TargetMode.CROSSHAIR;
            };
            return new TwohOverwriteOrder(operation, mode, 0, "", "", false, null);
        }

        ResultCode commit() {
            var ref = new TargetRef(kind, kind == TargetKind.MARK ? 0 : -1);
            return TwohOverwriteWrites.write(player, bound(), ref, order()).code();
        }
    }

    private record Scene(GameTestHelper helper, Object fixture) {
        Object call(String method, Object... args) {
            try {
                var parameters = Arrays.stream(args).map(Object::getClass).toArray(Class<?>[]::new);
                return fixture.getClass().getMethod(method, parameters).invoke(fixture, args);
            } catch (ReflectiveOperationException failure) {
                throw fixtureFailure(method, failure);
            }
        }

        ServerPlayer writer() { return (ServerPlayer) call("writer"); }
        ServerPlayer observer() { return (ServerPlayer) call("observer"); }
        LivingEntity holder(String setup) { return (LivingEntity) call(setup); }
        CompoundTag custody() { return (CompoundTag) call("custody"); }
        long now() { return helper.getLevel().getServer().overworld().getGameTime(); }
        void at(long tick) { helper.getLevel().getServer().getWorldData().overworldData().setGameTime(tick); }

        void unchanged(CompoundTag original) {
            helper.assertValueEqual(custody(), original, "The view changed an original, slot, version, trial or holder");
        }

        Binding mark(ResourceLocation id, LivingEntity entity) {
            return mark(writer(), id, entity);
        }

        Binding mark(ServerPlayer player, ResourceLocation id, LivingEntity entity) {
            OverwriteMarks.clear(player);
            helper.assertTrue(OverwriteMarks.contact(player, entity) && OverwriteMarks.hasMark(player, entity),
                    "Failed to mark " + entity.getType());
            return new Binding(player, id, TargetKind.MARK, entity.getUUID());
        }

        private TwohOverwriteRuntime.Check preview(Binding binding) {
            var player = binding.player();
            long balance = TwohSoulEnergy.get(player);
            var rows = OverwriteStates.authored(player);
            var original = custody();
            var first = TwohOverwriteChecks.check(player, binding.bound(), binding.order());
            var again = TwohOverwriteChecks.check(player, binding.bound(), binding.order());
            helper.assertTrue(first.code() == again.code() && first.cost() == again.cost()
                            && balance == TwohSoulEnergy.get(player) && rows.equals(OverwriteStates.authored(player)),
                    "Preview changed the price, ledger or balance for " + binding.operation());
            unchanged(original);
            call("noView");
            return first;
        }

        void refuse(Binding binding) {
            var player = binding.player();
            var original = custody();
            var rows = OverwriteStates.authored(player);
            long before = TwohSoulEnergy.get(player);
            var quote = preview(binding);
            helper.assertTrue(quote.code() != Code.OK && quote.cost() <= 0, "Wrongly quoted " + binding.operation());
            var result = binding.commit();
            helper.assertTrue(result != ResultCode.SUCCESS && result != ResultCode.CLAMPED
                            && before == TwohSoulEnergy.get(player) && rows.equals(OverwriteStates.authored(player)),
                    "A refused operation settled " + binding.operation());
            unchanged(original);
            call("noView");
        }

        UUID write(Binding binding, long price) {
            var player = binding.player();
            long before = TwohSoulEnergy.get(player);
            var original = custody();
            var quote = preview(binding);
            helper.assertTrue(quote.code() == Code.OK && quote.cost() == price,
                    "Expected " + price + " for " + binding.operation() + ", got " + quote.code() + " / " + quote.cost());
            helper.assertValueEqual(binding.commit(), ResultCode.SUCCESS, "Could not write " + binding.operation());
            helper.assertValueEqual(TwohSoulEnergy.get(player), before - price, "The host must charge exactly once");
            unchanged(original);
            return recordId(binding);
        }

        /** His line stopped on its last tick, then spoken to its end: only the second writes and costs. */
        UUID speak(Binding world) {
            var runtime = new TwohOverwriteRuntime();
            var player = writer();
            var before = custody();
            long balance = TwohSoulEnergy.get(player);
            helper.assertTrue(runtime.openPage(player), "Could not open the Truth Page for spring sight");
            at(now() + inscribe(world, 7).requiredTicks() - 1);
            tickLedger();
            helper.assertTrue(runtime.stopWrite(player, true) && OverwriteStates.authored(player).isEmpty()
                            && TwohSoulEnergy.get(player) == balance, "Spring sight was cast before the line ended, or stopping it cost");
            call("noView");
            unchanged(before);
            at(now() + inscribe(world, 8).requiredTicks());
            tickLedger();
            helper.assertTrue(TwohSoulEnergy.get(player) == balance - 15, "The spoken write did not settle exactly once");
            unchanged(before);
            return recordId(world);
        }

        /** Quoted and written as the page does it; what the client is told of the charge. */
        private OverwriteChargeV2Payload inscribe(Binding world, int request) {
            var player = writer();
            var page = TwohOverwriteRuntime.state(player).session;
            var ref = new TargetRef(TargetKind.WORLD, -1);
            var wire = world.order().wire(-1);
            var selection = new OverwriteQuotes.Selection(ref, wire);
            TwohOverwriteChecks.quoteOperations(player, new OverwriteQuotes.Request(page.nonce(), request, List.of(selection)));
            var reply = (OverwriteQuotes.Reply) call("lastPayload", OverwriteQuotes.Reply.class);
            helper.assertTrue(reply.nonce().equals(page.nonce()) && reply.requestId() == request && reply.quotes().size() == 1,
                    "The page did not return the spring sight quote");
            var quote = reply.quotes().getFirst();
            helper.assertTrue(quote.selection().equals(selection) && quote.status() == Code.OK && quote.souls() == 15
                            && quote.quoteId() != null && quote.detail() != null && quote.detail().durationTicks() == 1200,
                    "The world row has no redeemable 60 second sight quote");
            TwohOverwriteWrites.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), ref,
                    wire.withQuoteId(quote.quoteId()), -1));
            var start = (OverwriteChargeV2Payload) call("lastPayload", OverwriteChargeV2Payload.class);
            helper.assertTrue(start.phase() == ChargePhase.START && start.cost() == 15
                            && start.requiredTicks() == TwohVoice.ChargeLine.THIS_IS_THE_TRUTH.ticks,
                    "Writing spring sight must start his line at the quoted price: " + start);
            return start;
        }

        private UUID recordId(Binding binding) {
            var player = binding.player();
            var rows = OverwriteStates.authored(player).stream()
                    .filter(row -> row.operation().equals(binding.operation())).toList();
            helper.assertTrue(rows.size() == 1 && player.getUUID().equals(rows.getFirst().author())
                            && ExternalLedger.contains(player.server, rows.getFirst().id()),
                    "Missing or duplicate authored custody row for " + binding.operation());
            return rows.getFirst().id();
        }

        void finished(UUID id) {
            helper.assertFalse(ExternalLedger.contains(writer().server, id) || authored(writer(), id),
                    "The completed custody operation still occupies a ledger row " + id);
        }

        void undo(UUID id) {
            long balance = TwohSoulEnergy.get(writer());
            helper.assertTrue(ExternalLedger.restoreOwn(observer(), id) != RestoreOutcome.RESTORED
                    && authored(writer(), id), "A bystander undid the writer's view");
            helper.assertValueEqual(ExternalLedger.restoreOwn(writer(), id), RestoreOutcome.RESTORED,
                    "The author could not undo the custody operation");
            helper.assertValueEqual(TwohSoulEnergy.get(writer()), balance, "Undo changed the writer's souls");
            finished(id);
        }

        void expire(UUID id, long end) {
            at(end - 1);
            tickLedger();
            helper.assertTrue(authored(writer(), id), "The custody operation expired early");
            at(end);
            tickLedger();
            finished(id);
        }

        private void tickLedger() {
            NeoForge.EVENT_BUS.post(new ServerTickEvent.Post(() -> true, writer().server));
        }

        OverwriteStates.StateRecord suppress(LivingEntity target) {
            helper.assertTrue(CorpseInterventions.apply(observer(), target, SUPPRESS, "", 30),
                    "The earlier suppression failed");
            var rows = OverwriteStates.records(target).stream().filter(row -> row.operation().equals(SUPPRESS)).toList();
            helper.assertTrue(rows.size() == 1 && rows.getFirst().expiresGameTime() == now() + 300,
                    "The earlier suppression lacks its 15 second deadline");
            heart(false);
            return rows.getFirst();
        }

        long cooldown() {
            return observer().getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(SUPPRESS + "_until");
        }

        void heart(boolean active) {
            helper.assertValueEqual((boolean) call("heartActive"), active, "Wrong passive heart state");
        }
    }
}
