package rotp.addons.twoh.overwrite.stand;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.StandNegation;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.stand.StandOverwrites.Operation;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandProgression;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandOverwriteGameTests {
    private static final String BATCH = "twohWave4Stand";
    private static final String C7_BATCH = "twoh_c7_stand_zeroing";
    private static final ResourceLocation FIXTURE = TheWorldOverHeavenAddon.id("stand_overwrite_gametest");
    private static final Set<UUID> C7_ZEROERS = new HashSet<>();
    private static UUID vetoExtractFor;
    private static UUID vetoInsertFor;

    static {
        WorldStateExemptions.register(TheWorldOverHeavenAddon.id("stand_zeroing_gametest"),
                entity -> C7_ZEROERS.contains(entity.getUUID()));
    }

    private StandOverwriteGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void o59LandedStandMarksFollowUserAndStandIdentity(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            StandEntity hitter = scene.summon(StandSlots.basePower(author));
            LivingEntity user = scene.mob(2);
            StandPower power = scene.give(user, ModStands.THE_WORLD.get());
            StandEntity first = scene.summon(power);
            var key = new StandOverwriteMarks.Key(user.getUUID(), ModStands.THE_WORLD.getId());
            var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, hitter);

            helper.assertTrue(user.hurt(source, 1) && OverwriteMarks.hasMark(author, user),
                    "A landed user hit did not make a living mark");
            helper.assertTrue(StandOverwriteMarks.resolve(author, key) == null, "A user hit marked his Stand");
            user.invulnerableTime = 0;

            Consumer<LivingIncomingDamageEvent> cancellation = event -> {
                if (event.getEntity() == first) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, cancellation);
            try {
                first.hurt(source, 2);
                helper.assertTrue(StandOverwriteMarks.resolve(author, key) == null, "A cancelled Stand hit made a mark");
            } finally {
                NeoForge.EVENT_BUS.unregister(cancellation);
            }
            user.invulnerableTime = 0;
            first.invulnerableTime = 0;
            helper.assertTrue(first.hurt(source, 3) && StandOverwriteMarks.resolve(author, key) != null
                    && OverwriteMarks.hasMark(author, user), "A landed Stand hit did not add both distinct marks");

            StandSlots.unsummonAll(user);
            helper.assertTrue(StandOverwriteMarks.resolve(author, key) != null, "Recall removed a user's Stand mark");
            StandEntity second = scene.summon(power);
            helper.assertTrue(second != first && StandOverwriteMarks.resolve(author, key).power() == power,
                    "An unchanged Stand identity did not survive re-summon");

            helper.assertTrue(StandPowerTransitions.extract(power, key.standId(), new TransitionContext(FIXTURE, null)).applied(),
                    "Could not remove the fixture Stand");
            helper.assertTrue(StandOverwriteMarks.resolve(author, key) == null, "A lost Stand kept its live mark");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o59SharesOldestTouchAcrossLivingAndStandRows(GameTestHelper helper) {
        int previousLimit = TwohConfig.maxEntityMarks();
        TwohConfig.MAX_ENTITY_MARKS.set(32);
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            StandEntity hitter = scene.summon(StandSlots.basePower(author));
            LivingEntity user = scene.mob(2);
            StandEntity victim = scene.summon(scene.give(user, ModStands.THE_WORLD.get()));
            var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, hitter);

            helper.assertTrue(victim.hurt(source, 2), "The fixture Stand hit did not land");
            int capacity = OverwriteMarks.capacity(author);
            helper.assertTrue(capacity >= 2, "The fixture requires two mark slots");
            for (int index = 0; index < capacity - 2; index++) {
                helper.assertTrue(OverwriteMarks.contact(author, scene.mob(3)), "Could not fill the shared mark capacity");
            }
            helper.assertTrue(OverwriteMarks.marks(author).size() == capacity - 1 && StandOverwriteMarks.marks(author).size() == 1,
                    "Living and Stand rows did not occupy the same capacity");
            OverwriteMarks.contact(author, user);
            helper.assertTrue(OverwriteMarks.contact(author, scene.mob(3)), "Could not add the newest contact");
            helper.assertTrue(StandOverwriteMarks.marks(author).isEmpty()
                    && OverwriteMarks.marks(author).size() == capacity && OverwriteMarks.hasMark(author, user),
                    "The oldest Stand row survived after its user's living row moved to the newest position");
        } finally {
            TwohConfig.MAX_ENTITY_MARKS.set(previousLimit);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_large_records")
    public static void unlimitedStandMarksKeepOldOwnershipRows(GameTestHelper helper) {
        int previousLimit = TwohConfig.maxEntityMarks();
        TwohConfig.MAX_ENTITY_MARKS.set(TwohConfig.UNLIMITED);
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            StandEntity hitter = scene.summon(StandSlots.basePower(author));
            var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, hitter);
            var stand = ModStands.THE_WORLD.get();
            List<StandOverwriteMarks.Key> keys = new ArrayList<>();
            LivingEntity oldestUser = null;
            for (int index = 0; index < 300; index++) {
                LivingEntity user = scene.mob(2);
                if (oldestUser == null) oldestUser = user;
                var manifestation = scene.summon(scene.give(user, stand));
                helper.assertTrue(StandOverwriteMarks.record(author, manifestation, source),
                        "Could not mark Stand ownership row " + index);
                keys.add(new StandOverwriteMarks.Key(user.getUUID(), stand.getId()));
            }
            helper.assertValueEqual(StandOverwriteMarks.marks(author).stream().map(StandOverwriteMarks.Mark::key).toList(),
                    keys, "An older Stand ownership row was lost");
            long initialVersion = StandOverwriteMarks.version(author);
            StandSlots.unsummonAll(oldestUser);
            helper.assertTrue(StandOverwriteMarks.isVisible(author, keys.getFirst()),
                    "Recalling the oldest marked Stand removed its ownership row");
            oldestUser.discard();
            helper.assertTrue(!StandOverwriteMarks.isVisible(author, keys.getFirst())
                            && StandOverwriteMarks.isVisible(author, keys.getLast())
                            && StandOverwriteMarks.marks(author).size() == 299
                            && StandOverwriteMarks.version(author) != initialVersion,
                    "An entity leave did not remove only its oldest Stand ownership row");
        } finally {
            TwohConfig.MAX_ENTITY_MARKS.set(previousLimit);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o59EraseIsFullPriceAndProgressionSurvives(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            ServerPlayer victim = scene.player(2);
            ServerPlayer nonAuthor = scene.player(4);
            StandPower power = scene.give(victim, ModStands.THE_WORLD.get());
            var target = StandOverwrites.target(victim, ModStands.THE_WORLD.getId());
            var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());

            power.setResolveLevel(0);
            helper.assertTrue(StandOverwrites.price(cost, 800, author, target, Operation.STAND_ERASE, 0, 0, 0.1, 1).souls() == 4800,
                    "Resolve 0 Stand erasure was discounted");
            power.setResolveLevel(4);
            helper.assertTrue(StandOverwrites.price(cost, 800, author, target, Operation.STAND_ERASE, 0, 0, 0.1, 1).souls() == 9600,
                    "Resolve 4 Stand erasure was discounted or lost its resolve factor");
            var self = StandOverwrites.target(author, TheWorldOverHeavenAddon.STAND_ID);
            helper.assertTrue(StandOverwrites.check(author, self, Operation.STAND_ERASE, 0, full(Operation.STAND_ERASE))
                    == Code.WRONG_TARGET, "Stand erasure targeted TWOH itself");

            var stand = power.getStandInstance().orElseThrow();
            stand.removePart(StandPart.LEGS);
            var skin = Optional.of(TheWorldOverHeavenAddon.id("fixture_skin"));
            stand.setCustomSkin(skin);
            power.getCurTypeData()._setSkillUnlocked("time_stop", true, false);
            power.getCurTypeData().setAbilityLearningProgressPoints("time_stop", 35, 100, power);

            helper.assertTrue(StandOverwrites.apply(author, target, Operation.STAND_ERASE, 0, 0, 4800,
                    Optional.of(UUID.randomUUID()), full(Operation.STAND_ERASE)), "Contextual Stand extraction failed");
            var row = onlyRow(helper, victim, Operation.STAND_ERASE);
            helper.assertTrue(!power.hasPower() && row.expires() == 0 && row.realmBinding().isEmpty(),
                    "The erased Stand was present or its state could expire or bind to the realm");
            helper.assertTrue(StandUniquenessApi.isCountedPlayer(victim)
                    && StandUniquenessApi.isHeldByAPlayer(scene.level.getServer(), ModStands.THE_WORLD.getId()),
                    "The erased Stand was not reserved in the native player registry");
            helper.assertTrue(StandOverwrites.canRestore(nonAuthor, row.id()) == Code.NO_PERMISSION
                    && !StandOverwrites.restore(nonAuthor, row.id()), "A non-author could restore an erased Stand");

            var ledger = StandOverwriteRecords.get(scene.level.getServer());
            var reloaded = StandOverwriteRecords.load(ledger.save(new CompoundTag(), scene.level.registryAccess()),
                    scene.level.registryAccess());
            var encoded = reloaded.find(row.id());
            helper.assertTrue(encoded != null && encoded.write().stand().isPresent() && encoded.write().progression().isPresent(),
                    "The erased Stand or progression was lost in saved data");
            ledger.put(encoded);

            scene.give(victim, ModStands.STAR_PLATINUM.get());
            helper.assertTrue(StandOverwrites.canRestore(author, row.id()) == Code.LIMIT_REACHED
                    && !StandOverwrites.restore(author, row.id()), "Restore replaced another Stand");
            helper.assertTrue(StandPowerTransitions.fullReset(power, new TransitionContext(FIXTURE, null)).applied()
                    && StandProgression.peek(power, ModStands.THE_WORLD.getId()).isEmpty(),
                    "The fixture did not clear the core's independent progression before testing escrow");

            helper.assertTrue(StandOverwrites.restore(author, row.id()), "The author could not restore the extracted Stand");
            var restored = power.getStandInstance().orElseThrow();
            helper.assertTrue(restored.getStandId().equals(ModStands.THE_WORLD.getId()) && !restored.hasPart(StandPart.LEGS)
                    && restored.getSelectedSkin().equals(skin) && power.getResolveLevel() == 4
                    && power.getCurTypeData().isSkillUnlocked("time_stop")
                    && power.getCurTypeData().getAbilityLearningProgressPoints("time_stop") == 35,
                    "Restore lost the original Stand parts, skin, resolve or trained skill progress");
            helper.assertTrue(StandOverwrites.records(victim).isEmpty()
                    && !StandUniquenessApi.release(scene.level.getServer(), victim.getUUID(),
                            TheWorldOverHeavenAddon.MOD_ID + ":" + row.id()),
                    "Successful restore retained its record or reservation");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatIsWrittenOnAStandGoesOnWithAUserThatTurns(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            var written = (Mob) scene.mob(2);
            StandPower power = scene.give(written, ModStands.THE_WORLD.get());
            power.setResolveLevel(1);
            var target = StandOverwrites.target(written, ModStands.THE_WORLD.getId());
            helper.assertTrue(StandOverwrites.apply(author, target, Operation.STAND_AWAKENING, 4, 0, 1, Optional.empty(), full(Operation.STAND_AWAKENING))
                    && StandOverwrites.apply(author, target, Operation.SEAL_ALL, 0, 0, 1, Optional.empty(), full(Operation.SEAL_ALL)),
                    "Could not raise and seal the fixture Stand");
            var bereft = (Mob) scene.mob(3);
            scene.give(bereft, ModStands.STAR_PLATINUM.get());
            helper.assertTrue(StandOverwrites.apply(author, StandOverwrites.target(bereft, ModStands.STAR_PLATINUM.getId()),
                    Operation.STAND_ERASE, 0, 0, 1, Optional.empty(), full(Operation.STAND_ERASE)), "Could not erase the fixture Stand");

            // As another mod may do it: by the game's own method, without the event.
            Mob now = written.convertTo(EntityType.ZOMBIFIED_PIGLIN, true);
            scene.mobs.add(now);
            Mob nowBereft = bereft.convertTo(EntityType.ZOMBIFIED_PIGLIN, true);
            scene.mobs.add(nowBereft);
            helper.assertTrue(StandOverwrites.records(written).isEmpty() && StandOverwrites.records(bereft).isEmpty(),
                    "The old bodies kept rows");
            onlyRow(helper, now, Operation.SEAL_ALL);
            var raised = onlyRow(helper, now, Operation.STAND_AWAKENING);
            var erased = onlyRow(helper, nowBereft, Operation.STAND_ERASE);
            helper.assertValueEqual(StandOverwrites.authored(author).size(), 3, "The rows on the author's list");
            var registries = scene.level.registryAccess();
            var reloaded = StandOverwriteRecords.load(StandOverwriteRecords.get(scene.level.getServer())
                    .save(new CompoundTag(), registries), registries);
            helper.assertTrue(reloaded.forUser(now.getUUID()).size() == 2 && reloaded.forUser(nowBereft.getUUID()).size() == 1,
                    "The rows did not go along into the saved file");

            helper.assertTrue(StandOverwrites.restore(author, raised.id()) && StandPower.get(now).getResolveLevel() == 1,
                    "The undo did not reach the raised Stand: " + StandPower.get(now).getResolveLevel());
            helper.assertTrue(StandOverwrites.restore(author, erased.id())
                    && StandPower.get(nowBereft).getPowerType() == ModStands.STAR_PLATINUM.get(), "The erased Stand did not come back");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aRestartKeepsTheRowsOfTheDeadOffTheListAndOnRecord(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            LivingEntity victim = scene.mob(2);
            scene.give(victim, ModStands.THE_WORLD.get());
            helper.assertTrue(StandOverwrites.apply(author, StandOverwrites.target(victim, ModStands.THE_WORLD.getId()),
                    Operation.SEAL_ALL, 0, 0, 1, Optional.empty(), full(Operation.SEAL_ALL)), "Could not seal the fixture Stand");
            var row = onlyRow(helper, victim, Operation.SEAL_ALL);
            victim.remove(Entity.RemovalReason.KILLED);
            var registries = scene.level.registryAccess();
            var reloaded = StandOverwriteRecords.load(
                    StandOverwriteRecords.get(scene.level.getServer()).save(new CompoundTag(), registries), registries);
            helper.assertTrue(reloaded.forAuthor(author.getUUID()).isEmpty(), "After a restart his list shows a dead creature's Stand");
            helper.assertTrue(reloaded.find(row.id()) != null && reloaded.setGone(victim.getUUID(), false)
                    && reloaded.forAuthor(author.getUUID()).size() == 1, "The row did not come back with the creature");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o59EraseAndRestoreVetoKeepThePriorState(GameTestHelper helper) {
        StandPowerTransitions.registerVeto(FIXTURE, StandOverwriteGameTests::vetoExtract);
        StandPowerTransitions.registerMutationVeto(FIXTURE, StandOverwriteGameTests::vetoInsert);
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            LivingEntity user = scene.mob(2);
            StandPower power = scene.give(user, ModStands.THE_WORLD.get());
            var target = StandOverwrites.target(user, ModStands.THE_WORLD.getId());
            vetoExtractFor = user.getUUID();
            try {
                helper.assertTrue(!StandOverwrites.apply(author, target, Operation.STAND_ERASE, 0, 0, 4800,
                        Optional.empty(), full(Operation.STAND_ERASE)) && power.hasPower()
                        && StandOverwrites.records(user).isEmpty(), "Extract veto removed the Stand or committed a record");
            } finally {
                vetoExtractFor = null;
            }
            helper.assertTrue(StandOverwrites.apply(author, target, Operation.STAND_ERASE, 0, 0, 4800,
                    Optional.empty(), full(Operation.STAND_ERASE)), "The normal mob extraction was refused");
            var row = onlyRow(helper, user, Operation.STAND_ERASE);
            vetoInsertFor = user.getUUID();
            try {
                helper.assertTrue(!StandOverwrites.restore(author, row.id()) && !power.hasPower()
                        && StandOverwrites.records(user).contains(row), "Restore veto discarded the original escrow");
            } finally {
                vetoInsertFor = null;
            }
            helper.assertTrue(StandOverwrites.restore(author, row.id()) && power.hasPower(),
                    "The mob's original Stand was not restored after the veto cleared");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o59AwakeningPinsAndRestoresResolve(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            ServerPlayer victim = scene.player(2);
            StandPower power = scene.give(victim, ModStands.THE_WORLD.get());
            var target = StandOverwrites.target(victim, ModStands.THE_WORLD.getId());
            var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());

            power.setResolveLevel(4);
            helper.assertTrue(StandOverwrites.price(cost, 400, author, target, Operation.STAND_AWAKENING, 2, 0, 1, 1).souls()
                    == 4800, "A two-level change on a 20 HP Stand user cost the wrong number of souls");
            var own = StandOverwrites.target(author, TheWorldOverHeavenAddon.STAND_ID);
            own.power().setResolveLevel(0);
            helper.assertTrue(StandOverwrites.price(cost, 400, author, own, Operation.STAND_AWAKENING, 1, 0, 1, 1).souls()
                    == 400, "A one-level change on the author's own 20 HP Stand cost the wrong number of souls");
            helper.assertTrue(StandOverwrites.check(author, target, Operation.STAND_AWAKENING, 1.5, full(Operation.STAND_AWAKENING))
                    == Code.WRONG_TARGET && StandOverwrites.check(author, target, Operation.STAND_AWAKENING, 5,
                            full(Operation.STAND_AWAKENING)) == Code.WRONG_TARGET,
                    "Awakening accepted a fractional or out-of-range Resolve level");

            var peak = full(Operation.STAND_AWAKENING);
            helper.assertTrue(StandOverwrites.apply(author, target, Operation.STAND_AWAKENING, 2, 0, 4800, Optional.empty(), peak)
                    && power.getResolveLevel() == 2, "The first awakening did not lower Resolve");
            power.setResolveLevel(3);
            StandOverwrites.refresh(scene.level.getServer());
            helper.assertTrue(power.getResolveLevel() == 2, "A core Resolve gain cleared the awakening pin");

            helper.assertTrue(StandOverwrites.apply(author, target, Operation.STAND_AWAKENING, 3, 0, 2400, Optional.empty(), peak)
                    && power.getResolveLevel() == 3, "The rewritten awakening did not raise Resolve");
            var row = onlyRow(helper, victim, Operation.STAND_AWAKENING);
            helper.assertTrue(StandOverwrites.restore(author, row.id()) && power.getResolveLevel() == 4,
                    "Restore used the last overwritten level rather than the original");
            power.setResolveLevel(1);
            StandOverwrites.refresh(scene.level.getServer());
            helper.assertTrue(power.getResolveLevel() == 1, "Resolve remained pinned after restore");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o59SealAllUsesNativeHotbarsAndCorpseTiers(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            ServerPlayer victim = scene.player(2);
            StandPower power = scene.give(victim, ModStands.THE_WORLD.get());
            var target = StandOverwrites.target(victim, ModStands.THE_WORLD.getId());
            var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
            var noParts = TwohCorpseLimits.forParts(Operation.SEAL_ALL.id(), Set.of());
            var rightEye = TwohCorpseLimits.forParts(Operation.SEAL_ALL.id(), Set.of(TwohCorpseLimits.part("right_eye")));

            helper.assertTrue(StandOverwrites.check(author, target, Operation.SEAL_ALL, 0, noParts)
                    == Code.CORPSE_PART_REQUIRED, "Seal all was offered before the right eye");
            for (Operation op : List.of(Operation.STAND_ERASE, Operation.STAND_AWAKENING)) {
                var onlyRightEye = TwohCorpseLimits.forParts(op.id(), Set.of(TwohCorpseLimits.part("right_eye")));
                helper.assertTrue(StandOverwrites.check(author, target, op, 0, onlyRightEye)
                        == Code.CORPSE_ALL_NINE_REQUIRED, "The right eye alone unlocked a full-corpse Stand operation " + op);
            }
            helper.assertTrue(StandOverwrites.price(cost, 150, author, target, Operation.SEAL_ALL, 0, 0, 1, 1).souls() == 900,
                    "Seal all on a 20 HP Stand user did not quote 900");
            helper.assertTrue(StandOverwrites.apply(author, target, Operation.SEAL_ALL, 0, 0, 900, Optional.empty(), rightEye),
                    "The right eye did not unlock seal all");
            var row = onlyRow(helper, victim, Operation.SEAL_ALL);
            helper.assertTrue(row.expires() - row.created() == 1200, "The right eye should seal the hotbars for 1,200 ticks");
            for (String skill : List.of("ts_punch", "time_stop", "time_stop_blink")) {
                var ability = power.getAbility(skill);
                helper.assertTrue(StandOverwrites.sealedBy(victim, power, ability)
                                && (!ability.endsOtherHoldOnPress() || refused(power, skill)),
                        "The full-seal query or native ability gate admitted " + skill);
            }
            for (String basic : List.of("punch", "barrage", "heavy_punch", "guard")) {
                helper.assertTrue(!StandOverwrites.sealedBy(victim, power, power.getAbility(basic))
                                && !refused(power, basic), "The full seal refused basic " + basic);
            }

            helper.assertTrue(StandOverwrites.restore(author, row.id()) && !refused(power, "time_stop"),
                    "Restore did not release the native seal");
            helper.assertTrue(StandOverwrites.apply(author, target, Operation.SEAL_ALL, 0, 0, 900, Optional.empty(),
                    full(Operation.SEAL_ALL)) && onlyRow(helper, victim, Operation.SEAL_ALL).expires() == 0,
                    "Complete Corpse did not make seal all permanent");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void unlimitedStandQuotaAndAuthorIndexSurviveReplacementAndReload(GameTestHelper helper) {
        int oldTarget = TwohConfig.maxOverwritesPerTarget();
        int oldAuthor = TwohConfig.maxOverwritesPerAuthor();
        try (var scene = new Scene(helper)) {
            var author = scene.author();
            var other = scene.author();
            var victim = scene.mob(2);
            var secondVictim = scene.mob(4);
            var type = ModStands.THE_WORLD.get();
            scene.give(victim, type);
            scene.give(secondVictim, type);
            var target = StandOverwrites.target(victim, type.getId());
            var second = StandOverwrites.target(secondVictim, type.getId());
            var seal = Operation.SEAL_ALL;
            var awakening = Operation.STAND_AWAKENING;
            var sealLimits = full(seal);
            var awakeningLimits = full(awakening);

            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(1);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(1);
            helper.assertTrue(StandOverwrites.apply(author, target, seal, 0, 0, 1, Optional.empty(), sealLimits),
                    "The first Stand write must fit both finite caps");
            var original = onlyRow(helper, victim, seal);
            helper.assertValueEqual(StandOverwrites.check(other, target, awakening, 1, awakeningLimits), Code.LIMIT_REACHED,
                    "Finite target cap must count another author's Stand row");
            helper.assertValueEqual(StandOverwrites.check(author, second, seal, 0, sealLimits), Code.LIMIT_REACHED,
                    "Finite Stand author cap must count rows on other targets");
            var living = TheWorldOverHeavenAddon.id("effect_beneficial");
            helper.assertFalse(OverwriteStates.canWrite(other, victim, living),
                    "A living write left the Stand row out of the shared target cap");
            helper.assertFalse(OverwriteStates.canWrite(author, secondVictim, living),
                    "A living write left the author's Stand row out of the shared author cap");

            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(TwohConfig.UNLIMITED);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(TwohConfig.UNLIMITED);
            helper.assertTrue(StandOverwrites.apply(author, target, awakening, 1, 0, 1, Optional.empty(), awakeningLimits),
                    "Unlimited quotas must accept a second Stand row on the same target and author");
            helper.assertTrue(StandOverwrites.apply(other, target, seal, 0, 0, 1, Optional.empty(), sealLimits),
                    "The second author could not take over the seal");
            var replacement = onlyRow(helper, victim, seal);
            var pin = onlyRow(helper, victim, awakening);
            var data = StandOverwriteRecords.get(scene.level.getServer());
            helper.assertTrue(data.find(original.id()) == null && StandOverwrites.authored(author).equals(List.of(pin))
                    && StandOverwrites.authored(other).equals(List.of(replacement)), "Replacement left stale author entries");

            var reloaded = StandOverwriteRecords.load(data.save(new CompoundTag(), scene.level.registryAccess()),
                    scene.level.registryAccess());
            helper.assertValueEqual(reloaded.userCount(victim.getUUID()), 2, "Saved target index");
            helper.assertValueEqual(reloaded.forAuthor(author.getUUID()).stream().map(StandOverwriteRecords.Stored::row).toList(),
                    List.of(pin), "Reloaded original author index");
            helper.assertValueEqual(reloaded.forAuthor(other.getUUID()).stream().map(StandOverwriteRecords.Stored::row).toList(),
                    List.of(replacement), "Reloaded replacement author index");
            helper.assertTrue(reloaded.ticking(false).contains(reloaded.find(pin.id()))
                    && !reloaded.ticking(false).contains(reloaded.find(replacement.id()))
                    && reloaded.ticking(true).contains(reloaded.find(replacement.id())),
                    "The reload must schedule Resolve pins and only visit unbound permanent seals for auto-end");
            helper.assertTrue(StandOverwrites.restore(other, replacement.id()) && StandOverwrites.authored(other).isEmpty(),
                    "Restore must release the second author's slot");
        } finally {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(oldTarget);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(oldAuthor);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o59FullSealPersistsWriterTargetAndDeadline(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            var victim = scene.mob(2);
            var other = scene.mob(4);
            var type = ModStands.THE_WORLD.get();
            var power = scene.give(victim, type);
            var otherPower = scene.give(other, type);
            var target = StandOverwrites.target(victim, type.getId());
            var rightEye = TwohCorpseLimits.forParts(Operation.SEAL_ALL.id(), Set.of(TwohCorpseLimits.part("right_eye")));
            helper.assertTrue(StandOverwrites.apply(author, target, Operation.SEAL_ALL, 0, 0, 900,
                    Optional.empty(), rightEye), "Could not write timed seal_all");
            var row = onlyRow(helper, victim, Operation.SEAL_ALL);
            var ledger = StandOverwriteRecords.get(scene.level.getServer());
            var saved = ledger.save(new CompoundTag(), scene.level.registryAccess());
            var decoded = StandOverwriteRecords.load(saved, scene.level.registryAccess()).find(row.id());
            helper.assertTrue(decoded != null && decoded.row().equals(row)
                            && row.author().equals(author.getUUID()) && row.key().equals(target.key())
                            && row.expires() == row.created() + 1200,
                    "Saved seal_all lost its author, target Stand identity, or expiry");
            ledger.put(decoded);
            var skill = power.getAbility("time_stop");
            helper.assertTrue(StandOverwrites.sealedBy(victim, power, skill) && StandNegation.sealed(victim, skill)
                            && !StandOverwrites.sealedBy(other, otherPower, otherPower.getAbility("time_stop"))
                            && !StandOverwrites.sealedBy(victim, otherPower, otherPower.getAbility("time_stop")),
                    "The reloaded full seal did not match exactly the holder and Stand");
            var replacement = scene.give(victim, ModStands.STAR_PLATINUM.get());
            helper.assertTrue(!StandOverwrites.sealedBy(victim, replacement, replacement.getAbility("time_stop")),
                    "The original Stand's seal followed a different Stand ID");
            scene.give(victim, type);

            // Exercise the exact persisted expiry boundary without changing the shared level clock.
            var write = decoded.write();
            long now = scene.level.getServer().overworld().getGameTime();
            var expired = new StandOverwrites.Row(row.id(), row.author(), row.authorName(), row.key(), row.operation(),
                    row.dimension(), row.position(), row.targetName(), row.created(), row.paidSouls(), now, row.realmBinding());
            ledger.put(new StandOverwriteRecords.Stored(new StandOverwriteRecords.Write(expired, write.slot(),
                    write.previousLevel(), write.writtenLevel(), write.stand(), write.progression()), Optional.empty()));
            helper.assertTrue(!StandOverwrites.sealedBy(victim, power, power.getAbility("time_stop"))
                            && !StandNegation.sealed(victim, power.getAbility("time_stop")),
                    "The full seal still refused an ability at its expiry tick");
            StandOverwrites.refresh(scene.level.getServer());
            helper.assertTrue(ledger.find(row.id()) == null, "Expired seal_all remained in the authoritative ledger");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o78MatchesExactZeroingAndRestoresOnlySelf(GameTestHelper helper) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            ServerPlayer user = scene.player(2);
            LivingEntity other = scene.mob(4);
            StandPower power = scene.give(user, ModStands.THE_WORLD.get());
            var self = StandOverwrites.target(user, standId);
            scene.give(other, ModStands.THE_WORLD.get());
            var bystander = StandOverwrites.target(other, standId);
            var seal = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("seal_ability"));
            var ban = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("will_forbid"));
            helper.assertTrue(seal != null && ban != null, "The single-skill seal and Stand ban fixtures are missing");

            helper.assertTrue(LivingOverwriteHandlers.apply(user, user, seal, standId.withSuffix("/ts_punch").toString(),
                    0, null, 600), "Could not record a different single-skill seal");
            helper.assertTrue(!StandOverwrites.isZeroingSealed(user), "A different ability name sealed the exact zeroing");
            clearLiving(helper, user);
            helper.assertTrue(LivingOverwriteHandlers.apply(user, user, seal, standId.withSuffix("/time_stop").toString(),
                    0, null, 600), "Could not record the exact single-skill seal");
            helper.assertTrue(StandOverwrites.isZeroingSealed(user) && refused(power, "time_stop"),
                    "The exact living skill seal did not reach the native and auto-zeroing checks");
            clearLiving(helper, user);
            helper.assertTrue(LivingOverwriteHandlers.apply(user, user, ban, "stand", 0, null, 1200),
                    "Could not record the Stand ban");
            helper.assertTrue(StandOverwrites.isZeroingSealed(user) && refused(power, "time_stop"),
                    "The Stand ban did not block registered zeroing");
            clearLiving(helper, user);

            var peak = full(Operation.STAND_AWAKENING);
            power.setResolveLevel(4);
            helper.assertTrue(StandOverwrites.apply(author, self, Operation.STAND_AWAKENING, 2, 0, 4800, Optional.empty(), peak)
                    && StandOverwrites.apply(author, bystander, Operation.STAND_AWAKENING, 1, 0, 2400, Optional.empty(), peak),
                    "Could not write the self and bystander awakening records");
            helper.assertTrue(StandOverwrites.apply(author, self, Operation.SEAL_ALL, 0, 0, 900, Optional.empty(),
                    full(Operation.SEAL_ALL)) && StandOverwrites.isZeroingSealed(user),
                    "The exact zeroing escaped seal all");
            helper.assertTrue(StandOverwrites.restoreSelfRecords(user).isEmpty(),
                    "Somebody with no more of the Corpse than the writer undid his records");
            TwohMockPlayer.holdParts(user, 1);
            var justSelf = StandOverwrites.restoreSelfRecords(user);
            helper.assertTrue(justSelf.equals(java.util.Map.of(author.getUUID(), 1)) && power.getResolveLevel() == 4
                    && onlyRow(helper, user, Operation.SEAL_ALL) != null && StandOverwrites.isZeroingSealed(user)
                    && onlyRow(helper, other, Operation.STAND_AWAKENING) != null,
                    "Self restore did not end exactly one awakening while keeping the sealed and bystander records");

            helper.assertTrue(StandOverwrites.restore(author, onlyRow(helper, user, Operation.SEAL_ALL).id())
                    && !StandOverwrites.isZeroingSealed(user), "The restored seal still blocked zeroing");
            helper.assertTrue(StandOverwrites.apply(author, self, Operation.STAND_ERASE, 0, 0, 9600, Optional.empty(),
                    full(Operation.STAND_ERASE)) && !power.hasPower() && StandOverwrites.isZeroingSealed(user),
                    "An erased Stand with an exact registered ability ceased to report zeroing blocked");
            helper.assertTrue(StandOverwrites.restoreSelfRecords(user).isEmpty()
                    && onlyRow(helper, user, Operation.STAND_ERASE) != null,
                    "The self-only path restored the erased Stand");
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o57ZeroingClearsOnlyOwnOrInRegionStandMarks(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author();
            ServerPlayer self = scene.player(2);
            StandEntity hitter = scene.summon(StandSlots.basePower(author));
            StandEntity selfStand = scene.summon(scene.give(self, ModStands.THE_WORLD.get()));
            LivingEntity inside = scene.mob(4);
            LivingEntity outside = scene.mob(8);
            StandEntity insideStand = scene.summon(scene.give(inside, ModStands.THE_WORLD.get()));
            StandEntity outsideStand = scene.summon(scene.give(outside, ModStands.THE_WORLD.get()));
            var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, hitter);
            for (StandEntity target : List.of(selfStand, insideStand, outsideStand)) {
                helper.assertTrue(target.hurt(source, 2), "A fixture Stand hit did not land");
            }
            TwohMockPlayer.holdParts(self, 1);
            var counts = StandOverwriteMarks.zeroMarks(new ZeroingEvent(self, scene.level,
                    insideStand.getBoundingBox().inflate(0.1), false));
            helper.assertTrue(counts.equals(java.util.Map.of(author.getUUID(), 2))
                    && StandOverwriteMarks.marks(author).size() == 1
                    && StandOverwriteMarks.marks(author).getFirst().key().userId().equals(outside.getUUID()),
                    "Zeroing touched an out-of-range other Stand or kept its own out-of-range Stand");
            helper.assertTrue(StandOverwrites.restoreSelfRecords(self).isEmpty(), "Self restoration counted an already removed mark");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = C7_BATCH)
    public static void c7ExactSkillSealBlocksZeroingEvent(GameTestHelper helper) {
        checkC7LivingBlocker(helper, "seal_ability", ModStands.THE_WORLD.getId().withSuffix("/time_stop").toString(),
                "C7_EXACT_SKILL_SEAL");
    }

    @GameTest(template = "empty", batch = C7_BATCH)
    public static void c7StandBanBlocksZeroingEvent(GameTestHelper helper) {
        checkC7LivingBlocker(helper, "will_forbid", "stand", "C7_STAND_BAN");
    }

    @GameTest(template = "empty", batch = C7_BATCH)
    public static void c7FullSealBlocksZeroingEvent(GameTestHelper helper) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var scene = new Scene(helper)) {
            var author = scene.author();
            var user = scene.player(2);
            var power = scene.give(user, ModStands.THE_WORLD.get());
            writeC7Awakening(helper, author, user, power);
            helper.assertTrue(StandOverwrites.apply(author, StandOverwrites.target(user, standId), Operation.SEAL_ALL,
                    0, 0, 900, Optional.empty(), full(Operation.SEAL_ALL)), "C7_FULL_SEAL_FIXTURE");
            assertC7CastRefused(helper, power, "C7_FULL_SEAL_CAST_REFUSED");
            assertC7BlockedEvent(helper, scene, author, user, "C7_FULL_SEAL_EVENT_BLOCKED");
            helper.assertTrue(power.getResolveLevel() == 2, "C7_FULL_SEAL_AWAKENING_PINNED");
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = C7_BATCH)
    public static void c7ErasedStandBlocksZeroingEventWithOtherStand(GameTestHelper helper) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var scene = new Scene(helper)) {
            var author = scene.author();
            var user = scene.player(2);
            var power = scene.give(user, ModStands.THE_WORLD.get());
            writeC7Awakening(helper, author, user, power);
            var erasedAbility = power.getMoveset().getAbility("time_stop");
            helper.assertTrue(erasedAbility != null
                            && StandOverwrites.apply(author, StandOverwrites.target(user, standId), Operation.STAND_ERASE,
                                    0, 0, 9600, Optional.empty(), full(Operation.STAND_ERASE)),
                    "C7_STAND_ERASE_FIXTURE");
            helper.assertTrue(!power.hasPower() && StandOverwrites.target(user, standId) == null,
                    "C7_STAND_ERASE_CAST_UNAVAILABLE");
            var erasedRefusal = AbilityRefusals.refusal(erasedAbility, power);

            // Keep the base slot populated so a missing erasure check cannot pass via the no-power fallback.
            var fallback = scene.give(user, ModStands.HIEROPHANT_GREEN.get());
            try {
                helper.assertTrue(fallback.hasPower() && fallback.getMoveset().getAbility("time_stop") == null
                                && StandOverwrites.target(user, standId) == null,
                        "C7_STAND_ERASE_OTHER_STAND_FIXTURE");
                assertC7BlockedEvent(helper, scene, author, user, "C7_STAND_ERASE_EVENT_BLOCKED");
                helper.assertTrue(erasedRefusal != null && !erasedRefusal.isPositive(),
                        "C7_ERASED_NATIVE_ADMISSION_BLOCKED");
                helper.assertTrue(fallback.getPowerType() == ModStands.HIEROPHANT_GREEN.get(),
                        "C7_STAND_ERASE_OTHER_STAND_PRESERVED");
            } finally {
                fallback.setStand(null);
            }
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = C7_BATCH)
    public static void c7ManualZeroingClearsStandMarksOutsideHeaven(GameTestHelper helper) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var scene = new Scene(helper)) {
            var messages = new ArrayList<Component>();
            var author = scene.author(messages::add);
            var user = scene.player(2);
            var inside = scene.mob(4);
            var outside = scene.mob(8);
            var hitter = scene.summon(StandSlots.basePower(author));
            var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, hitter);
            var stand = ModStands.THE_WORLD.get();
            var ownStand = scene.summon(scene.give(user, stand));
            var insideStand = scene.summon(scene.give(inside, stand));
            var outsideStand = scene.summon(scene.give(outside, stand));
            var region = insideStand.getBoundingBox().inflate(0.1);
            helper.assertTrue(!scene.level.dimension().equals(TwohRealm.DIMENSION)
                            && !ownStand.getBoundingBox().intersects(region) && !outsideStand.getBoundingBox().intersects(region),
                    "C7_STAND_MARK_REGION_FIXTURE");
            for (var target : List.of(ownStand, insideStand, outsideStand)) {
                helper.assertTrue(StandOverwriteMarks.record(author, target, source), "C7_STAND_MARK_FIXTURE");
            }
            helper.assertTrue(OverwriteMarks.contact(author, user) && StandOverwriteMarks.marks(author).size() == 3,
                    "C7_STAND_AND_LIVING_MARK_FIXTURE");

            postC7Zeroing(user, region, false);

            helper.assertTrue(!StandOverwriteMarks.isVisible(author, new StandOverwriteMarks.Key(inside.getUUID(), stand.getId())),
                    "C7_REGION_STAND_MARK_CLEARED");
            helper.assertTrue(!StandOverwriteMarks.isVisible(author, new StandOverwriteMarks.Key(user.getUUID(), stand.getId())),
                    "C7_OWN_STAND_MARK_CLEARED");
            helper.assertTrue(StandOverwriteMarks.isVisible(author, new StandOverwriteMarks.Key(outside.getUUID(), stand.getId())),
                    "C7_OUTSIDE_STAND_MARK_PRESERVED");
            helper.assertTrue(!OverwriteMarks.hasMark(author, user), "C7_LIVING_MARK_CLEARED");
            assertC7Notice(helper, messages, "marks_zeroed", "C7_MARK_NOTICE_SUMMED", 3);
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = C7_BATCH)
    public static void c7ManualZeroingRestoresOnlyOwnStandRowsOutsideHeaven(GameTestHelper helper) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var scene = new Scene(helper)) {
            var messages = new ArrayList<Component>();
            var author = scene.author(messages::add);
            var user = scene.player(2);
            var other = scene.mob(4);
            var power = scene.give(user, ModStands.THE_WORLD.get());
            var otherPower = scene.give(other, ModStands.THE_WORLD.get());
            writeC7Awakening(helper, author, user, power);
            writeC7Awakening(helper, author, other, otherPower);
            var own = onlyRow(helper, user, Operation.STAND_AWAKENING);
            var bystander = onlyRow(helper, other, Operation.STAND_AWAKENING);
            helper.assertTrue(!scene.level.dimension().equals(TwohRealm.DIMENSION)
                            && own.realmBinding().isEmpty() && !refused(power, "time_stop"),
                    "C7_UNSEALED_OUTSIDE_HEAVEN_FIXTURE");

            postC7Zeroing(user, other.getBoundingBox().inflate(0.1), true);
            helper.assertTrue(StandOverwrites.records(user).equals(List.of(own)) && power.getResolveLevel() == 2,
                    "C7_AUTO_PRESERVES_OWN_STAND_ROW");

            postC7Zeroing(user, other.getBoundingBox().inflate(0.1), false);
            helper.assertTrue(StandOverwrites.records(user).isEmpty() && power.getResolveLevel() == 4,
                    "C7_MANUAL_RESTORES_OWN_AWAKENING");
            helper.assertTrue(StandOverwrites.records(other).equals(List.of(bystander)) && otherPower.getResolveLevel() == 2,
                    "C7_IN_REGION_BYSTANDER_STAND_ROW_PRESERVED");
            assertC7Notice(helper, messages, "records_zeroed", "C7_STAND_RESTORE_NOTICE", user.getDisplayName(), 1);
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    private static void checkC7LivingBlocker(GameTestHelper helper, String operation, String option, String marker) {
        ResourceLocation standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var scene = new Scene(helper)) {
            var author = scene.author();
            var user = scene.player(2);
            var power = scene.give(user, ModStands.THE_WORLD.get());
            writeC7Awakening(helper, author, user, power);
            var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id(operation));
            try {
                helper.assertTrue(definition != null
                                && LivingOverwriteHandlers.apply(user, user, definition, option, 0, null, 600),
                        marker + "_FIXTURE");
                assertC7CastRefused(helper, power, marker + "_CAST_REFUSED");
                assertC7BlockedEvent(helper, scene, author, user, marker + "_EVENT_BLOCKED");
                helper.assertTrue(power.getResolveLevel() == 2, marker + "_AWAKENING_PINNED");
            } finally {
                clearLiving(helper, user);
            }
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        helper.succeed();
    }

    private static void assertC7CastRefused(GameTestHelper helper, StandPower power, String marker) {
        var ability = java.util.Objects.requireNonNull(power.getAbility("time_stop"));
        var refusal = AbilityRefusals.refusal(ability, power);
        helper.assertTrue(refusal != null && !refusal.isPositive() && ability.checkMainModLogicConditions(power) == refusal,
                marker);
    }

    private static void assertC7BlockedEvent(GameTestHelper helper, Scene scene, ServerPlayer author, ServerPlayer user,
            String marker) {
        var other = scene.mob(4);
        var otherStand = scene.summon(scene.give(other, ModStands.THE_WORLD.get()));
        var hitter = scene.summon(StandSlots.basePower(author));
        var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, hitter);
        var key = new StandOverwriteMarks.Key(other.getUUID(), ModStands.THE_WORLD.getId());
        helper.assertTrue(StandOverwriteMarks.record(author, otherStand, source) && StandOverwriteMarks.isVisible(author, key)
                        && OverwriteMarks.contact(author, user), marker + "_MARK_FIXTURE");
        var standRows = StandOverwrites.records(user);
        var livingRows = OverwriteStates.records(user);
        postC7Zeroing(user, otherStand.getBoundingBox().inflate(0.1), false);
        helper.assertTrue(OverwriteMarks.hasMark(author, user) && StandOverwriteMarks.isVisible(author, key)
                        && StandOverwrites.records(user).equals(standRows) && OverwriteStates.records(user).equals(livingRows),
                marker);
    }

    private static void writeC7Awakening(GameTestHelper helper, ServerPlayer author, LivingEntity user, StandPower power) {
        power.setResolveLevel(4);
        helper.assertTrue(StandOverwrites.apply(author, StandOverwrites.target(user, ModStands.THE_WORLD.getId()),
                        Operation.STAND_AWAKENING, 2, 0, 4800, Optional.empty(), full(Operation.STAND_AWAKENING))
                        && power.getResolveLevel() == 2, "C7_AWAKENING_FIXTURE");
    }

    private static void postC7Zeroing(ServerPlayer user, AABB region, boolean automatic) {
        C7_ZEROERS.add(user.getUUID());
        TwohMockPlayer.holdParts(user, 1);
        try {
            ZeroingEvent.post(user, user.serverLevel(), region, automatic);
        } finally {
            C7_ZEROERS.remove(user.getUUID());
        }
    }

    private static void assertC7Notice(GameTestHelper helper, List<Component> messages, String notice, String marker,
            Object... expected) {
        var matching = messages.stream().map(Component::getContents).filter(TranslatableContents.class::isInstance)
                .map(TranslatableContents.class::cast).filter(contents -> contents.getKey().equals("message.rotp_twoh." + notice))
                .toList();
        helper.assertTrue(matching.size() == 1 && java.util.Arrays.equals(matching.getFirst().getArgs(), expected), marker);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void sealAllRefusesNonInterruptingHotbarVariant(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author();
            var victim = scene.player(2);
            var stand = pauseFixture();
            var power = scene.give(victim, stand);
            var pause = java.util.Objects.requireNonNull(power.getAbility("time_system_pause"));
            helper.assertTrue(!pause.endsOtherHoldOnPress()
                            && AbilityRefusals.refusal(pause, power) == null
                            && pause.checkMainModLogicConditions(power).isPositive(),
                    "SEAL_ALL_PAUSE_BASELINE_ACCEPTED");

            var target = StandOverwrites.target(victim, stand.getId());
            helper.assertTrue(target != null && StandOverwrites.apply(author, target, Operation.SEAL_ALL,
                            0, 0, 900, Optional.empty(), full(Operation.SEAL_ALL)),
                    "SEAL_ALL_PAUSE_PERSISTED");
            helper.assertTrue(StandOverwrites.sealedBy(victim, power, pause), "SEAL_ALL_PAUSE_MATCHES_HOTBAR");
            var refusal = AbilityRefusals.refusal(pause, power);
            helper.assertTrue(refusal != null && !refusal.isPositive()
                            && pause.checkMainModLogicConditions(power) == refusal,
                    "SEAL_ALL_NON_INTERRUPTING_HOTBAR_NATIVE_REFUSAL");

            for (String basic : List.of("punch", "barrage", "heavy_punch", "guard")) {
                helper.assertTrue(!refused(power, basic), "SEAL_ALL_PAUSE_KEEPS_BASIC_BIND: " + basic);
            }

            var row = onlyRow(helper, victim, Operation.SEAL_ALL);
            helper.assertTrue(StandOverwrites.restore(author, row.id())
                            && AbilityRefusals.refusal(pause, power) == null
                            && pause.checkMainModLogicConditions(power).isPositive(),
                    "SEAL_ALL_PAUSE_AVAILABLE_AFTER_RESTORE");
        }
        helper.succeed();
    }

    private static StandType pauseFixture() {
        if (ModList.get().isLoaded("rotp_mih")) {
            return java.util.Objects.requireNonNull(StandType.fromId(ResourceLocation.parse("rotp_mih:made_in_heaven")));
        }
        // Match Made in Heaven's Shift-click variation without requiring an addon jar for the regular suite.
        var pause = new AbilityType<Ability>(TheWorldOverHeavenAddon.id("test_non_interrupting_pause"),
                (type, id) -> new Ability(type, id) {
                    @Override
                    public boolean endsOtherHoldOnPress() {
                        return false;
                    }
                });
        var moveset = new MovesetBuilder()
                .addAbility("punch", ModStandAbilities.PUNCH)
                .addAbility("barrage", ModStandAbilities.BARRAGE)
                .addAbility("heavy_punch", ModStandAbilities.HEAVY_PUNCH)
                .addAbility("guard", ModStandAbilities.GUARD)
                .addAbility("time_system", ModStandAbilities.PUNCH)
                .addAbility("time_system_pause", pause)
                .makeControlScheme("test_hotbar")
                    .bind("punch", InputMethod.CLICK, InputKey.LMB)
                    .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                    .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                    .bind("guard", InputMethod.HOLD, InputKey.RMB)
                    .makeHotbar(0, ModStands.USE_SPECIAL, ModStands.SWITCH_SPECIAL)
                    .addToHotbar("time_system", 0, InputMethod.HOLD)
                    .addHotbarSlotVariation("time_system_pause", "time_system", InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .finalizeControlScheme();
        return new StandType(null, moveset, TheWorldOverHeavenAddon.id("test_non_interrupting_stand"));
    }

    private static boolean refused(StandPower power, String ability) {
        return AbilityRefusals.refusal(java.util.Objects.requireNonNull(power.getAbility(ability)), power) != null;
    }

    private static boolean vetoExtract(StandPowerTransitions.TransitionQuery query) {
        return vetoExtractFor != null && query.target() != null && vetoExtractFor.equals(query.target().getUUID())
                && query.context().source().equals(Operation.STAND_ERASE.id());
    }

    private static boolean vetoInsert(StandPowerTransitions.MutationQuery query) {
        return vetoInsertFor != null && query.target() != null && vetoInsertFor.equals(query.target().getUUID())
                && query.context().source().equals(TheWorldOverHeavenAddon.id("restore_truth"));
    }

    private static Limits full(Operation op) {
        return TwohCorpseLimits.forParts(op.id(), CorpsePower.allPartIds());
    }

    private static StandOverwrites.Row onlyRow(GameTestHelper helper, LivingEntity user, Operation operation) {
        var rows = StandOverwrites.records(user).stream().filter(row -> row.operation() == operation).toList();
        helper.assertTrue(rows.size() == 1, "Expected one record for " + operation + ", got " + rows.size());
        return rows.getFirst();
    }

    private static void clearLiving(GameTestHelper helper, LivingEntity user) {
        for (var record : OverwriteStates.records(user)) {
            helper.assertTrue(OverwriteStates.restore(user, record.id()), "Could not clear " + record.operation());
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final List<ServerPlayer> players = new ArrayList<>();
        private final List<EmbeddedChannel> channels = new ArrayList<>();
        private final List<LivingEntity> mobs = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
        }

        ServerPlayer author() {
            return author(message -> {});
        }

        ServerPlayer author(Consumer<Component> actionBar) {
            var player = player(0, actionBar);
            give(player, TheWorldOverHeavenAddon.TWOH.get());
            return player;
        }

        ServerPlayer player(int x) {
            return player(x, message -> {});
        }

        private ServerPlayer player(int x, Consumer<Component> actionBar) {
            var id = UUID.randomUUID();
            var profile = new GameProfile(id, "OwWave" + id.toString().substring(0, 8));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation()) {
                @Override
                public void displayClientMessage(Component message, boolean overlay) {
                    if (overlay) {
                        actionBar.accept(message);
                    }
                    super.displayClientMessage(message, overlay);
                }
            };
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channels.add(new EmbeddedChannel(connection));
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            TwohTestIsolation.of(helper).guard(player);
            players.add(player);
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(helper.absolutePos(new BlockPos(x, 1, 0)).getCenter());
            return player;
        }

        LivingEntity mob(int x) {
            var pig = java.util.Objects.requireNonNull(EntityType.PIG.create(level));
            pig.setPos(helper.absolutePos(new BlockPos(x, 1, 0)).getCenter());
            helper.assertTrue(level.addFreshEntity(pig), "Could not add a fixture mob");
            mobs.add(pig);
            return pig;
        }

        StandPower give(LivingEntity user, StandType type) {
            var power = PowerClass.STAND.attachGet(user);
            power.setStand(type);
            helper.assertTrue(power.getPowerType() == type, "Could not give fixture Stand " + type.getId());
            return power;
        }

        StandEntity summon(StandPower power) {
            helper.assertTrue(power.getPowerType().summon(power.getUser(), power), "Could not summon a fixture Stand");
            return java.util.Objects.requireNonNull(power.getSummonedStandEntity());
        }

        @Override
        public void close() {
            try {
                for (ServerPlayer player : players) {
                    for (var row : StandOverwrites.authored(player)) {
                        StandOverwrites.restore(player, row.id());
                    }
                    StandOverwriteMarks.clear(player);
                    OverwriteMarks.clear(player);
                }
                for (LivingEntity mob : mobs) {
                    StandSlots.unsummonAll(mob);
                    mob.discard();
                }
                for (ServerPlayer player : players) {
                    StandSlots.unsummonAll(player);
                    StandPower power = StandSlots.basePower(player);
                    if (power != null) {
                        power.setStand(null);
                    }
                    player.connection.disconnect(Component.literal("TWOH Stand overwrite test complete"));
                }
            } finally {
                for (EmbeddedChannel channel : channels) {
                    channel.finishAndReleaseAll();
                }
            }
        }
    }
}
