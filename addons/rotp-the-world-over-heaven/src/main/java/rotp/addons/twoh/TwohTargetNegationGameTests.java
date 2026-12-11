package rotp.addons.twoh;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTargetNegationGameTests {
    private static final ResourceLocation OPERATION = TheWorldOverHeavenAddon.id("negate_target");
    private static final String D4C = "rotp_d4c";
    private static final ResourceLocation LEFT_EYE = ResourceLocation.fromNamespaceAndPath(D4C, "saint_corpse_left_eye");
    private static final TwohOverwriteOrder ORDER =
            new TwohOverwriteOrder(OPERATION, TargetMode.CROSSHAIR, 0, "", "", false, null);
    private static final long STARTING_SOULS = 200;

    private TwohTargetNegationGameTests() {}

    @GameTest(template = "empty", batch = "twoh_target_negation", timeoutTicks = 500)
    public static void negateTargetRechecksTheExact32BlockBoundary(GameTestHelper helper) {
        var author = author(helper);
        var target = cow(helper);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300);
        target.setHealth(300);
        place(author, target, 32);
        var runtime = new TwohOverwriteRuntime();
        var binding = armMarked(helper, runtime, author, target);
        var atBoundary = TwohOverwriteRuntime.check(author, binding, ORDER);
        helper.assertTrue(atBoundary.code() == Code.OK && atBoundary.cost() == expectedPrice()
                        && TwohOverwriteRuntime.standFor(author) != null && !CorpsePower.partIds(author).contains(LEFT_EYE),
                "A living mark at exactly 32 blocks must cost base 75 with T=1, even with 300 max health");

        place(author, target, 32.01);
        helper.assertTrue(TwohOverwriteRuntime.check(author, binding, ORDER).code() == Code.OUT_OF_REACH,
                "A mark just beyond 32 blocks was allowed without the left eye");
        place(author, target, 40);
        helper.assertTrue(!runtime.startCharge(author) && TwohSoulEnergy.get(author) == STARTING_SOULS,
                "Starting at 40 blocks without the left eye charged or spent souls");

        place(author, target, 32);
        helper.assertTrue(runtime.startCharge(author), "Exactly 32 blocks should start a charge without the left eye");
        helper.runAfterDelay(holdTicks(author), () -> {
            place(author, target, 40);
            helper.assertTrue(TwohOverwriteRuntime.charging(author),
                    "The charge must still exist when release rechecks the target");
            var calls = new AtomicInteger();
            Consumer<StandNullificationEvent.Others> witness = event -> {
                if (event.getSource().equals(OPERATION) && event.getCaster() == author) calls.incrementAndGet();
            };
            NeoForge.EVENT_BUS.addListener(StandNullificationEvent.Others.class, witness);
            try {
                runtime.releaseCharge(author, true);
                helper.assertTrue(calls.get() == 0 && TwohSoulEnergy.get(author) == STARTING_SOULS,
                        "Releasing at 40 blocks without the left eye dispatched negation or spent souls");
            } finally {
                NeoForge.EVENT_BUS.unregister(witness);
            }

            place(author, target, 32);
            helper.assertTrue(runtime.startCharge(author), "Boundary charge did not restart after the refused release");
            helper.runAfterDelay(holdTicks(author), () -> {
                runtime.releaseCharge(author, true);
                helper.assertTrue(TwohSoulEnergy.get(author) == STARTING_SOULS - expectedPrice(),
                        "The 32-block charge missed or paid a different price");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_target_negation", timeoutTicks = 500)
    public static void negateTargetLeftEyeWithPvpOffPostsOneExactCallback(GameTestHelper helper) {
        if (!ModList.get().isLoaded(D4C)) {
            helper.succeed();
            return;
        }
        var author = author(helper);
        var target = new TwohMockPlayer(helper);
        target.setNoGravity(true);
        helper.getLevel().addNewPlayer(target);
        place(author, target, 40);
        var bystander = cow(helper);
        place(author, bystander, 40.1);
        target.addEffect(new MobEffectInstance(MobEffects.POISON, 800));
        helper.assertTrue(LivingOverwriteHandlers.apply(author, target,
                        OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("effect_beneficial")),
                        "minecraft:speed", 1, null, 20),
                "Could not write a standing overwrite for the preservation witness");

        publishLeftEye(helper, author);
        var runtime = new TwohOverwriteRuntime();
        var server = helper.getLevel().getServer();
        var wasPvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(false);
            var binding = armMarked(helper, runtime, author, target);
            helper.assertTrue(TwohOverwriteRuntime.check(author, binding, ORDER).cost() == expectedPrice()
                            && runtime.startCharge(author),
                    "With the left eye and PvP off, a valid 40-block player mark should begin charging at T=1");
        } finally {
            server.setPvpAllowed(wasPvp);
        }

        helper.runAfterDelay(holdTicks(author), () -> {
            place(author, target, 40);
            place(author, bystander, 40.1);
            var calls = new AtomicInteger();
            var strayPhases = new AtomicInteger();
            Consumer<StandNullificationEvent.Others> witness = event -> {
                if (!event.getSource().equals(OPERATION) || event.getCaster() != author) return;
                calls.incrementAndGet();
                helper.assertTrue(event.isContact() && event.isTargetMode() && event.getTarget() == target
                                && event.getContactBodies().equals(List.of(target))
                                && event.isProtectedOwner(author.getUUID()) && event.isProtectedOwner(target.getUUID())
                                && event.isInRange(target) && !event.isInRange(author) && !event.isInRange(bystander)
                                && !event.isProtectedOwner(bystander.getUUID()),
                        "Target negation was dispatched outside its selected body or missed protected ownership");
            };
            Consumer<StandNullificationEvent.Time> time = event -> {
                if (event.getSource().equals(OPERATION) && event.getCaster() == author) strayPhases.incrementAndGet();
            };
            Consumer<StandNullificationEvent.PlayerPowers> powers = event -> {
                if (event.getSource().equals(OPERATION) && event.getCaster() == author) strayPhases.incrementAndGet();
            };
            NeoForge.EVENT_BUS.addListener(StandNullificationEvent.Others.class, witness);
            NeoForge.EVENT_BUS.addListener(StandNullificationEvent.Time.class, time);
            NeoForge.EVENT_BUS.addListener(StandNullificationEvent.PlayerPowers.class, powers);
            try {
                server.setPvpAllowed(false);
                helper.assertTrue(TwohOverwriteRuntime.charging(author), "The eye-enabled charge was lost before release");
                runtime.releaseCharge(author, true);
                runtime.releaseCharge(author, true);
                helper.assertTrue(calls.get() == 1 && strayPhases.get() == 0
                                && TwohSoulEnergy.get(author) == STARTING_SOULS - expectedPrice(),
                        "The marked player must receive one Others callback and exactly one soul charge with PvP off");
                helper.assertTrue(target.hasEffect(MobEffects.POISON) && target.hasEffect(MobEffects.MOVEMENT_SPEED)
                                && !OverwriteStates.records(target).isEmpty(),
                        "Target negation removed a plain potion or a standing TWOH overwrite");
            } finally {
                server.setPvpAllowed(wasPvp);
                NeoForge.EVENT_BUS.unregister(witness);
                NeoForge.EVENT_BUS.unregister(time);
                NeoForge.EVENT_BUS.unregister(powers);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_target_negation")
    public static void negateTargetRequiresALiveOtherBodyAndContactOrMark(GameTestHelper helper) {
        var author = author(helper);
        var target = cow(helper);
        var stand = TwohOverwriteRuntime.standFor(author);
        place(author, target, 2);
        stand.moveTo(target.position().add(-0.5, 0, 0));
        var contact = new Bound(TargetKind.CROSSHAIR, target.getUUID(), true);
        var unproven = new Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
        var missingMark = new Bound(TargetKind.MARK, target.getUUID(), false);
        var self = new Bound(TargetKind.SELF, null, false);
        helper.assertTrue(!OverwriteMarks.hasMark(author, target)
                        && TwohOverwriteRuntime.check(author, contact, ORDER).code() == Code.OK
                        && TwohOverwriteRuntime.check(author, unproven, ORDER).code() == Code.WRONG_TARGET
                        && TwohOverwriteRuntime.check(author, missingMark, ORDER).code() == Code.TARGET_LOST
                        && TwohOverwriteRuntime.check(author, self, ORDER).code() == Code.WRONG_TARGET,
                "Negation must accept live contact and refuse self, an unproven selection and a missing mark");
        stand.moveTo(target.position().add(20, 0, 0));
        helper.assertTrue(TwohOverwriteRuntime.check(author, contact, ORDER).code() == Code.TARGET_LOST,
                "A previously selected body with no mark remained valid after physical contact broke");
        target.discard();
        helper.assertTrue(TwohOverwriteRuntime.check(author, contact, ORDER).code() == Code.TARGET_LOST,
                "A removed target remained valid");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_target_negation", timeoutTicks = 500)
    public static void negateTargetStopsOneTuskSpinAt40WithPvpOff(GameTestHelper helper) {
        if (!ModList.get().isLoaded(D4C) || !ModList.get().isLoaded("rotp_t")) {
            helper.succeed();
            return;
        }
        var author = author(helper);
        var target = new TwohMockPlayer(helper);
        target.setNoGravity(true);
        helper.getLevel().addNewPlayer(target);
        place(author, target, 40);
        var nearby = cow(helper);
        var spinOwner = new TwohMockPlayer(helper);
        var hamon = PowerClass.PLAYER_POWER.attachGet(target);
        hamon.setPowerType(ModPlayerPowers.HAMON.get());
        publishLeftEye(helper, author);
        var server = author.serverLevel().getServer();
        var runtime = new TwohOverwriteRuntime();
        boolean wasPvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(false);
            var binding = armMarked(helper, runtime, author, target);
            helper.assertTrue(TwohOverwriteRuntime.check(author, binding, ORDER).cost() == 75
                            && runtime.startCharge(author),
                    "The 40-block teammate rescue did not start with PvP off and a 75-soul quote");
        } finally {
            server.setPvpAllowed(wasPvp);
        }

        helper.runAfterDelay(holdTicks(author), () -> {
            place(author, target, 40);
            place(author, nearby, 40.1);
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
            target.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SHOCK, 200));
            try {
                server.setPvpAllowed(false);
                var spin = Class.forName("rotp.addons.tusk.effect.InfiniteSpinEffect");
                var apply = spin.getMethod("applyAtMaximum", LivingEntity.class, LivingEntity.class);
                var active = spin.getMethod("active", LivingEntity.class);
                var saved = spin.getMethod("hasSavedState", MinecraftServer.class, UUID.class);
                var clear = spin.getMethod("clear", LivingEntity.class);
                try {
                    // Apply immediately before release so the maximum spin cannot kill or move the witnesses first.
                    for (var victim : List.of(author, target, nearby)) {
                        apply.invoke(null, victim, spinOwner);
                        helper.assertTrue(Boolean.TRUE.equals(active.invoke(null, victim))
                                        && Boolean.TRUE.equals(saved.invoke(null, server, victim.getUUID())),
                                "The maximum Infinite Spin fixture did not create live and saved state");
                    }
                    helper.assertTrue(target.hasEffect(MobEffects.POISON) && target.hasEffect(ModStatusEffects.HAMON_SHOCK),
                            "The potion or Hamon shock witness was missing before release");
                    runtime.releaseCharge(author, true);
                    helper.assertTrue(Boolean.FALSE.equals(active.invoke(null, target))
                                    && Boolean.FALSE.equals(saved.invoke(null, server, target.getUUID())),
                            "TWOH did not clear the marked player's live and saved Infinite Spin");
                    for (var other : List.of(author, nearby)) {
                        helper.assertTrue(Boolean.TRUE.equals(active.invoke(null, other))
                                        && Boolean.TRUE.equals(saved.invoke(null, server, other.getUUID())),
                                "TWOH cleared the caster or nearby bystander's Infinite Spin");
                    }
                    helper.assertTrue(target.hasEffect(MobEffects.POISON) && target.hasEffect(ModStatusEffects.HAMON_SHOCK)
                                    && hamon.getPowerType() == ModPlayerPowers.HAMON.get(),
                            "TWOH changed the marked player's potion or Hamon");
                    helper.assertTrue(TwohSoulEnergy.get(author) == STARTING_SOULS - 75,
                            "The rescue did not spend exactly 75 souls");
                } finally {
                    for (var victim : List.of(author, target, nearby)) clear.invoke(null, victim);
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Could not exercise the installed Tusk Infinite Spin implementation", e);
            } finally {
                server.setPvpAllowed(wasPvp);
            }
            helper.succeed();
        });
    }

    private static ServerPlayer author(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                        && type.summon(author, power), "Could not summon the TWOH fixture");
        TwohSoulEnergy.set(author, STARTING_SOULS);
        return author;
    }

    private static LivingEntity cow(GameTestHelper helper) {
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 4, 2));
        target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
        target.setNoGravity(true);
        return target;
    }

    private static void place(ServerPlayer author, LivingEntity target, double distance) {
        double x = author.getX() + distance;
        author.serverLevel().getChunkAt(BlockPos.containing(x, author.getY(), author.getZ()));
        target.moveTo(x, author.getY(), author.getZ());
    }

    private static Bound armMarked(GameTestHelper helper, TwohOverwriteRuntime runtime,
                                    ServerPlayer author, LivingEntity target) {
        helper.assertTrue(OverwriteMarks.contact(author, target) && runtime.openPage(author),
                "Could not record the contact and open the overwrite page");
        var state = TwohOverwriteRuntime.state(author);
        var page = state.session.open(author, state);
        var row = page.marks().stream().filter(mark -> mark.entityId() == target.getId()).findFirst().orElseThrow();
        var ref = new TargetRef(TargetKind.MARK, row.row());
        TwohOverwriteRuntime.arm(author, new OverwriteClientPayloads.Arm(page.nonce(), ref, ORDER.wire(-1), -1));
        var bound = state.session.resolve(ref);
        helper.assertTrue(ORDER.equals(state.assignments.get(bound)), "The mark row could not arm Negate Target");
        return bound;
    }

    private static long expectedPrice() {
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
        return new OverwriteCost(OverwriteDefinitions.current().tuning()).price(75, 1, 1, 1, false, 1, multiplier).souls();
    }

    private static int holdTicks(ServerPlayer author) {
        int ticks = new OverwriteCost(OverwriteDefinitions.current().tuning()).requiredTicks(expectedPrice());
        return TwohOverwriteRuntime.scaledChargeTicks(author, ticks) + 1;
    }

    private static void publishLeftEye(GameTestHelper helper, ServerPlayer author) {
        TwohCorpsePartIdsGameTests.publishHeldParts(author, Set.of(LEFT_EYE));
        helper.assertTrue(CorpsePower.partIds(author).equals(Set.of(LEFT_EYE)), "The left eye fixture was not visible to TWOH");
    }
}
