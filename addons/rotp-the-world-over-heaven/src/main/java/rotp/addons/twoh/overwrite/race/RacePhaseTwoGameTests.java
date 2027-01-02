package rotp.addons.twoh.overwrite.race;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.RaceStageOneGameTests.Fixture;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RacePhaseTwoGameTests {
    private RacePhaseTwoGameTests() {}

    @GameTest(template = "empty")
    public static void a57NativeRaceExchangeReturnsOriginalTrainingWithoutHealing(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "A57NativeRace")) {
            actor.author();
            actor.body().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            var pillar = actor.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            pillar.setEvolutionStage(3, actor);
            pillar.setMode(PillarmanMode.WIND, actor);
            actor.setHealth(7);
            long funds = TwohSoulEnergy.get(actor);
            var from = ModPlayerPowers.PILLAR_MAN.get().getId();
            var to = vampireId();
            var order = new RaceChange.Order(from, to);
            var quote = RaceChange.preview(actor, actor, order);
            helper.assertTrue(quote.code() == Code.OK && quote.souls() == RacePricing.quote(actor, actor, 200, true),
                    "A57_RACE_PRICE: the fresh native slot had the wrong quote: " + quote);
            helper.assertTrue(RaceChange.release(actor, actor, order, quote) == Code.OK
                            && to.equals(RaceChange.current(actor)) && actor.getHealth() == 7
                            && TwohSoulEnergy.get(actor) == funds - quote.souls(),
                    "A57_RACE_SWAP: native exchange failed, healed, or didn't debit exactly once");
            var store = RaceArchives.get(actor.server);
            helper.assertTrue(store.view(actor.getUUID()).archived().containsKey(from), "A57_RACE_ARCHIVE: the outgoing body was not archived");
            var registries = actor.registryAccess();
            var reloaded = RaceArchives.load(store.save(new net.minecraft.nbt.CompoundTag(), registries), registries)
                    .view(actor.getUUID()).rewrite().orElseThrow();
            helper.assertTrue(reloaded.paid() == quote.souls() && reloaded.installed().stream().anyMatch(slot -> to.equals(slot.power())),
                    "A57_RACE_PERSISTED_REWRITE: saved rewrite lost the cost or the slot needed during world rewind");
            var back = new RaceChange.Order(to, from);
            var returned = RaceChange.preview(actor, actor, back);
            helper.assertTrue(returned.code() == Code.OK && returned.archived()
                            && RaceChange.release(actor, actor, back, returned) == Code.OK,
                    "A57_RACE_REOPEN: returning to the Pillar Man did not select the archived slot");
            var loaded = actor.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            helper.assertTrue(loaded.getEvolutionStage() == 3 && loaded.getMode() == PillarmanMode.WIND
                            && !store.view(actor.getUUID()).archived().containsKey(from),
                    "A57_RACE_REOPEN: original training disappeared or was duplicated");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57NativeRaceChangeChecksBlockerAtReleaseAndSupportsHumanRestore(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "A57RaceBlock")) {
            actor.author();
            var order = new RaceChange.Order(RaceChange.HUMAN, vampireId());
            var quote = RaceChange.preview(actor, actor, order);
            helper.assertTrue(quote.code() == Code.OK && quote.souls() == 200, "A57_RACE_PRICE: a human of 20 health becomes a vampire for " + quote);
            long funds = TwohSoulEnergy.get(actor);
            var owner = TheWorldOverHeavenAddon.id("test_race_exchange_blocker");
            try (var blocker = PlayerPowerTransitions.registerExchangeBlocker(owner, target -> target == actor)) {
                helper.assertTrue(RaceChange.release(actor, actor, order, quote) == Code.WRONG_POWER
                                && RaceChange.current(actor) == null && TwohSoulEnergy.get(actor) == funds
                                && RaceArchives.get(actor.server).view(actor.getUUID()).revision() == 0,
                        "A57_RACE_BLOCKER: a new temporary conversion owner changed the slot, archive or budget");
            }
            helper.assertTrue(RaceChange.release(actor, actor, order, quote) == Code.OK, "Fixture could not exchange the unblocked slot");
            TwohSoulEnergy.set(actor, 0);
            var restore = new RaceJobs.RestoreRace();
            var undo = RaceJobs.preview(actor, actor, restore);
            helper.assertTrue(undo.code() == Code.OK && undo.souls() == 0
                            && RaceJobs.view(actor, actor).restores().contains(restore)
                            && RaceJobs.release(actor, actor, restore, undo) == Code.OK && RaceChange.current(actor) == null
                            && TwohSoulEnergy.get(actor) == 0
                            && RaceArchives.get(actor.server).view(actor.getUUID()).archived().containsKey(vampireId()),
                    "A57_RACE_HUMAN: native restore did not recover the original empty slot and archive the outgoing power");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57NativeRaceChangePvpAndExternalAcquisitionRespectAuthority(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try (Fixture author = new Fixture(helper, "A57RaceWriter"); Fixture target = new Fixture(helper, "A57RaceTarget")) {
            author.author();
            var zombie = ModPlayerPowers.ZOMBIE.get();
            target.body().setPowerType(zombie);
            helper.assertTrue(OverwriteMarks.contact(author, target), "Fixture could not mark target");
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(false);
            var order = new RaceChange.Order(zombie.getId(), vampireId());
            helper.assertTrue(RaceChange.preview(author, target, order).code() == Code.PVP_OFF,
                    "A57_RACE_PVP: changing another player did not count as hostile");
            server.setPvpAllowed(true);
            var quote = RaceChange.preview(author, target, order);
            helper.assertTrue(RaceChange.release(author, target, order, quote) == Code.OK
                            && !RaceJobs.view(target, target).restores().contains(new RaceJobs.RestoreRace()),
                    "A57_RACE_AUTHOR: marked target was asked to consent or could revoke the author's race change");
            target.body().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            helper.assertTrue(RaceArchives.get(server).view(target.getUUID()).rewrite().isPresent(),
                    "A57_RACE_NATIVE: a body acquired beside the written one ended the rewrite");
            target.body().takePower(ModPlayerPowers.VAMPIRISM.get());
            var view = RaceArchives.get(server).view(target.getUUID());
            helper.assertTrue(view.rewrite().isEmpty() && view.archived().containsKey(zombie.getId()),
                    "A57_RACE_NATIVE: losing the written body retained the rewrite or erased dormant training");
        } finally {
            server.setPvpAllowed(pvp);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57C13HamonUpgradePaysOnlyDifferenceAndProtectsExternalGrade(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "A57C13Hamon")) {
            actor.author();
            var target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
            helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the Hamon target");
            var half = new RaceWeaknesses.Order(RaceWeaknesses.HAMON, RaceWeaknesses.HALF);
            var quote = RaceWeaknesses.preview(actor, target, half);
            helper.assertTrue(quote.code() == Code.OK && RaceWeaknesses.release(actor, target, half, quote) == Code.OK
                            && RaceWeaknesses.HALF.equals(EntityWeaknesses.activeGrade(target, RaceWeaknesses.HAMON)),
                    "A57_C13_HALF: the registered C13 half grade was not written");
            helper.assertTrue(nativeHamonHit(target, actor, 4F), "A57_C13_HALF_DAMAGE: native Hamon damage did not halve exactly once");
            long before = TwohSoulEnergy.get(actor);
            var full = new RaceWeaknesses.Order(RaceWeaknesses.HAMON, RaceWeaknesses.FULL);
            var upgrade = RaceWeaknesses.preview(actor, target, full);
            helper.assertTrue(upgrade.code() == Code.OK && upgrade.souls() == RacePricing.quote(actor, target, 330, true)
                            && RaceWeaknesses.release(actor, target, full, upgrade) == Code.OK
                            && TwohSoulEnergy.get(actor) == before - upgrade.souls(),
                    "A57_C13_UPGRADE: a full Hamon upgrade did not pay the difference");
            helper.assertTrue(nativeHamonHit(target, actor, 1.6F), "A57_C13_FULL_DAMAGE: full suppression did not use ordinary-target damage");
            helper.assertTrue(RaceWeaknesses.listFor(target).stream().anyMatch(entry -> entry.id().equals(RaceWeaknesses.HAMON)
                            && RaceWeaknesses.FULL.equals(entry.current())), "A57_C13_MENU: registered grades missing from the current listing");
            EntityWeaknesses.setSuppression(target, RaceWeaknesses.HAMON, RaceWeaknesses.HALF);
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceWeaknesses.restore(actor, target, RaceWeaknesses.HAMON) == Code.QUOTE_CHANGED
                            && RaceWeaknesses.HALF.equals(EntityWeaknesses.activeGrade(target, RaceWeaknesses.HAMON))
                            && TwohSoulEnergy.get(actor) == funds, "A57_C13_EXTERNAL: Restore Truth cleared or charged another source's grade");
            EntityWeaknesses.setSuppression(target, RaceWeaknesses.HAMON, RaceWeaknesses.FULL);
            helper.assertTrue(RaceWeaknesses.restore(actor, target, RaceWeaknesses.HAMON) == Code.OK
                            && !EntityWeaknesses.recorded(target).containsKey(RaceWeaknesses.HAMON)
                            && TwohSoulEnergy.get(actor) == funds,
                    "A57_C13_RESTORE: the writer did not clear its unchanged suppression");
        }
        helper.succeed();
    }

    private static boolean nativeHamonHit(Zombie target, Fixture actor, float expectedBaseDamage) {
        float[] amount = {Float.NaN};
        Consumer<LivingIncomingDamageEvent> capture = event -> {
            if (event.getEntity() == target && event.getSource().is(ModDamageTypes.HAMON)) {
                amount[0] = event.getOriginalAmount();
            }
        };
        NeoForge.EVENT_BUS.addListener(capture);
        try {
            return HamonAbilityHelpers.hamonHurt(target, actor, 8F)
                    && Math.abs(amount[0] - expectedBaseDamage * HamonAbilityHelpers.configHamonDamageMultiplier()) < 0.01F;
        } finally {
            NeoForge.EVENT_BUS.unregister(capture);
        }
    }

    @GameTest(template = "empty")
    public static void a57NativeMobStartsAsPillarmanAndCanReopenItsTraining(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "A57PillarMob")) {
            actor.author();
            var mob = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 1, 2, 1);
            TwohTestIsolation.of(helper).guard(mob);
            mob.setHealth(7);
            helper.assertTrue(OverwriteMarks.contact(actor, mob), "Fixture could not mark the Villager");
            var pillarId = ResourceLocation.parse("jojo_ripples:pillarman");
            var advanced = new RaceChange.Order(null, pillarId, false, 3, PillarmanMode.WIND);
            var quote = RaceChange.preview(actor, mob, advanced);
            helper.assertTrue(quote.code() == Code.OK && quote.souls() == RacePricing.quote(actor, mob, 780, false)
                            && RaceChange.release(actor, mob, advanced, quote) == Code.OK, "A57_RACE_MOB: advanced native Pillarman exchange failed");
            var power = PowerClass.PLAYER_POWER.attachGet(mob);
            var pillar = power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            helper.assertTrue(pillar.getEvolutionStage() == 3 && pillar.getMode() == PillarmanMode.WIND && mob.getHealth() == 7,
                    "A57_RACE_MOB_MODE: the Villager lost its entry stage, mode or existing health");
            var human = new RaceChange.Order(pillarId, RaceChange.HUMAN);
            helper.assertTrue(RaceChange.release(actor, mob, human, RaceChange.preview(actor, mob, human)) == Code.OK,
                    "Fixture could not archive the mob's Pillarman state");
            var reopen = new RaceChange.Order(null, pillarId);
            var returning = RaceChange.preview(actor, mob, reopen);
            helper.assertTrue(returning.archived() && RaceChange.release(actor, mob, reopen, returning) == Code.OK
                            && power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow().getMode() == PillarmanMode.WIND,
                    "A57_RACE_MOB_REOPEN: the Villager could not resume its archived Pillarman mode");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void markedWolfKeepsItsOwnerThroughRaceChangeAndAuthorRestore(GameTestHelper helper) {
        try (Fixture author = new Fixture(helper, "RaceWolfWriter"); Fixture owner = new Fixture(helper, "RaceWolfOwner")) {
            author.author();
            owner.author();
            var wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 1, 2, 1);
            wolf.tame(owner);
            CreatureBonds.invalidate(wolf);
            // A Stand makes the marked-other price distinct from the follower rate even on a wolf.
            try (var ignored = StandUniqueness.override()) {
                PowerClass.STAND.attachGet(wolf).setStand(ModStands.MAGICIANS_RED.get());
            }
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, owner.getUUID()), "Fixture wolf lacks its owner's bond");
            var swap = new RaceJobs.Swap(new RaceChange.Order(null, vampireId()));
            long funds = TwohSoulEnergy.get(author);
            helper.assertTrue(RaceJobs.preview(author, wolf, swap).code() == Code.NEEDS_MARK,
                    "An unmarked wolf was eligible for a race change");
            helper.assertTrue(OverwriteMarks.contact(author, wolf), "Fixture could not mark another player's wolf");
            var quote = RaceJobs.preview(author, wolf, swap);
            helper.assertTrue(quote.code() == Code.OK && quote.souls() == RacePricing.quote(author, wolf, 200, false)
                            && quote.souls() != RacePricing.quote(author, wolf, 200, true),
                    "A marked wolf belonging to another player did not get the marked-other quote: " + quote);
            helper.assertTrue(RaceJobs.release(author, wolf, swap, quote) == Code.OK && vampireId().equals(RaceChange.current(wolf))
                            && TwohSoulEnergy.get(author) == funds - quote.souls()
                            && wolf.isOwnedBy(owner) && CreatureBonds.isBondedTo(wolf, owner.getUUID()),
                    "Changing the wolf's race failed, charged the wrong price or disturbed its bond");
            var restore = new RaceJobs.RestoreRace();
            helper.assertTrue(OverwriteMarks.contact(owner, wolf) && RaceJobs.preview(owner, wolf, restore).code() == Code.OWNED_RECORD
                            && RaceChange.restore(owner, wolf) == Code.OWNED_RECORD,
                    "The wolf's owner could revoke another author's race change");
            var undo = RaceJobs.preview(author, wolf, restore);
            helper.assertTrue(undo.code() == Code.OK && RaceJobs.release(author, wolf, restore, undo) == Code.OK
                            && RaceChange.current(wolf) == null && TwohSoulEnergy.get(author) == funds - quote.souls()
                            && wolf.isOwnedBy(owner) && CreatureBonds.isBondedTo(wolf, owner.getUUID()),
                    "The author could not freely restore the wolf's original race and bond");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                author.getInventory().clearContent();
                author.tickCount += 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
                helper.assertTrue(RaceJobs.preview(author, wolf, swap).code() == Code.CORPSE_LIMIT,
                        "A marked wolf belonging to another player bypassed the head requirement");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57UltimateLifeformUsesChosenAndInheritedModes(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_ul")) {
            helper.succeed();
            return;
        }
        try (Fixture actor = new Fixture(helper, "A57UltimateInherited"); Fixture human = new Fixture(helper, "A57UltimateChosen")) {
            actor.author();
            human.author();
            actor.body().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            var pillar = actor.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            pillar.setEvolutionStage(3, actor);
            pillar.setMode(PillarmanMode.WIND, actor);
            var ultimate = ResourceLocation.parse("rotp_ul:ultimate_lifeform");
            var inherited = new RaceChange.Order(RaceChange.current(actor), ultimate, false, 1, PillarmanMode.HEAT);
            helper.assertTrue(RaceChange.release(actor, actor, inherited, RaceChange.preview(actor, actor, inherited)) == Code.OK
                            && savedUltimateMode(actor).equals("WIND"),
                    "A57_ULF_MODE_INHERITED: the original Pillarman's mode was not kept");
            var chosen = new RaceChange.Order(null, ultimate, false, 1, PillarmanMode.LIGHT);
            helper.assertTrue(RaceChange.release(human, human, chosen, RaceChange.preview(human, human, chosen)) == Code.OK
                            && savedUltimateMode(human).equals("LIGHT"),
                    "A57_ULF_MODE_CHOSEN: the fresh Ultimate Lifeform did not get the chosen mode");
        }
        helper.succeed();
    }

    private static String savedUltimateMode(Fixture player) {
        return player.body().getCurTypeData().serializeNBT(player.registryAccess()).getString("PillarmanMode");
    }

    @GameTest(template = "empty")
    public static void a57UlfWeaknessGradesFollowCoordinatorPartThresholds(GameTestHelper helper) {
        var freeze = RaceWeaknesses.limitId(ResourceLocation.parse("rotp_ul:high_altitude_freeze"));
        var loss = RaceWeaknesses.limitId(ResourceLocation.parse("rotp_ul:environmental_power_loss"));
        var pickaxe = RaceWeaknesses.limitId(ResourceLocation.parse("rotp_ul:stone_form_pickaxe"));
        var spine = TwohCorpseLimits.part("spine");
        var head = TwohCorpseLimits.part("head");
        var arm = TwohCorpseLimits.part("left_arm");
        var heart = TwohCorpseLimits.part("heart");
        var all = CorpsePower.allPartIds();
        var tooFew = TwohCorpseLimits.forParts(freeze, Set.of(spine, head)).gates().get("rotp_ul:full");
        var withoutSpine = TwohCorpseLimits.forParts(freeze, Set.of(head, arm, heart)).gates().get("rotp_ul:full");
        var enough = TwohCorpseLimits.forParts(freeze, Set.of(spine, head, arm)).gates().get("rotp_ul:full");
        var onlyThree = TwohCorpseLimits.forParts(loss, Set.of(spine, head, arm)).gates().get("rotp_ul:full");
        for (var missing : all) {
            var ten = new java.util.HashSet<>(all);
            ten.remove(missing);
            var gate = TwohCorpseLimits.forParts(loss, ten).gates().get("rotp_ul:full");
            helper.assertTrue(gate != null && !gate.available(),
                    "A57_C13_ULF_POWER_LOSS: ten parts without " + missing + " must leave the gate locked");
        }
        var complete = TwohCorpseLimits.forParts(loss, all).gates().get("rotp_ul:full");
        var basic = TwohCorpseLimits.forParts(pickaxe, Set.of());
        helper.assertTrue(tooFew != null && !tooFew.available() && withoutSpine != null && !withoutSpine.available()
                        && enough != null && enough.available(),
                "A57_C13_ULF_PARTS: ULF altitude requires three parts including the spine");
        helper.assertTrue(onlyThree != null && !onlyThree.available()
                        && complete != null && complete.available(),
                "A57_C13_ULF_POWER_LOSS: environmental power loss must require every part");
        helper.assertTrue(basic.enabled("race_stage_two") && basic.gates().isEmpty(),
                "A57_C13_ULF_PICKAXE: stone form pickaxe protection needs no corpse part");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57VanillaSunMixinCutsOnlyTheDaylightCheck(GameTestHelper helper) {
        var level = helper.getLevel();
        long time = level.getDayTime();
        float rain = level.getRainLevel(1.0F);
        float thunder = level.getThunderLevel(1.0F);
        var zombie = new SunZombie(level);
        zombie.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)).add(0, 80, 0));
        try {
            level.setRainLevel(0.0F);
            level.setThunderLevel(0.0F);
            // Seed the cached night light before switching the clock to noon.
            level.setDayTime(18_000);
            level.updateSkyBrightness();
            level.setDayTime(6_000);
            level.updateSkyBrightness();
            boolean couldBurn = false;
            for (int roll = 0; roll < 512 && !couldBurn; roll++) couldBurn = zombie.burnRoll();
            helper.assertTrue(couldBurn, "A57_C13_VANILLA_PREMISE: the native sunlight check never became true");
            helper.assertTrue(EntityWeaknesses.setSuppression(zombie, RaceVanillaWeaknesses.DAYLIGHT_FIRE, RaceVanillaWeaknesses.FULL),
                    "A57_C13_VANILLA: vanilla zombie did not expose the registered weakness");
            for (int roll = 0; roll < 512; roll++) {
                helper.assertFalse(zombie.burnRoll(), "A57_C13_VANILLA: suppressed zombie still passed its native dawn burn check");
            }
        } finally {
            level.setDayTime(time);
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            level.updateSkyBrightness();
            zombie.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ActiveZeroingRestoresOnlyItsOwnRaceAndKeepsSouls(GameTestHelper helper) {
        var level = helper.getLevel();
        try (Fixture actor = new Fixture(helper, "A57ZeroActor"); Fixture other = new Fixture(helper, "A57ZeroOther")) {
            actor.author();
            other.author();
            var order = new RaceChange.Order(null, vampireId());
            helper.assertTrue(RaceChange.release(actor, actor, order, RaceChange.preview(actor, actor, order)) == Code.OK
                            && RaceChange.release(other, other, order, RaceChange.preview(other, other, order)) == Code.OK,
                    "Fixture could not create the two active race changes");
            long funds = TwohSoulEnergy.get(actor);
            var region = new AABB(actor.blockPosition()).inflate(16);
            ZeroingEvent.post(actor, level, region, true);
            helper.assertTrue(vampireId().equals(RaceChange.current(actor)), "A57_ZERO_AUTOMATIC: an automatic zero removed the race write");
            ZeroingEvent.post(actor, level, region, false);
            helper.assertTrue(RaceChange.current(actor) == null && vampireId().equals(RaceChange.current(other))
                            && TwohSoulEnergy.get(actor) == funds,
                    "A57_ZERO_OWNER: active zeroing failed to restore its own race, changed the other player or charged souls");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_zeroing_realm_race")
    public static void zeroingCannotRestoreRaceInTheRealm(GameTestHelper helper) throws java.io.IOException {
        var level = helper.getLevel();
        var realm = TwohRealmGameTests.heavenLevel(level);
        try (Fixture actor = new Fixture(helper, "RealmRace")) {
            actor.author();
            var order = new RaceChange.Order(null, vampireId());
            helper.assertTrue(RaceChange.release(actor, actor, order, RaceChange.preview(actor, actor, order)) == Code.OK,
                    "Could not apply a race before admission");
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(actor), 60) && actor.level() == realm,
                    "Could not enter the realm");
            try {
                ZeroingEvent.post(actor, realm, actor.getBoundingBox(), false);
                helper.assertTrue(vampireId().equals(RaceChange.current(actor)), "Zeroing changed a race in the realm");
            } finally {
                RealmService.back(actor);
            }
            ZeroingEvent.post(actor, level, actor.getBoundingBox(), false);
            helper.assertTrue(RaceChange.current(actor) == null, "Zeroing outside the realm did not recover");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "a57_race_whole_world", timeoutTicks = 180)
    public static void a57WholeRewindKeepsWrittenRaceButRestoresMobHealth(GameTestHelper helper) {
        var level = helper.getLevel();
        var actor = new Fixture(helper, "A57RewindAuthor");
        actor.author();
        var mob = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 2, 2, 1);
        mob.setHealth(13);
        PowerClass.PLAYER_POWER.attachGet(mob).setPowerType(ModPlayerPowers.HAMON.get());
        var removedMob = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 2, 2, 3);
        TwohTestIsolation.of(helper).guard(mob, removedMob);
        removedMob.setHealth(12);
        PowerClass.PLAYER_POWER.attachGet(removedMob).setPowerType(ModPlayerPowers.HAMON.get());
        var removedId = removedMob.getUUID();
        var id = mob.getUUID();
        var opened = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(
                TheWorldOverHeavenAddon.id("test_race_rewind"), null));
        var mark = opened.session();
        helper.assertTrue(mark != null, "A57_RACE_REWIND_PREMISE: world mark could not be opened");
        boolean[] finished = { false };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(mark.state() == HistorySession.State.OPEN, "Waiting for world mark"))
                .thenExecute(() -> {
                    helper.assertTrue(OverwriteMarks.contact(actor, mob), "Fixture could not mark the rewind mob");
                    var order = new RaceChange.Order(hamonId(), vampireId());
                    var quote = RaceChange.preview(actor, mob, order);
                    helper.assertTrue(RaceChange.release(actor, mob, order, quote) == Code.OK, "Fixture could not change the rewind mob");
                    mob.setHealth(4);
                    helper.assertTrue(OverwriteMarks.contact(actor, removedMob), "Fixture could not mark the mob that leaves the world");
                    helper.assertTrue(RaceChange.release(actor, removedMob, order, RaceChange.preview(actor, removedMob, order)) == Code.OK,
                            "Fixture could not change the mob that leaves the world");
                    removedMob.discard();
                    helper.assertTrue(level.getEntity(removedId) == null, "Fixture mob was still visible to the Pre hook");
                })
                .thenExecute(() -> WorldHistory.runAtSafePoint(level.getServer(), () -> finished[0] =
                        mark.prepareRewind(RewindRequest.EVERYTHING.leaving(actor.getUUID())).run()))
                .thenWaitUntil(() -> helper.assertTrue(finished[0], "Waiting for the whole-world rewind"))
                .thenExecute(() -> {
                    try {
                        var restored = (net.minecraft.world.entity.LivingEntity) level.getEntity(id);
                        helper.assertTrue(restored != null && vampireId().equals(RaceChange.current(restored)) && restored.getHealth() == 13,
                                "A57_RACE_REWIND: the written race was lost or its rollback preserved unrelated mob health");
                        var loadedAfter = (net.minecraft.world.entity.LivingEntity) level.getEntity(removedId);
                        helper.assertTrue(loadedAfter != null && vampireId().equals(RaceChange.current(loadedAfter))
                                        && loadedAfter.getHealth() == 12,
                                "A57_RACE_REWIND_RETURNED: the mob returned with its old race or unrelated health");
                    } finally {
                        mark.close();
                        var restored = level.getEntity(id);
                        if (restored != null) restored.discard();
                        var returned = level.getEntity(removedId);
                        if (returned != null) returned.discard();
                        actor.close();
                    }
                }).thenSucceed();
    }

    /** Whoever was overwritten at the mark is so again after the rewind. */
    @GameTest(template = "empty", batch = "a57_race_rewind_undone", timeoutTicks = 180)
    public static void aRaceUndoneSinceTheMarkCanBeUndoneOnceMoreAfterTheRewind(GameTestHelper helper) {
        var level = helper.getLevel();
        var actor = new Fixture(helper, "A57RewindUndone");
        actor.author();
        var mob = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 2, 2, 1);
        TwohTestIsolation.of(helper).guard(mob);
        var id = mob.getUUID();
        var power = PowerClass.PLAYER_POWER.attachGet(mob);
        power.setPowerType(ModPlayerPowers.HAMON.get());
        power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow().setBreathingLevel(70);
        Consumer<RaceJobs.Edit> write = edit -> {
            var target = (LivingEntity) level.getEntity(id);
            helper.assertTrue(OverwriteMarks.contact(actor, target), "The fixture could not mark the villager");
            helper.assertValueEqual(RaceJobs.release(actor, target, edit, RaceJobs.preview(actor, target, edit)), Code.OK, "What came of " + edit);
        };
        var restore = new RaceJobs.RestoreRace();
        Consumer<Boolean> assertVampire = vampire -> {
            var page = RaceJobs.view(actor, (LivingEntity) level.getEntity(id));
            helper.assertValueEqual(page.current(), vampire ? vampireId() : hamonId(), "The villager's race");
            helper.assertValueEqual(page.held(), vampire ? List.of(hamonId(), vampireId()) : List.of(hamonId()), "What the villager holds");
            helper.assertValueEqual(page.trainings().get(hamonId()).get(Field.BREATHING), 70.0, "The villager's breathing");
            helper.assertValueEqual(page.restores(), vampire ? List.of(restore) : List.of(), "What can be undone on the villager");
        };
        write.accept(new RaceJobs.Swap(new RaceChange.Order(hamonId(), vampireId())));
        var mark = WorldHistory.openWholeWorld(level.getServer(),
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("test_race_rewind_undone"), null)).session();
        helper.assertTrue(mark != null, "The fixture could not mark the world");
        boolean[] finished = { false };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(mark.state() == HistorySession.State.OPEN, "Waiting for the world's mark"))
                .thenExecute(() -> {
                    assertVampire.accept(true);
                    write.accept(restore);
                    assertVampire.accept(false);
                    WorldHistory.runAtSafePoint(level.getServer(), () -> finished[0] =
                            mark.prepareRewind(RewindRequest.EVERYTHING.leaving(actor.getUUID())).run());
                })
                .thenWaitUntil(() -> helper.assertTrue(finished[0], "Waiting for the rewind"))
                .thenExecute(() -> {
                    try {
                        assertVampire.accept(true);
                        write.accept(restore);
                        assertVampire.accept(false);
                    } finally {
                        mark.close();
                        var returned = level.getEntity(id);
                        if (returned != null) returned.discard();
                        actor.close();
                    }
                })
                .thenSucceed();
    }

    private static ResourceLocation hamonId() { return ModPlayerPowers.HAMON.get().getId(); }
    private static ResourceLocation vampireId() { return ModPlayerPowers.VAMPIRISM.get().getId(); }

    private static final class SunZombie extends Zombie {
        SunZombie(Level level) { super(EntityType.ZOMBIE, level); }
        @Override public float getLightLevelDependentMagicValue() { return 1; }
        boolean burnRoll() { return isSunBurnTick(); }
    }
}
