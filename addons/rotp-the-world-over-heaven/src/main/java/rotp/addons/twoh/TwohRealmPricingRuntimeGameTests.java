package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmPricingRuntimeGameTests {
    private TwohRealmPricingRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_realm_overwrite_pricing")
    public static void realmPriceChargesForBlindnessAndTheBoundEffectLeavesWithTheSession(GameTestHelper helper) {
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge) {
                charges.add(charge);
            }
        });
        var target = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        NetworkRegistry.configureMockConnection(target.connection.getConnection());
        helper.getLevel().addNewPlayer(owner);
        helper.getLevel().addNewPlayer(target);
        var id = TheWorldOverHeavenAddon.id("effect_hostile");
        var server = helper.getLevel().getServer();
        boolean wasPvpAllowed = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner, target), 45), "Could not start the pricing realm");
            var session = TwohRealm.ownSessionId(owner).orElseThrow();
            helper.assertTrue(TwohRealm.isInSession(target, session), "The pricing target did not enter its realm");
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(owner);
            power.setStand(stand);
            helper.assertTrue(stand.summon(owner, power), "Could not summon TWOH in the pricing realm");
            TwohRealmProcessPricingChecks.insideLiveRealm(helper, owner, power.getSummonedStandEntity());
            var binding = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
            var temporary = new TwohOverwriteOrder(id, TargetMode.CROSSHAIR, 1, "", "minecraft:blindness", false, null);
            var permanent = new TwohOverwriteOrder(id, TargetMode.CROSSHAIR, 1, "", "minecraft:blindness", true, null);
            long startSouls = 2_000;
            TwohSoulEnergy.set(owner, startSouls);
            var priced = TwohOverwriteRuntime.check(owner, binding, temporary);
            var full = TwohOverwriteRuntime.check(owner, binding, permanent);
            helper.assertTrue(priced.code() == Code.OK && full.code() == Code.OK,
                    "The pricing fixture refused a blindness quote: " + priced + " / " + full);
            helper.assertTrue(priced.cost() == 48 && full.cost() == 480,
                    "The charged blindness did not quote 48 temporary and 480 permanent: " + priced + " / " + full);
            var runtime = new TwohOverwriteRuntime();
            TwohOverwriteRuntime.state(owner).assignments.put(binding, temporary);
            helper.assertTrue(runtime.startCharge(owner), "The realm blindness write did not start");
            var clock = owner.server.getWorldData().overworldData();
            long now = clock.getGameTime();
            try {
                clock.setGameTime(now + charges.getLast().requiredTicks());
                runtime.releaseCharge(owner, true);
            } finally {
                clock.setGameTime(now);
            }
            var state = OverwriteStates.records(target).stream().filter(record -> record.operation().equals(id)).findFirst();
            helper.assertTrue(TwohSoulEnergy.get(owner) == startSouls - 48 && target.hasEffect(MobEffects.BLINDNESS)
                            && state.isPresent() && state.get().realm() != null && session.equals(state.get().realm().session()),
                    "The realm debit, effect, and stored session did not agree");
            var snapshot = ReviveSnapshot.capture(owner.getUUID(), target, ReviveSnapshot.Rules.DEFAULT,
                    ReviveSnapshot.DEFAULT_MAX_BYTES);
            helper.assertTrue(snapshot != null && snapshot.tag().getList("active_effects", Tag.TAG_COMPOUND).isEmpty(),
                    "A revive snapshot retained the temporary blindness");
            helper.assertTrue(RealmService.back(owner), "The pricing realm could not close");
            helper.assertTrue(!target.hasEffect(MobEffects.BLINDNESS)
                            && OverwriteStates.records(target).stream().noneMatch(record -> record.operation().equals(id)),
                    "The temporary blindness survived the realm's return");
        } finally {
            try {
                RealmService.back(owner);
            } finally {
                server.setPvpAllowed(wasPvpAllowed);
            }
        }
        helper.succeed();
    }
}
