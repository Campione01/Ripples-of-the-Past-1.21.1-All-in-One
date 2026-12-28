package rotp.addons.twoh;

import java.util.Arrays;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohPageAnswersGameTests.Scene;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForms;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** What a walking portal costs by its size and its time, and what the parts allow; from the page's own packets to the being. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPortalPriceGameTests {
    private static final String BATCH = "twoh_portal_prices";
    private static final long SOULS = 100_000;

    private TwohPortalPriceGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 400)
    public static void aPortalOfHimselfGrowsWithHisParts(GameTestHelper helper) {
        var scene = new Scene(helper);
        var steps = helper.startSequence();
        // Half his own life is 45, one nether portal block 36, one of the end 72; a small portal is twice that.
        if (TwohCorpseLimits.restrictionsEnabled()) {
            steps.thenExecute(() -> carries(scene));
            himself(steps, scene, PortalForm.Kind.NETHER, false, 0, 21, 60);
            steps.thenExecute(() -> {
                helper.assertValueEqual(scene.refused(scene.open(), new TargetRef(TargetKind.SELF, -1),
                        order(scene, scene.player, PortalForm.Kind.NETHER, true, 0)).code(), ResultCode.CORPSE_PART_REQUIRED,
                        "A small portal without a part");
                carries(scene, "spine");
            });
            himself(steps, scene, PortalForm.Kind.END, true, 0, 142, 600);
            himself(steps, scene, PortalForm.Kind.NETHER, true, 300, 59, 300);
        }
        steps.thenExecute(() -> carries(scene, "spine", "head", "heart"));
        himself(steps, scene, PortalForm.Kind.END, true, 0, 189, 0);
        himself(steps, scene, PortalForm.Kind.NETHER, true, 0, 117, 0);
        himself(steps, scene, PortalForm.Kind.NETHER, false, 60, 21, 60);
        steps.thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aPortalOfAnotherCostsHisLifeAsWell(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.openOnMark(EntityType.ZOMBIE);
        var zombie = (LivingEntity) scene.level.getEntity(page.marks().getFirst().entityId());
        if (TwohCorpseLimits.restrictionsEnabled()) {
            carries(scene, "spine", "head");
            var opened = scene.open();
            helper.assertValueEqual(scene.refused(opened, target(scene, opened, zombie),
                    order(scene, zombie, PortalForm.Kind.NETHER, false, 0)).code(), ResultCode.CORPSE_SPINE_AND_THREE_REQUIRED,
                    "Another being with two parts");
        }
        carries(scene, "spine", "head", "heart");
        // 45 for its life whatever the time, half of that and the block by the time, for another never below the half.
        for (var portal : new Wanted[] {new Wanted(scene, zombie, PortalForm.Kind.NETHER, false, 0, 104, 0),
                new Wanted(scene, zombie, PortalForm.Kind.NETHER, false, 60, 75, 60)}) {
            portal.press();
            portal.check();
        }
        helper.succeed();
    }

    /** What he writes on himself he says first. */
    private static void himself(GameTestSequence steps, Scene scene, PortalForm.Kind kind, boolean patch, int asked, long souls, int seconds) {
        var portal = new Wanted(scene, scene.player, kind, patch, asked, souls, seconds);
        steps.thenExecute(portal::press).thenExecuteAfter(SelfOverwriteAct.LONG.chargeTicks() + 1, portal::check);
    }

    private static void carries(Scene scene, String... parts) {
        TwohBodyScaleGameTests.hold(scene.player, Arrays.stream(parts).map(TwohCorpseLimits::part).collect(Collectors.toSet()));
    }

    /** Asked for {@code asked} seconds (0 until it is undone) it costs what was quoted, lasts {@code seconds} and can be undone. */
    private record Wanted(Scene scene, LivingEntity being, PortalForm.Kind kind, boolean patch, int asked, long souls, int seconds) {
        void press() {
            TwohOverwriteRuntime.state(scene.player).acceptedRequests.clear();
            var page = scene.open();
            var target = target(scene, page, being);
            var order = order(scene, being, kind, patch, asked);
            var quote = scene.quote(page, target, order);
            scene.helper.assertTrue(quote.status() == Code.OK && quote.souls() == souls, what() + " is quoted at " + quote + ", not " + souls);
            TwohSoulEnergy.set(scene.player, SOULS);
            scene.dispatch(new Arm(page.nonce(), target, order, -1));
        }

        void check() {
            var helper = scene.helper;
            var end = scene.last(OverwriteChargeV2Payload.class);
            helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.results().size() == 1
                    && end.results().getFirst().code() == ResultCode.SUCCESS, what() + " was answered with " + end);
            helper.assertValueEqual(SOULS - TwohSoulEnergy.get(scene.player), souls, "The souls paid for " + what());
            helper.assertValueEqual(PortalForms.of(being), new PortalForm(kind, patch), what());
            var record = ConversionService.recordsFor(scene.player).stream()
                    .filter(row -> row.subject().equals(being.getUUID())).findFirst().orElseThrow();
            helper.assertValueEqual(record.expires(), seconds == 0 ? 0 : record.created() + 20L * seconds, "The end of " + what());
            helper.assertTrue(ConversionService.restore(scene.player, record.id(), () -> true).success() && PortalForms.of(being) == null,
                    what() + " was not undone");
        }

        private String what() {
            return being.getName().getString() + " as " + kind + (patch ? " patch" : " block") + " for " + asked + " s";
        }
    }

    private static TargetRef target(Scene scene, OverwritePagePayload page, LivingEntity being) {
        return being == scene.player ? new TargetRef(TargetKind.SELF, -1) : new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
    }

    private static Operation order(Scene scene, LivingEntity being, PortalForm.Kind kind, boolean patch, int seconds) {
        int form = OverwriteDefinitions.current().indexOf(id("form"));
        return new Operation(form, being == scene.player ? TargetMode.SELF : TargetMode.CROSSHAIR, 0, 0, -1, false,
                new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(kind.state().getBlock()), 1,
                        new FormAnswers(seconds, true, false, patch)), -1);
    }
}
