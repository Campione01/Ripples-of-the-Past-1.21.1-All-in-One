package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Exercises the shipped Revive shortcut, including the real Stand ray and the writer's client packets. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohReviveRegistrationGameTests {
    private static final String BATCH = "twoh_revive_registration";
    private static final BlockPos TARGET = new BlockPos(2, 1, 2);

    private TwohReviveRegistrationGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void reviveShortcutRegistersAndUpdates(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var pig = scene.pig();
            pig.setCustomName(Component.literal("First"));
            pig.setHealth(7);
            TwohSoulEnergy.set(scene.writer, 0);
            scene.strike(pig);
            var first = scene.live(pig);
            helper.assertTrue(first != null && first.health() == 7 && pig.isAlive()
                            && first.name().getString().equals("First") && scene.souls() == 0,
                    "Revive at zero souls did not register the live creature under the Stand crosshair");
            helper.assertTrue(scene.messages.isEmpty(), "What he has just done was announced to him: " + scene.messages);

            pig.setCustomName(Component.literal("Updated"));
            pig.setHealth(9);
            TwohSoulEnergy.set(scene.writer, 200);
            scene.strike(pig);
            var latest = scene.live(pig);
            helper.assertTrue(latest != null && latest.health() == 9 && latest.name().getString().equals("Updated")
                            && pig.getHealth() == 9 && scene.souls() == 200,
                    "A second explicit Revive did not replace the snapshot immediately and for free");
            var page = scene.open();
            helper.assertTrue(page.dead().isEmpty(), "A live registration appeared among the fallen");
            scene.registration(page, "Updated", "ALIVE", -1);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void registeredStateSurvivesMarkExpiryAndReload(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var pig = scene.pig();
            pig.setHealth(8);
            scene.strike(pig);
            scene.tick(25);
            pig.setHealth(4);
            scene.touch(pig);
            long duration = CorpsePower.partIds(scene.writer).isEmpty() ? 600 : 1200;
            scene.tick(25 + duration - 1);
            helper.assertTrue(OverwriteMarks.hasMark(scene.writer, pig), "Ordinary mark expired early");
            scene.tick(25 + duration);
            helper.assertTrue(OverwriteMarks.marks(scene.writer).isEmpty(), "Ordinary mark outlived its deadline");
            var snapshot = scene.live(pig);
            helper.assertTrue(snapshot != null && snapshot.health() == 8,
                    "A later touch replaced the registration or its expiry forgot the registered body");
            var loaded = scene.reload().live(scene.author, pig.getUUID());
            helper.assertTrue(loaded != null && loaded.health() == 8 && loaded.category() == ReviveRecords.Category.GENERAL,
                    "Save and reload lost an ordinary creature's live registration");
            scene.die(pig);
            var fallen = scene.reload().deadFor(scene.author);
            helper.assertTrue(fallen.size() == 1 && fallen.getFirst().identity().equals(pig.getUUID())
                            && fallen.getFirst().snapshot().health() == 8,
                    "Death after mark expiry did not save the registered state");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fallenRegistrationRequiresPaymentAndRestoresSnapshot(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var pig = scene.pig();
            pig.setCustomName(Component.literal("Registered"));
            pig.setHealth(8);
            scene.strike(pig);
            pig.setCustomName(Component.literal("At death"));
            pig.setHealth(2);
            scene.die(pig);
            var rows = scene.records.deadFor(scene.author);
            helper.assertTrue(rows.size() == 1 && rows.getFirst().identity().equals(pig.getUUID())
                            && scene.live(pig) == null, "The shortcut did not convert the registration into a death");
            var page = scene.open();
            helper.assertValueEqual(page.dead().size(), 1, "Number of fallen targets on the Truth Page");
            var dead = page.dead().getFirst();
            long price = dead.revivePrice();
            helper.assertTrue(dead.status() == Code.OK && price > 0 && dead.name().getString().equals("Registered"),
                    "The fallen row lost the registered name or its payable quote");
            int registration = scene.registration(page, "Registered", "FALLEN", dead.row());

            TwohSoulEnergy.set(scene.writer, price - 1);
            var refusal = scene.emptyAim();
            helper.assertTrue(refusal.results().getFirst().code() == ResultCode.NO_SOULS && !refusal.affordable()
                            && Double.valueOf(price).equals(refusal.results().getFirst().number()) && scene.messages.isEmpty(),
                    "Insufficient souls must be told once, by the answer with its price: " + scene.messages);
            helper.assertTrue(scene.souls() == price - 1 && scene.records.findDead(scene.author, rows.getFirst().id()) != null
                            && helper.getLevel().getEntity(pig.getUUID()) == null,
                    "The refused revive consumed souls or the fallen record");

            TwohSoulEnergy.set(scene.writer, price + 3);
            scene.updates.clear();
            var paid = scene.emptyAim();
            helper.assertTrue(paid.results().getFirst().code() == ResultCode.SUCCESS && paid.cost() == price
                            && scene.souls() == 3, "Revive did not debit the quoted price exactly once");
            helper.assertTrue(helper.getLevel().getEntity(pig.getUUID()) instanceof LivingEntity returned
                            && ReviveService.isRevived(returned) && returned.getHealth() == 8
                            && returned.getName().getString().equals("Registered")
                            && OverwriteMarks.hasMark(scene.writer, returned),
                    "Revive did not restore the registered body, identity and fresh Truth Mark");
            helper.assertTrue(scene.live(pig) == null && scene.records.deadFor(scene.author).isEmpty()
                            && scene.updates.stream().anyMatch(update -> update.removedDead().contains(dead.row())
                                    && update.removedRegistered().contains(registration)),
                    "The paid revive left a reusable registration or stale page rows");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aimedReviveReportsMissingHeart(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            helper.assertTrue(TwohCorpseLimits.restrictionsEnabled(), "Revive needs the D4C corpse limits for this test");
            var pig = scene.pig();
            pig.setHealth(7);
            scene.strike(pig);
            helper.assertTrue(scene.live(pig) != null, "Could not register the target with the heart");

            TwohCorpsePartIdsGameTests.publishHeldParts(scene.writer, Set.of());
            TwohSoulEnergy.set(scene.writer, 200);
            pig.setHealth(4);
            scene.strike(pig);
            helper.assertTrue(scene.charges.size() == 1 && scene.charges.getFirst().phase() == ChargePhase.END
                            && scene.charges.getFirst().results().size() == 1 && scene.charges.getFirst().cost() == 0,
                    "Expected one free refusal for the aimed registration");
            var result = scene.charges.getFirst().results().getFirst();
            scene.missingHeart(scene.charges.getFirst());
            helper.assertTrue(result.target().entityId() == pig.getId() && scene.souls() == 200
                            && scene.live(pig) != null && scene.live(pig).health() == 7,
                    "The refusal lost its target, spent souls or changed the registration");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void quickReviveReportsMissingHeartForRegisteredDeath(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            helper.assertTrue(TwohCorpseLimits.restrictionsEnabled(), "Revive needs the D4C corpse limits for this test");
            var identity = scene.registeredDeath();
            TwohCorpsePartIdsGameTests.publishHeldParts(scene.writer, Set.of());
            TwohSoulEnergy.set(scene.writer, 200);
            scene.missingHeart(scene.emptyAim());
            helper.assertTrue(!scene.messages.contains("message.rotp_twoh.overwrite.no_dead_record")
                            && scene.souls() == 200 && scene.records.hasDeadForIdentity(identity)
                            && helper.getLevel().getEntity(identity) == null,
                    "Quick Revive lost, spent or restored the blocked registration");
            helper.assertValueEqual(scene.open().dead().getFirst().status(), Code.CORPSE_PART_REQUIRED,
                    "The fallen row and the quick refusal must agree about the missing part");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void disabledReviveRefusesLiveRegistration(GameTestHelper helper) {
        var disabled = TwohConfig.value(TwohConfig.DISABLED_OPERATIONS);
        try (var scene = new Scene(helper)) {
            var pig = scene.pig();
            TwohSoulEnergy.set(scene.writer, 200);
            TwohConfig.DISABLED_OPERATIONS.set(List.of(TheWorldOverHeavenAddon.id("revive").toString()));
            scene.strike(pig);
            helper.assertTrue(scene.live(pig) == null && scene.souls() == 200 && pig.isAlive()
                            && scene.charges.size() == 1 && scene.charges.getFirst().cost() == 0
                            && scene.charges.getFirst().results().size() == 1
                            && scene.charges.getFirst().results().getFirst().code() == ResultCode.DISABLED,
                    "Disabled Revive did not explicitly refuse the aimed living target without charging");
        } finally {
            TwohConfig.DISABLED_OPERATIONS.set(disabled);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void emptyAimRevivesLatestRegisteredDeath(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var earlier = scene.registeredDeath();
            var latest = scene.registeredDeath();
            var other = scene.pig();
            scene.touch(other);
            scene.die(other);
            TwohSoulEnergy.set(scene.writer, 500);
            var receipt = scene.emptyAim();
            helper.assertTrue(receipt.results().getFirst().code() == ResultCode.SUCCESS
                            && helper.getLevel().getEntity(latest) instanceof LivingEntity body && body.isAlive()
                            && helper.getLevel().getEntity(other.getUUID()) == null
                            && scene.records.deadFor(scene.author).stream().map(ReviveRecords.DeadRecord::identity)
                                    .toList().equals(List.of(earlier)),
                    "Empty aim chose an ordinary mark or skipped the latest registered death");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fistKillClearsMarkWithoutRegistration(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var pig = scene.pig();
            scene.touch(pig);
            var page = scene.open();
            helper.assertTrue(page.marks().size() == 1 && page.marks().getFirst().entityId() == pig.getId()
                            && scene.marks.stream().flatMap(packet -> packet.marks().stream())
                                    .anyMatch(mark -> mark.entityId() == pig.getId()),
                    "The initial Truth Mark did not reach both client views");
            int row = page.marks().getFirst().row();
            scene.marks.clear();
            scene.updates.clear();
            scene.writer.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(80);
            scene.writer.attack(pig);
            helper.assertTrue(pig.isDeadOrDying(), "The unarmed attack was not lethal");
            helper.assertTrue(scene.live(pig) == null && scene.records.deadFor(scene.author).isEmpty(),
                    "A marked fist kill automatically registered the victim for Revive");
            helper.assertTrue(OverwriteMarks.marks(scene.writer).isEmpty() && !OverwriteMarks.hasPositionHistoryMark(pig)
                            && scene.marks.stream().anyMatch(packet -> packet.removedIds().contains(pig.getId()))
                            && scene.updates.stream().anyMatch(update -> update.removedMarks().contains(row)
                                    && update.dead().isEmpty() && update.registered().isEmpty()),
                    "The lethal hit did not remove the marker and open page row in the same tick");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void followerAndPlayerContactsRequireRegistration(GameTestHelper helper) {
        boolean followers = TwohConfig.reviveFollowers();
        try (var scene = new Scene(helper)) {
            var player = new TwohMockPlayer(helper);
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            helper.getLevel().addNewPlayer(player);
            scene.identities.add(player.getUUID());
            scene.touch(player);
            player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 3.5)));
            UUID pending = scene.registeredDeath();
            // HungryZombie.getTeam() resolves its owner while formatting the display name.
            // A non-vampire loses that bond during the first quote.
            PowerClass.PLAYER_POWER.attachGet(scene.writer).setPowerType(ModPlayerPowers.VAMPIRISM.get());
            var follower = ModEntityTypes.HUNGRY_ZOMBIE.get().create(helper.getLevel());
            follower.setOwner(scene.writer);
            follower.setPos(helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(TARGET)));
            helper.assertTrue(helper.getLevel().addFreshEntity(follower) && follower.getOwner() == scene.writer
                            && ReviveService.ownsFollower(scene.writer, follower),
                    "The creature did not belong to the writer");
            scene.identities.add(follower.getUUID());
            scene.touch(follower);
            helper.assertTrue(scene.live(player) == null && scene.live(follower) == null,
                    "A player or owned follower received a registration from an ordinary mark");

            TwohSoulEnergy.set(scene.writer, 500);
            TwohConfig.REVIVE_FOLLOWERS.set(false);
            scene.strike(follower);
            helper.assertTrue(scene.live(follower) == null && scene.souls() == 500
                            && scene.records.hasDeadForIdentity(pending) && !scene.charges.isEmpty()
                            && scene.charges.getLast().results().getFirst().target().entityId() == follower.getId()
                            && scene.charges.getLast().results().getFirst().code() == ResultCode.DISABLED,
                    "A refused follower registration fell through to a different paid revival");
            TwohConfig.REVIVE_FOLLOWERS.set(true);
            scene.charges.clear();
            scene.strike(follower);
            var registered = scene.live(follower);
            helper.assertTrue(registered != null && registered.category() == ReviveRecords.Category.FOLLOWER
                            && scene.souls() == 500 && scene.records.hasDeadForIdentity(pending),
                    "Expected a free follower registration with the earlier death intact, registration="
                            + (registered == null ? "none" : registered.category()) + ", souls=" + scene.souls()
                            + ", pending=" + scene.records.hasDeadForIdentity(pending) + ", feedback=" + scene.charges);
            scene.die(follower);
            helper.assertTrue(scene.records.deadFor(scene.author).stream().anyMatch(death ->
                            death.identity().equals(follower.getUUID()) && death.category() == ReviveRecords.Category.FOLLOWER),
                    "An explicitly registered follower had no death record");
        } finally {
            TwohConfig.REVIVE_FOLLOWERS.set(followers);
        }
        helper.succeed();
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final TwohMockPlayer writer;
        final UUID author;
        final ReviveRecords records;
        final StandEntity stand;
        final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
        final List<UUID> identities = new ArrayList<>();
        final List<String> messages = new ArrayList<>();
        final List<TouchMarksV2Payload> marks = new ArrayList<>();
        final List<OverwritePagePayload> pages = new ArrayList<>();
        final List<OverwritePageUpdatePayload> updates = new ArrayList<>();
        final List<OverwriteChargeV2Payload> charges = new ArrayList<>();
        final long start;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            helper.setBlock(BlockPos.ZERO, Blocks.STONE);
            helper.setBlock(new BlockPos(1, 0, 0), Blocks.STONE);
            writer = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) {
                    if (chat.content().getContents() instanceof TranslatableContents line) messages.add(line.getKey());
                }
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    if (custom.payload() instanceof TouchMarksV2Payload change) marks.add(change);
                    if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                    if (custom.payload() instanceof OverwritePageUpdatePayload update) updates.add(update);
                    if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
                }
            });
            NetworkRegistry.configureMockConnection(writer.connection.getConnection());
            helper.getLevel().addNewPlayer(writer);
            author = writer.getUUID();
            start = writer.server.overworld().getGameTime();
            records = ReviveRecords.get(writer.server);
            var power = PowerClass.STAND.attachGet(writer);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(writer, power), "Could not summon TWOH");
            stand = power.getSummonedStandEntity();
            stand.setManuallyControlled(true);
            writer.setXRot(-90);
            if (TwohCorpseLimits.restrictionsEnabled()) {
                TwohCorpsePartIdsGameTests.publishHeldParts(writer, Set.of(TwohCorpseLimits.part("heart")));
            }
            var order = TwohOverwriteOrder.preset(writer, 5);
            helper.assertTrue(order != null && order.id().equals(TheWorldOverHeavenAddon.id("revive"))
                            && order.mode() == TargetMode.LATEST_DEAD, "The shipped Revive shortcut changed");
            TwohOverwriteOrder.select(writer, order, 5);
        }

        LivingEntity pig() {
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, TARGET);
            identities.add(pig.getUUID());
            return pig;
        }

        long souls() { return TwohSoulEnergy.get(writer); }
        ReviveSnapshot live(LivingEntity target) { return records.live(author, target.getUUID()); }

        void tick(long offset) {
            writer.server.getWorldData().overworldData().setGameTime(start + offset);
            OverwriteMarks.onTick(new ServerTickEvent.Post(() -> true, writer.server));
        }

        ReviveRecords reload() {
            var registries = helper.getLevel().registryAccess();
            return ReviveRecords.load(records.save(new CompoundTag(), registries), registries);
        }

        void touch(LivingEntity target) {
            helper.assertTrue(OverwriteMarks.contact(writer, target) && OverwriteMarks.hasMark(writer, target),
                    "Could not mark the target");
        }

        void strike(LivingEntity target) {
            var center = target.getBoundingBox().getCenter();
            stand.setPos(center.x, target.getY(), center.z - 1.75);
            stand.setYRot(0);
            stand.setYHeadRot(0);
            stand.setXRot((float) Math.toDegrees(Math.atan2(stand.getEyeY() - center.y, 1.75)));
            runtime.strike(writer, TouchPress.PLAIN);
        }

        void die(LivingEntity target) {
            target.kill();
            helper.assertTrue(target.isDeadOrDying(), "The registered target survived kill()");
            target.discard();
        }

        /** Seed only the history used to check selection independently of the live shortcut. */
        UUID registeredDeath() {
            var target = pig();
            var snapshot = ReviveSnapshot.capture(author, target, ReviveService.rules(), ReviveSnapshot.DEFAULT_MAX_BYTES);
            helper.assertTrue(snapshot != null && records.remember(author, snapshot, ReviveService.limits(writer)),
                    "Could not seed a registered target");
            die(target);
            helper.assertTrue(records.hasDeadForIdentity(target.getUUID()), "Missing seeded death");
            return target.getUUID();
        }

        OverwriteChargeV2Payload emptyAim() {
            stand.setXRot(-90);
            charges.clear();
            messages.clear();
            helper.assertTrue(runtime.writeWithoutContact(writer, TouchPress.PLAIN), "Empty aim did not handle Revive");
            helper.assertTrue(charges.size() == 1 && charges.getFirst().phase() == ChargePhase.END
                            && charges.getFirst().results().size() == 1, "Expected one final Revive receipt");
            return charges.getFirst();
        }

        void missingHeart(OverwriteChargeV2Payload receipt) {
            var result = receipt.results().getFirst();
            helper.assertValueEqual(result.code(), ResultCode.CORPSE_PART_REQUIRED,
                    "Revive without the heart must report a missing corpse part");
            int revive = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("revive"));
            helper.assertTrue(revive >= 0 && receipt.cost() == 0 && receipt.entries().size() == 1
                            && receipt.entries().getFirst().operationIndex() == revive
                            && receipt.entries().getFirst().target().target().equals(result.target().target()),
                    "The final receipt must identify Revive on the refused target so the client can name the heart");
        }

        OverwritePagePayload open() {
            pages.clear();
            helper.assertTrue(runtime.openPage(writer) && pages.size() == 1, "The Truth Page did not open");
            return pages.getFirst();
        }

        int registration(OverwritePagePayload page, String name, String state, int deadRow) {
            var rows = page.registered();
            helper.assertValueEqual(rows.size(), 1, "Number of registrations on the Truth Page");
            var row = rows.getFirst();
            helper.assertTrue(row.name().getString().equals(name)
                            && state.equals(row.state().name()) && deadRow == row.deadRow(),
                    "The registration did not identify the " + state + " target and its matching death row");
            return row.row();
        }

        @Override public void close() {
            writer.server.getWorldData().overworldData().setGameTime(start);
            TwohOverwriteRuntime.clear(writer);
            OverwriteMarks.clear(writer);
            for (UUID identity : identities) {
                records.forgetLiveSnapshot(author, identity);
                if (helper.getLevel().getEntity(identity) instanceof LivingEntity body && records.isBack(identity)) {
                    body.kill();
                    body.discard();
                }
                records.dropDeadForIdentity(identity);
            }
        }
    }
}
