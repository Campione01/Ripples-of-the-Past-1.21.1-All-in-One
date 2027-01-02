package rotp.addons.heavensdoor;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.heavensdoor.entity.HeavensDoorStandEntity;
import rotp.addons.heavensdoor.network.BookCommand;
import rotp.addons.heavensdoor.state.BookCommandLeaseService;
import rotp.addons.heavensdoor.state.BookCommandSessionService;
import rotp.addons.heavensdoor.state.BookCommandState;
import rotp.addons.heavensdoor.state.PageOwnerSavedData;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;

@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavensDoorLeaseEpochGameTests {
    private HeavensDoorLeaseEpochGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void unloadedBehaviorCannotReturnAfterWriterRespawns(GameTestHelper helper) {
        unloadedBehaviorAfterDeath(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void unloadedBehaviorIsRevokedBeforeWriterRespawns(GameTestHelper helper) {
        unloadedBehaviorAfterDeath(helper, true);
    }

    private static void unloadedBehaviorAfterDeath(GameTestHelper helper, boolean reloadFirst) {
        ServerPlayer original = HeavensDoorOwnerRulesGameTests.owner(helper, reloadFirst ? "HdLeaseBefore" : "HdLeaseAfter");
        ServerPlayer other = HeavensDoorOwnerRulesGameTests.owner(helper, "HdLeaseOther");
        ServerPlayer respawned = null;
        Cow subject = helper.spawn(EntityType.COW, 3, 2, 2);
        Cow foreign = helper.spawnWithNoFreeWill(EntityType.COW, 4, 2, 2);
        try {
            subject.setNoAi(true);
            int baseGoals = subject.goalSelector.getAvailableGoals().size();
            helper.assertTrue(BookCommandLeaseService.toggleBehavior(subject, original)
                            && BookCommandLeaseService.toggleBehavior(foreign, other), "Behavior fixture did not acquire both leases");
            long lifeEpoch = HeavensDoorAddon.bookCommandState(subject).behaviorIssuerEpoch();
            CompoundTag saved = saveAndUnload(helper, subject);
            original.hurt(original.damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(!original.isAlive(), "Writer did not actually die");
            PageOwnerSavedData ledger = PageOwnerSavedData.get(helper.getLevel().getServer());
            PageOwnerSavedData restoredLedger = PageOwnerSavedData.load(ledger.save(new CompoundTag(), helper.getLevel().registryAccess()),
                    helper.getLevel().registryAccess());
            helper.assertTrue(!restoredLedger.matches(original.getUUID(), 0L), "Confirmed death did not survive saved-ledger round trip");
            if (reloadFirst) {
                helper.getLevel().getServer().getPlayerList().remove(original);
                helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayer(original.getUUID()) == null,
                        "Fixture did not remove the dead writer through the native logout path before mob reload");
                subject = reload(helper, saved);
                BookCommandLeaseService.tickSubject(subject);
                helper.assertTrue(!HeavensDoorAddon.bookCommandState(subject).behaviorActive(),
                        "An unloaded behavior record remained eligible while its dead writer was absent");
            }
            respawned = helper.getLevel().getServer().getPlayerList().respawn(original, false, Entity.RemovalReason.KILLED);
            helper.assertTrue(respawned.isAlive() && respawned.getUUID().equals(original.getUUID())
                            && respawned.getPersistentData().getLong("rotp_hd.BookCommandLeaseEpoch") == lifeEpoch,
                    "Fixture did not reproduce the old persistent-player lifecycle epoch collision");
            if (!reloadFirst) {
                subject = reload(helper, saved);
            }
            // A new legitimate cast reactivates this UUID's world ledger, but not its old generation.
            ledger.begin(respawned.getUUID());
            BookCommandLeaseService.tickSubject(subject);
            BookCommandLeaseService.tickSubject(foreign);
            helper.assertTrue(!HeavensDoorAddon.bookCommandState(subject).behaviorActive(),
                    "An unloaded mob regained the dead writer's actual behavior after same-UUID respawn");
            helper.assertTrue(subject.goalSelector.getAvailableGoals().size() == baseGoals,
                    "The reloaded mob still has the dead writer's behavior goals");
            helper.assertTrue(HeavensDoorAddon.bookCommandState(foreign).behaviorActive(), "Writer death erased another caster's behavior");
            helper.assertTrue(BookCommandLeaseService.toggleBehavior(subject, respawned)
                            && HeavensDoorAddon.bookCommandState(subject).behaviorActive(), "A genuinely new post-respawn command was refused");
            helper.succeed();
        }
        finally {
            subject.discard();
            foreign.discard();
            HeavensDoorOwnerRulesGameTests.close(respawned != null ? respawned : original);
            HeavensDoorOwnerRulesGameTests.close(other);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void unloadedBehaviorSurvivesLowHealthAndATotem(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdLeaseTotem");
        Cow subject = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
        try {
            helper.assertTrue(BookCommandLeaseService.toggleBehavior(subject, writer), "Behavior fixture failed");
            CompoundTag saved = saveAndUnload(helper, subject);
            for (int tick = 0; tick < 60; tick++) {
                writer.tick();
            }
            writer.setHealth(1.0F);
            BookCommandLeaseService.tickIssuer(writer);
            writer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            writer.hurt(writer.damageSources().generic(), 1000.0F);
            helper.assertTrue(writer.isAlive() && writer.getOffhandItem().isEmpty(), "Totem fixture did not survive a lethal hit");
            subject = reload(helper, saved);
            BookCommandLeaseService.tickSubject(subject);
            helper.assertTrue(HeavensDoorAddon.bookCommandState(subject).behaviorActive(),
                    "Unloaded mob behavior used the restricted 8% epoch or treated a totem as death");
            helper.succeed();
        }
        finally {
            subject.discard();
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void legacyBehaviorCannotBindToANewerWriterLife(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdLeaseLegacy");
        Cow subject = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
        try {
            helper.assertTrue(BookCommandLeaseService.toggleBehavior(subject, writer), "Legacy fixture failed");
            CompoundTag legacy = HeavensDoorAddon.bookCommandState(subject).serializeNBT(subject.registryAccess());
            legacy.putInt("Version", 2);
            legacy.getCompound("Behavior").remove("IssuerDeathEpoch");
            BookCommandLeaseService.onEntityUnload(subject);
            PageOwnerSavedData ledger = PageOwnerSavedData.get(writer.getServer());
            ledger.invalidate(writer.getUUID());
            ledger.begin(writer.getUUID());
            HeavensDoorAddon.bookCommandState(subject).deserializeNBT(subject.registryAccess(), legacy);
            BookCommandLeaseService.tickSubject(subject);
            helper.assertTrue(!HeavensDoorAddon.bookCommandState(subject).behaviorActive(),
                    "Legacy behavior without a death epoch was rebound to a newer writer life");
            helper.succeed();
        }
        finally {
            subject.discard();
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    // 043 GameplayHandler.onLivingHurt :194-227 wrote only the owner and the BOOK effect anew: the forbidden player and the
    // behavior stayed on the being through any blow, and the same command took each back.
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40)
    public static void writtenCommandsOutliveEveryBlowAsIn116(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> writtenCommandsOutliveEveryBlowInArea(helper));
    }

    private static void writtenCommandsOutliveEveryBlowInArea(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdKeepWriter");
        ServerPlayer forbidden = HeavensDoorOwnerRulesGameTests.owner(helper, "HdKeepForbid");
        Cow subject = sturdyCow(helper, 3);
        Cow another = sturdyCow(helper, 4);
        try {
            int baseGoals = subject.goalSelector.getAvailableGoals().size();
            writer.setPos(subject.position().add(-1.5D, 0.0D, 0.0D));
            forbidden.setPos(subject.position().add(0.0D, 0.0D, 1.5D));
            allowDamageAfterJoin(forbidden);
            blow(writer, subject);
            write(helper, writer, subject, BookCommand.CANNOT_ATTACK_SELECTED_PLAYER, forbidden);
            blow(writer, subject);
            write(helper, writer, subject, BookCommand.MOB_BEHAVIOR_TOGGLE, null);
            assertBothHold(helper, subject, baseGoals, "a blow on the same being");

            blow(writer, another);
            assertBothHold(helper, subject, baseGoals, "a blow on another being");
            float health = forbidden.getHealth();
            helper.assertTrue(!forbidden.hurt(subject.damageSources().mobAttack(subject), 1.0F) && forbidden.getHealth() == health,
                    "A being that cannot attack the chosen player hurt them after its writer's next blow");
            helper.assertTrue(forbidden.hurt(another.damageSources().mobAttack(another), 1.0F),
                    "fixture: the chosen player takes no damage from a being without the command");

            blow(forbidden, subject);
            helper.assertTrue(HeavensDoorAddon.bookState(subject).isOwnedBy(forbidden.getUUID()),
                    "fixture: the other writer's blow took no book");
            assertBothHold(helper, subject, baseGoals, "another writer's blow");

            CompoundTag saved = saveAndUnload(helper, subject);
            blow(writer, another);
            subject = reload(helper, saved);
            baseGoals = baseGoalsOf(subject);
            assertBothHold(helper, subject, baseGoals, "a blow while the being was unloaded");

            blow(writer, subject);
            blow(writer, another);
            blow(writer, subject);
            write(helper, writer, subject, BookCommand.MOB_BEHAVIOR_TOGGLE, null);
            helper.assertTrue(!HeavensDoorAddon.bookCommandState(subject).behaviorActive()
                            && subject.goalSelector.getAvailableGoals().size() == baseGoals,
                    "The behavior command given again did not turn the being back after blows and a reload");
            blow(writer, subject);
            write(helper, writer, subject, BookCommand.CANNOT_ATTACK_SELECTED_PLAYER, forbidden);
            helper.assertTrue(!HeavensDoorAddon.bookCommandState(subject).combatActive(),
                    "The same player chosen again did not end Can't attack after blows and a reload");
            helper.succeed();
        }
        finally {
            subject.discard();
            another.discard();
            HeavensDoorOwnerRulesGameTests.close(writer);
            HeavensDoorOwnerRulesGameTests.close(forbidden);
        }
    }

    // A writer's logout ends their commands also on a being that was unloaded then: the next writer's are new ones, no
    // taking back of what no longer holds.
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40)
    public static void commandsOfAWriterWhoLeftDoNotSwallowTheNextWriters(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> commandsOfAWriterWhoLeftInArea(helper));
    }

    private static void commandsOfAWriterWhoLeftInArea(GameTestHelper helper) {
        ServerPlayer gone = HeavensDoorOwnerRulesGameTests.owner(helper, "HdGoneWriter");
        ServerPlayer next = HeavensDoorOwnerRulesGameTests.owner(helper, "HdNextWriter");
        Cow subject = sturdyCow(helper, 3);
        try {
            gone.setPos(subject.position().add(-1.5D, 0.0D, 0.0D));
            next.setPos(subject.position().add(0.0D, 0.0D, 1.5D));
            blow(gone, subject);
            write(helper, gone, subject, BookCommand.CANNOT_ATTACK_SELECTED_PLAYER, next);
            blow(gone, subject);
            write(helper, gone, subject, BookCommand.MOB_BEHAVIOR_TOGGLE, null);
            CompoundTag saved = saveAndUnload(helper, subject);
            HeavensDoorOwnerRulesGameTests.close(gone);
            helper.getLevel().getServer().getPlayerList().remove(gone);
            subject = reload(helper, saved);
            BookCommandLeaseService.tickSubject(subject);

            blow(next, subject);
            write(helper, next, subject, BookCommand.CANNOT_ATTACK_SELECTED_PLAYER, next);
            blow(next, subject);
            write(helper, next, subject, BookCommand.MOB_BEHAVIOR_TOGGLE, null);
            BookCommandState state = HeavensDoorAddon.bookCommandState(subject);
            helper.assertTrue(state.combatActive() && next.getUUID().equals(state.combatIssuerUuid())
                            && state.behaviorActive() && next.getUUID().equals(state.behaviorIssuerUuid()),
                    "The next writer's commands only took back those of a writer who had left");
            helper.succeed();
        }
        finally {
            subject.discard();
            HeavensDoorOwnerRulesGameTests.close(next);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void puttingBackBeforeTheFirstCommandEndsBothLeases(GameTestHelper helper) {
        putBackWithoutCommands(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void puttingBackToAnEmptyRecordEndsBothLeases(GameTestHelper helper) {
        putBackWithoutCommands(helper, true);
    }

    private static void putBackWithoutCommands(GameTestHelper helper, boolean hadRecord) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, hadRecord ? "HdBackEmpty" : "HdBackNew");
        Cow subject = sturdyCow(helper, 3);
        try {
            int goals = subject.goalSelector.getAvailableGoals().size();
            if (hadRecord) {
                helper.assertTrue(BookCommandLeaseService.toggleBehavior(subject, writer)
                                && BookCommandLeaseService.toggleBehavior(subject, writer),
                        "Fixture could not take back the first command");
            }
            helper.assertTrue(subject.hasData(HeavensDoorAddon.BOOK_COMMAND_STATE) == hadRecord,
                    "Unexpected command attachment before capture");
            EntityStateRestore.Snapshot before = EntityStateRestore.capture(subject);
            helper.assertTrue(BookCommandLeaseService.toggleCombat(subject, writer, writer)
                            && BookCommandLeaseService.toggleBehavior(subject, writer), "Could not write both commands");
            assertBothHold(helper, subject, goals, "writing both commands");
            allowDamageAfterJoin(writer);
            helper.assertTrue(!writer.hurt(subject.damageSources().mobAttack(subject), 1.0F),
                    "The attack was not barred before the rewind");

            EntityStateRestore.restore(subject, before, ProofItems.STAY);
            BookCommandLeaseService.tickSubject(subject);
            helper.assertTrue(subject.hasData(HeavensDoorAddon.BOOK_COMMAND_STATE) == hadRecord
                            && (!hadRecord || !HeavensDoorAddon.bookCommandState(subject).active()),
                    "The command record did not go back");
            boolean hit = writer.hurt(subject.damageSources().mobAttack(subject), 1.0F);
            int remaining = subject.goalSelector.getAvailableGoals().size() - goals;
            helper.assertTrue(hit && remaining == 0,
                    "Commands outlived their record: attack landed=" + hit + ", extra goals=" + remaining);
            helper.succeed();
        }
        finally {
            subject.discard();
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void puttingBackAWriterLeavesTheirEarlierCommandOnAnotherBody(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdBackAuthor");
        ServerPlayer other = HeavensDoorOwnerRulesGameTests.owner(helper, "HdBackOther");
        Cow subject = sturdyCow(helper, 3);
        try {
            int goals = subject.goalSelector.getAvailableGoals().size();
            helper.assertTrue(BookCommandLeaseService.toggleBehavior(subject, writer), "Could not change behavior");
            EntityStateRestore.Snapshot changed = EntityStateRestore.capture(subject);
            EntityStateRestore.Snapshot free = EntityStateRestore.capture(writer);
            HeavensDoorStandEntity stand = HeavensDoorAddon.controller(other);
            helper.assertTrue(BookCommandLeaseService.toggleCombat(writer, other, other)
                            && BookCommandLeaseService.toggleCombat(subject, other, writer)
                            && BookCommandLeaseService.protectsForbiddenStand(stand, writer, writer)
                            && BookCommandLeaseService.protectsForbiddenStand(stand, subject, subject),
                    "The two bans did not protect the chosen player's Stand");

            EntityStateRestore.restore(writer, free, ProofItems.STAY);
            helper.assertTrue(!writer.hasData(HeavensDoorAddon.BOOK_COMMAND_STATE)
                            && !BookCommandLeaseService.protectsForbiddenStand(stand, writer, writer)
                            && BookCommandLeaseService.protectsForbiddenStand(stand, subject, subject),
                    "Putting back the writer must lift only the ban on the writer");
            EntityStateRestore.restore(subject, changed, ProofItems.STAY);
            BookCommandLeaseService.tickSubject(subject);
            helper.assertTrue(!BookCommandLeaseService.protectsForbiddenStand(stand, subject, subject)
                            && HeavensDoorAddon.bookCommandState(subject).behaviorActive()
                            && subject.goalSelector.getAvailableGoals().size() == goals + 1,
                    "The earlier behavior alone should hold after putting back the mob");
            helper.succeed();
        }
        finally {
            subject.discard();
            HeavensDoorOwnerRulesGameTests.close(other);
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void puttingBackRestoresTheFormerBanAndTheBehaviorTakenBack(GameTestHelper helper) {
        ServerPlayer writer = HeavensDoorOwnerRulesGameTests.owner(helper, "HdBackFirst");
        ServerPlayer later = HeavensDoorOwnerRulesGameTests.owner(helper, "HdBackLater");
        Cow subject = sturdyCow(helper, 3);
        try {
            int goals = subject.goalSelector.getAvailableGoals().size();
            helper.assertTrue(BookCommandLeaseService.toggleCombat(subject, writer, writer)
                            && BookCommandLeaseService.toggleBehavior(subject, writer), "Could not write both commands");
            EntityStateRestore.Snapshot both = EntityStateRestore.capture(subject);
            helper.assertTrue(BookCommandLeaseService.toggleCombat(subject, later, writer)
                            && BookCommandLeaseService.toggleBehavior(subject, writer)
                            && subject.goalSelector.getAvailableGoals().size() == goals,
                    "Could not change the chosen player and take back the behavior");
            allowDamageAfterJoin(writer);
            allowDamageAfterJoin(later);
            EntityStateRestore.restore(subject, both, ProofItems.STAY);
            assertBothHold(helper, subject, goals, "putting back the mob");
            helper.assertTrue(!writer.hurt(subject.damageSources().mobAttack(subject), 1.0F)
                            && later.hurt(subject.damageSources().mobAttack(subject), 1.0F),
                    "The ban did not go back to the player chosen at capture");
            helper.succeed();
        }
        finally {
            subject.discard();
            HeavensDoorOwnerRulesGameTests.close(later);
            HeavensDoorOwnerRulesGameTests.close(writer);
        }
    }

    private static void allowDamageAfterJoin(ServerPlayer player) {
        for (int tick = 0; tick < 60; tick++) {
            player.tick();
        }
    }

    private static Cow sturdyCow(GameTestHelper helper, int x) {
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, x, 2, 2);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0D);
        cow.setHealth(100.0F);
        return cow;
    }

    // the writer's Stand hits: the book is written by the damage event, as in the game
    private static void blow(ServerPlayer writer, Cow target) {
        HeavensDoorStandEntity stand = HeavensDoorAddon.controller(writer);
        target.hurt(stand.damageSources().mobAttack(stand), 1.0F);
    }

    private static void write(GameTestHelper helper, ServerPlayer writer, Cow target, BookCommand command, ServerPlayer chosen) {
        BookCommandSessionService.IssuedSession page = BookCommandSessionService.issue(writer, target);
        helper.assertTrue(page != null, "fixture: the blow left no book to open");
        int option = chosen == null ? BookCommandSessionService.NO_PLAYER_OPTION
                : page.playerOptions().stream().filter(each -> each.displayName().equals(chosen.getGameProfile().getName()))
                        .findFirst().orElseThrow().optionId();
        helper.assertTrue(BookCommandSessionService.consume(writer, page.nonce(), command, option),
                "The page refused " + command);
    }

    private static int baseGoalsOf(Cow subject) {
        return (int) subject.goalSelector.getAvailableGoals().stream()
                .filter(goal -> !goal.getGoal().getClass().getName().contains("LeaseMeleeAttackGoal")).count();
    }

    private static void assertBothHold(GameTestHelper helper, Cow subject, int baseGoals, String after) {
        BookCommandLeaseService.tickSubject(subject);
        BookCommandState state = HeavensDoorAddon.bookCommandState(subject);
        helper.assertTrue(state.combatActive(), "Can't attack was gone after " + after);
        helper.assertTrue(state.behaviorActive() && subject.goalSelector.getAvailableGoals().size() == baseGoals + 1,
                "The changed behavior was gone after " + after);
    }

    private static CompoundTag saveAndUnload(GameTestHelper helper, Cow subject) {
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(subject.save(saved), "Behavior subject could not save");
        subject.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.assertTrue(helper.getLevel().getEntity(subject.getUUID()) == null, "Behavior subject did not unload");
        return saved;
    }

    private static Cow reload(GameTestHelper helper, CompoundTag saved) {
        Entity loaded = EntityType.loadEntityRecursive(saved, helper.getLevel(), entity -> entity);
        helper.assertTrue(loaded instanceof Cow && helper.getLevel().addFreshEntity(loaded), "Behavior subject could not reload");
        return (Cow) loaded;
    }
}
