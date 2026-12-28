package rotp.addons.twoh;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TwohD4CCorpseGameTests.OnlinePlayer;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.PowerClass;

/** A hold that ends with its Heaven, comes back from under one, or loses the body it was written on. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohHoldGameTests {
    private static final String BATCH = "twoh_holds";

    private TwohHoldGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void anEarlierHoldHoldsAgainAfterTheHeavensOne(GameTestHelper helper) {
        var writer = writer(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
        cow.setNoGravity(true);
        try {
            Vec3 first = cow.position();
            var earlier = hold(helper, writer, cow, null);
            Vec3 second = first.add(0, 4, 0);
            cow.moveTo(second.x, second.y, second.z);
            var session = UUID.randomUUID();
            hold(helper, writer, cow, session);
            // Another one over it, in the same Heaven.
            hold(helper, writer, cow, session);
            cow.move(MoverType.SELF, new Vec3(0, 5, 0));
            helper.assertTrue(climbed(cow, second) > 4.9, "The Heaven's hold does not hold around its own place");

            OverwriteStates.endRealmStates(cow, session);
            helper.assertTrue(OverwriteStates.records(cow).size() == 1
                    && OverwriteStates.find(cow, earlier) != null, "The earlier hold is not written any more");
            cow.moveTo(first.x, first.y, first.z);
            cow.move(MoverType.SELF, new Vec3(0, 9, 0));
            helper.assertTrue(Math.abs(climbed(cow, first) - 6) < 0.01, "The earlier hold lets the cow climb " + climbed(cow, first));
            OverwriteStates.restore(cow, earlier);
            cow.moveTo(first.x, first.y, first.z);
            cow.move(MoverType.SELF, new Vec3(0, 9, 0));
            helper.assertTrue(climbed(cow, first) > 8.9, "The undone hold goes on holding");
        } finally {
            cow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHeldPlayersDeathEndsTheHoldAndTheWayFromTheEndKeepsIt(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean endsOnDeath = TwohConfig.overwriteEndsOnDeath();
        var writer = writer(helper);
        var target = new TwohMockPlayer(helper);
        try {
            server.setPvpAllowed(true);
            TwohConfig.OVERWRITE_ENDS_ON_DEATH.set(false);
            Vec3 place = target.position();
            var hold = hold(helper, writer, target, null);

            var returned = new TwohMockPlayer(helper);
            returned.restoreFrom(target, true);
            Vec3 away = place.add(0, 9, 0);
            returned.teleportTo(away.x, away.y, away.z);
            helper.assertTrue(OverwriteStates.find(returned, hold) != null && returned.position().equals(place),
                    "On the way from the End the hold was lost: " + returned.position());

            var respawned = new TwohMockPlayer(helper);
            respawned.restoreFrom(target, false);
            respawned.teleportTo(away.x, away.y, away.z);
            helper.assertTrue(OverwriteStates.records(respawned).isEmpty() && respawned.position().equals(away),
                    "The respawned player is still listed as held: " + OverwriteStates.records(respawned));
        } finally {
            TwohConfig.OVERWRITE_ENDS_ON_DEATH.set(endsOnDeath);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_hold_in_heaven", timeoutTicks = 400)
    public static void aHoldForGoodInsideAHeavenEndsWithItAndTheBodyComesHome(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        var online = new OnlinePlayer(helper);
        var caster = online.player;
        var guest = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(guest.connection.getConnection());
        helper.getLevel().addNewPlayer(guest);
        guest.setPos(caster.position().add(2, 0, 0));
        guest.setNoGravity(true);
        var power = PowerClass.STAND.attachGet(caster);
        power.setStand(TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster, guest), 45) && TwohRealm.isInOwnRealm(caster)
                && guest.level() == caster.level(), "Could not open a Heaven for two");
        helper.assertTrue(TheWorldOverHeavenAddon.TWOH.get().summon(caster, power), "Could not summon the Stand");
        if (TwohCorpseLimits.restrictionsEnabled()) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(caster);
        TwohSoulEnergy.set(caster, 20_000);

        var written = TwohOverwriteWrites.write(caster,
                new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, guest.getUUID(), false), new TargetRef(TargetKind.CROSSHAIR, -1),
                new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("pos_anchor"), TargetMode.CROSSHAIR, 0, "", "", true, null));
        helper.assertTrue(written.code() == ResultCode.SUCCESS && OverwriteStates.records(guest).size() == 1
                && OverwriteStates.records(guest).getFirst().realm() == null, "Could not hold the guest for good: " + written);
        helper.assertTrue(RealmService.back(caster), "The Heaven did not close");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(guest.level() == helper.getLevel(), "The held guest is still in the Heaven"))
                .thenExecute(() -> {
                    helper.assertTrue(OverwriteStates.records(guest).isEmpty(), "The hold outlived its place");
                    server.setPvpAllowed(pvp);
                    online.close();
                })
                .thenSucceed();
    }

    private static double climbed(LivingEntity body, Vec3 from) {
        return body.getY() - from.y;
    }

    private static UUID hold(GameTestHelper helper, TwohMockPlayer writer, LivingEntity target, UUID session) {
        var definition = java.util.Objects.requireNonNull(rotp.addons.twoh.overwrite.OverwriteDefinitions.current()
                .operation(TheWorldOverHeavenAddon.id("pos_anchor")));
        var check = OverwritePosition.plan(writer, definition, List.of(target), PositionInput.Default.INSTANCE);
        helper.assertTrue(check.plan() != null && OverwritePosition.apply(check.plan(), 50, session).changed(),
                "Could not hold " + target + ": " + check.status());
        return OverwriteStates.records(target).getLast().id();
    }

    private static TwohMockPlayer writer(GameTestHelper helper) {
        var writer = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(writer.connection.getConnection());
        helper.getLevel().addNewPlayer(writer);
        return writer;
    }
}
