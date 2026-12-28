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
import rotp.core.init.power.ModStands;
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

    @GameTest(template = "empty", batch = "twoh_target_negation")
    public static void negateTargetRechecksTheExact32BlockBoundary(GameTestHelper helper) {
        var author = author(helper);
        var target = cow(helper);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300);
        target.setHealth(300);
        place(author, target, 32);
        var runtime = new TwohOverwriteRuntime();
        var request = markedWrite(helper, runtime, author, target);
        var binding = TwohOverwriteRuntime.state(author).session.resolve(request.target());
        var atBoundary = TwohOverwriteChecks.check(author, binding, ORDER);
        helper.assertTrue(atBoundary.code() == Code.OK && atBoundary.cost() == expectedPrice()
                        && TwohOverwriteRuntime.standFor(author) != null && !CorpsePower.partIds(author).contains(LEFT_EYE),
                "A live mark at exactly 32 blocks must quote the base price with T=1 even at 300 max health");

        place(author, target, 32.01);
        helper.assertTrue(TwohOverwriteChecks.check(author, binding, ORDER).code() == Code.OUT_OF_REACH,
                "A mark just beyond 32 blocks was allowed without the left eye");
        var calls = new AtomicInteger();
        Consumer<StandNullificationEvent.Others> witness = event -> {
            if (event.getSource().equals(OPERATION) && event.getCaster() == author) calls.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(StandNullificationEvent.Others.class, witness);
        try {
            place(author, target, 40);
            TwohOverwriteWrites.arm(author, request);
            helper.assertTrue(calls.get() == 0 && TwohSoulEnergy.get(author) == STARTING_SOULS,
                    "Writing at 40 blocks without the left eye dispatched negation or spent souls");

            place(author, target, 32);
            TwohOverwriteWrites.arm(author, request);
            helper.assertTrue(calls.get() == 1 && expectedPrice() > 0 && TwohSoulEnergy.get(author) == STARTING_SOULS,
                    "The 32-block write must dispatch negation, and ending nothing it must cost nothing");
        } finally {
            NeoForge.EVENT_BUS.unregister(witness);
        }
        helper.succeed();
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
            var request = markedWrite(helper, runtime, author, target);
            var binding = TwohOverwriteRuntime.state(author).session.resolve(request.target());
            helper.assertTrue(TwohOverwriteChecks.check(author, binding, ORDER).cost() == expectedPrice(),
                    "With the left eye and PvP off, the 40-block player mark must quote T=1");
            TwohOverwriteWrites.arm(author, request);
            helper.assertTrue(calls.get() == 1 && strayPhases.get() == 0 && TwohSoulEnergy.get(author) == STARTING_SOULS,
                    "The marked player must receive one Others callback, and ending nothing it must cost nothing");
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
                        && TwohOverwriteChecks.check(author, contact, ORDER).code() == Code.OK
                        && TwohOverwriteChecks.check(author, unproven, ORDER).code() == Code.WRONG_TARGET
                        && TwohOverwriteChecks.check(author, missingMark, ORDER).code() == Code.TARGET_LOST
                        && TwohOverwriteChecks.check(author, self, ORDER).code() == Code.WRONG_TARGET,
                "Negation must accept live contact and refuse self, an unproven selection and a missing mark");
        stand.moveTo(target.position().add(20, 0, 0));
        helper.assertTrue(TwohOverwriteChecks.check(author, contact, ORDER).code() == Code.TARGET_LOST,
                "A previously selected body with no mark remained valid after physical contact broke");
        target.discard();
        helper.assertTrue(TwohOverwriteChecks.check(author, contact, ORDER).code() == Code.TARGET_LOST,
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
            var request = markedWrite(helper, runtime, author, target);
            var binding = TwohOverwriteRuntime.state(author).session.resolve(request.target());
            helper.assertTrue(TwohOverwriteChecks.check(author, binding, ORDER).cost() == expectedPrice(),
                    "The 40-block teammate rescue must quote the base price with PvP off");
            place(author, nearby, 40.1);
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
            target.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SHOCK, 200));
            var spin = Class.forName("rotp.addons.tusk.effect.InfiniteSpinEffect");
            var apply = spin.getMethod("applyAtMaximum", LivingEntity.class, LivingEntity.class);
            var active = spin.getMethod("active", LivingEntity.class);
            var saved = spin.getMethod("hasSavedState", MinecraftServer.class, UUID.class);
            var clear = spin.getMethod("clear", LivingEntity.class);
            var victims = List.of(author, target, nearby);
            try {
                // The caster's own Stand-effect immunity and contact negation end a foreign spin at once, so the
                // caster is no witness that the write spares the unmarked.
                apply.invoke(null, author, spinOwner);
                helper.assertTrue(Boolean.FALSE.equals(active.invoke(null, author))
                                && Boolean.FALSE.equals(saved.invoke(null, server, author.getUUID())),
                        "The TWOH caster kept a foreign Infinite Spin");
                // Write in the same tick so the maximum spin cannot kill or move the witnesses first.
                for (var victim : List.of(target, nearby)) {
                    apply.invoke(null, victim, spinOwner);
                    helper.assertTrue(Boolean.TRUE.equals(active.invoke(null, victim))
                                    && Boolean.TRUE.equals(saved.invoke(null, server, victim.getUUID())),
                            "The maximum Infinite Spin fixture did not create live and saved state on " + victim);
                }
                helper.assertTrue(target.hasEffect(MobEffects.POISON) && target.hasEffect(ModStatusEffects.HAMON_SHOCK),
                        "The potion or Hamon shock witness was missing before the write");
                TwohOverwriteWrites.arm(author, request);
                helper.assertTrue(Boolean.FALSE.equals(active.invoke(null, target))
                                && Boolean.FALSE.equals(saved.invoke(null, server, target.getUUID())),
                        "TWOH did not immediately clear the marked player's live and saved Infinite Spin");
                helper.assertTrue(Boolean.TRUE.equals(active.invoke(null, nearby))
                                && Boolean.TRUE.equals(saved.invoke(null, server, nearby.getUUID())),
                        "TWOH cleared the nearby bystander's Infinite Spin");
                helper.assertTrue(target.hasEffect(MobEffects.POISON) && target.hasEffect(ModStatusEffects.HAMON_SHOCK)
                                && hamon.getPowerType() == ModPlayerPowers.HAMON.get(),
                        "TWOH changed the marked player's potion or Hamon");
                helper.assertTrue(TwohSoulEnergy.get(author) == STARTING_SOULS - expectedPrice(),
                        "The rescue did not spend the quoted price");
            } finally {
                for (var victim : victims) clear.invoke(null, victim);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Could not exercise the installed Tusk Infinite Spin implementation", e);
        } finally {
            server.setPvpAllowed(wasPvp);
        }
        helper.succeed();
    }

    private static ServerPlayer author(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                        && type.summon(author, power), "Could not summon the TWOH fixture");
        TwohSoulEnergy.set(author, STARTING_SOULS);
        // Without anybody else's Stand in the world there is nothing to negate, and the write is refused.
        var other = new TwohMockPlayer(helper);
        other.setNoGravity(true);
        helper.getLevel().addNewPlayer(other);
        PowerClass.STAND.attachGet(other).setStand(ModStands.THE_WORLD.get());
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

    private static OverwriteClientPayloads.Arm markedWrite(GameTestHelper helper, TwohOverwriteRuntime runtime,
                                    ServerPlayer author, LivingEntity target) {
        helper.assertTrue(OverwriteMarks.contact(author, target) && runtime.openPage(author),
                "Could not record the contact and open the overwrite page");
        var state = TwohOverwriteRuntime.state(author);
        var page = state.session.open(author, state);
        var row = page.marks().stream().filter(mark -> mark.entityId() == target.getId()).findFirst().orElseThrow();
        var ref = new TargetRef(TargetKind.MARK, row.row());
        return new OverwriteClientPayloads.Arm(page.nonce(), ref, ORDER.wire(-1), -1);
    }

    private static long expectedPrice() {
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
        return new OverwriteCost(OverwriteDefinitions.current().tuning())
                .price(ORDER.definition().baseCost(), 1, 1, 1, false, 1, multiplier).souls();
    }

    private static void publishLeftEye(GameTestHelper helper, ServerPlayer author) {
        TwohCorpsePartIdsGameTests.publishHeldParts(author, Set.of(LEFT_EYE));
        helper.assertTrue(CorpsePower.partIds(author).equals(Set.of(LEFT_EYE)), "The left eye fixture was not visible to TWOH");
    }
}
