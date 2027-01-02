package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickAnswersGameTests.stand;
import static com.cheaptrick.addon.logic.CheapTrickDamageGameTests.striker;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.guarded;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;
import static com.cheaptrick.addon.logic.CheapTrickHuntGameTests.parted;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.api.CheapTricks;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.AppearedStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** What becomes of Cheap Trick that locks on somebody who has the means against it. */
@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickLockedOnGameTests {
    private CheapTrickLockedOnGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_requiem_back")
    public static void aLookOfRequiemsUserHoldsItOnTheBackAndHarmsNobody(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTZeroCarrier"), 0);
            ServerPlayer requiem = scene.player(profile("CTZeroSeer"), -6);
            ServerPlayer other = scene.player(profile("CTZeroOther"), -4);
            // She need not be out, and it costs nothing.
            StandPower power = PowerClass.STAND.attachGet(requiem);
            power.setStand(GoldExperienceRequiemAddon.GER_STAND.get());
            float stamina = power.getStamina();
            CheapTrickManager.assign(scene.server, carrier);
            CheapTrickManager.protect(scene.server, carrier, 0);
            requiem.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            // Her own shelter from other Stands does not keep the look from counting.
            ResourceLocation rule = CheapTrickAddon.id("gametest_requiem_shelter");
            PowerEffectImmunity.protect(rule, requiem);
            try (var registration = PowerEffectImmunity.register(rule, 100, new ShelterOf(requiem, PowerEffectImmunity.Mode.RETURN))) {
                ServerEvents.checkGaze(scene.server, carrier);
            }
            long now = CheapTrickManager.now(scene.server);
            helper.assertTrue(scene.data.isCarrier(carrier.getUUID()) && carrier.getHealth() == carrier.getMaxHealth()
                    && scene.data.heldUntil() == now + 100 && power.getStamina() == stamina,
                    "Her user's look did something else than hold it: " + scene.data.heldUntil() + " at " + now);

            // Held, it answers nobody's look; hers goes on holding it.
            other.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            scene.data.hold(now + 1);
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(scene.data.isCarrier(carrier.getUUID()) && scene.data.heldUntil() == now + 100,
                    "Her user still looks, and it is not held on");
            requiem.lookAt(EntityAnchorArgument.Anchor.EYES, scene.origin.add(0, 0, -20));
            scene.data.hold(now + 1);
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(scene.data.isCarrier(carrier.getUUID()), "It locked on somebody while it was held");
            scene.data.hold(now);
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(!carrier.isAlive() && scene.data.loose().prey().equals(other.getUUID()),
                    "The next look after the five seconds did not count");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_requiem_loose")
    public static void onItsWayToRequiemsUserItHangsWhereItIsAndCanBeKilled(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            parted(scene, "ZeroFlight", -10);
            ServerPlayer observer = scene.players().get(1);
            scene.fly(4);
            float lean = scene.body().lean(1);
            helper.assertTrue(lean > 0.5F && lean < 1, "It does not lean into its flight step by step: " + lean);
            PowerClass.STAND.attachGet(observer).setStand(GoldExperienceRequiemAddon.GER_STAND.get());
            Vec3 there = scene.body().position();
            scene.fly(1);
            lean = scene.body().lean(1);
            scene.fly(6);
            helper.assertTrue(scene.data.loose().chase() == null && scene.body().lean(1) == lean
                    && scene.data.loose().calmUntil() == CheapTrickManager.now(scene.server) + 100,
                    "Requiem does not hold it as it is for five seconds");
            // Afterwards it hangs upright, locks on again and is held again.
            scene.data.hold(0);
            scene.fly(6);
            helper.assertTrue(scene.body().lean(1) == 0, "It does not hang upright");
            scene.data.setLoose(scene.data.loose().hanging(0));
            scene.fly(40);
            helper.assertTrue(scene.body().position().equals(there) && scene.data.loose().calmUntil() > 0,
                    "It flew on at Requiem's user: " + scene.data.loose());
            striker(scene, 30).doHurtTarget(scene.body());
            scene.tick();
            helper.assertTrue(!scene.data.exists(), "Held by Requiem it cannot be struck dead");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_sheltered")
    public static void whomNoStandReachesItDoesNotLockOn(GameTestHelper helper) {
        ResourceLocation rule = CheapTrickAddon.id("gametest_shelter");
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTShelterCarrier"), 0);
            ServerPlayer sheltered = scene.player(profile("CTSheltered"), -4);
            CheapTrickManager.assign(scene.server, carrier);
            CheapTrickManager.protect(scene.server, carrier, 0);
            sheltered.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            PowerEffectImmunity.protect(rule, sheltered);
            for (PowerEffectImmunity.Mode mode : PowerEffectImmunity.Mode.values()) {
                try (var registration = PowerEffectImmunity.register(rule, 100, new ShelterOf(sheltered, mode))) {
                    ServerEvents.checkGaze(scene.server, carrier);
                    helper.assertTrue(CheapTrickManager.isCarrier(carrier), "It locked on somebody no Stand's effect reaches, " + mode);
                }
            }
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(!carrier.isAlive(), "setup: the look does not count at all");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_over_heaven")
    public static void theWorldOverHeavenErasesItForGoodAtTheTouch(GameTestHelper helper) {
        ResourceLocation id = CheapTrickAddon.CHEAP_TRICK.getId();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTHeavenCarrier"), 0);
            ServerPlayer heaven = scene.player(profile("CTHeaven"), -10);
            stand(heaven, TheWorldOverHeavenAddon.TWOH.get());
            CheapTrickManager.assign(scene.server, carrier);
            CheapTrickManager.protect(scene.server, carrier, 0);
            scene.tick();
            heaven.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(!carrier.isAlive() && scene.data.loose() != null && !AppearedStands.isNeverAgain(scene.server, id),
                    "It did not lock on the one who looked");
            scene.fly(4);
            Entity body = scene.body();
            scene.fly(30);
            helper.assertTrue(!scene.data.exists() && body.isRemoved() && !CheapTrickManager.isCarrier(heaven)
                    && heaven.getHealth() == heaven.getMaxHealth(), "At the touch it was not erased: " + scene.data.loose());
            helper.assertTrue(AppearedStands.isNeverAgain(scene.server, id), "It may come again by nature");
        }
        finally {
            AppearedStands.takeOff(helper.getLevel().getServer(), id);
        }
        helper.succeed();
    }

    // The world's list and our record go back with the whole world.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_erased_world", timeoutTicks = 40)
    public static void aWorldThatGoesBackBehindTheErasureDoesNotBringItAgain(GameTestHelper helper) {
        ResourceLocation id = CheapTrickAddon.CHEAP_TRICK.getId();
        Scene scene = new Scene(helper);
        List<WholeWorldSession> marks = new ArrayList<>();
        Runnable end = () -> {
            marks.forEach(WholeWorldSession::close);
            scene.close();
            AppearedStands.takeOff(scene.server, id);
        };
        Mob host = scene.mob(EntityType.HUSK, 0);
        host.setNoAi(true);
        guarded(end, () -> {
            CheapTrickManager.assign(scene.server, host);
            var mark = WorldHistory.openWholeWorld(scene.server, WholeWorldRequest.of(CheapTrickAddon.id("gametest_erased"), null));
            helper.assertTrue(mark.opened(), "setup: the mark was refused: " + mark.refusal());
            marks.add(mark.session());
        });
        helper.runAfterDelay(2, () -> guarded(end, () -> helper.assertTrue(CheapTricks.eraseForGood(scene.server, null)
                && !scene.data.exists(), "setup: it was not erased")));
        helper.runAfterDelay(5, () -> guarded(end, () -> helper.assertTrue(WorldHistory.runAtSafePoint(scene.server,
                () -> marks.getFirst().prepareRewind(RewindRequest.EVERYTHING).run()), "setup: the rewind was not taken")));
        helper.runAfterDelay(9, () -> guarded(end, () -> {
            if (scene.level.getEntity(host.getUUID()) instanceof Mob back) {
                scene.mobs.add(back);
                helper.assertTrue(!CheapTrickManager.isCarrier(back), "It is on the host again who carried it at the mark");
            }
            helper.assertTrue(!CheapTrickData.get(scene.server).exists() && AppearedStands.isNeverAgain(scene.server, id),
                    "The rewind brought it back: " + CheapTrickData.get(scene.server).getCarrierName());
            end.run();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_prey_dies")
    public static void itDiesWithTheOnlyOneItIsAfter(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            parted(scene, "PreyDies", -10);
            ServerPlayer observer = scene.players().get(1);
            scene.fly(4);
            Entity body = scene.body();
            observer.hurt(observer.damageSources().starve(), Float.MAX_VALUE);
            scene.tick();
            helper.assertTrue(!scene.data.exists() && body.isRemoved(), "The one it flew at died, and it lives on");

            ServerPlayer host = scene.player(profile("CTHostDies"), 60);
            scene.data.setLoose(CheapTrickHunt.tornFrom(new Place(scene.level.dimension(), scene.origin), host, null,
                    CheapTrickManager.now(scene.server)));
            scene.fly(2);
            helper.assertTrue(scene.data.loose() != null, "setup: it does not hang");
            host.hurt(host.damageSources().starve(), Float.MAX_VALUE);
            helper.assertTrue(!scene.data.exists(), "The host it was torn from died, and it lives on");
        }
        helper.succeed();
    }

    private record ShelterOf(Entity sheltered, PowerEffectImmunity.Mode mode) implements PowerEffectImmunity.Provider {
        @Override
        public boolean protects(Entity entity) {
            return entity == sheltered;
        }

        @Override
        public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
            return mode == PowerEffectImmunity.Mode.VOID ? PowerEffectImmunity.Verdict.VOID : PowerEffectImmunity.Verdict.RETURNED;
        }

        @Override
        public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
            return test(query);
        }
    }
}
