package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohD4CCorpseGameTests.OnlinePlayer;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohErasedMarkGameTests {
    private static final String BATCH = "twohErasedMarks";
    private static final BlockPos TARGET = new BlockPos(2, 2, 2);

    private TwohErasedMarkGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void erasedPlayerReturnsThroughMark(GameTestHelper helper) {
        try (var writer = new OnlinePlayer(helper); var subject = new OnlinePlayer(helper)) {
            var author = ascend(helper, writer.player);
            var player = subject.player;
            var origin = helper.absoluteVec(Vec3.atBottomCenterOf(TARGET));
            player.moveTo(origin, 67, -12);
            player.setGameMode(GameType.ADVENTURE);
            var snapshot = register(helper, author, player);
            try {
                helper.assertTrue(DisplacedPlayers.erase(author, player, 1600) && player.isSpectator()
                                && player.isAlive() && DisplacedPlayers.hasActiveErasure(player),
                        "Erasure did not displace the living player");
                player.moveTo(origin.add(1, 1, 0), 0, 0);
                restoreErased(helper, author, snapshot);
                helper.assertTrue(player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                                && !DisplacedPlayers.hasActiveErasure(player) && player.position().equals(origin)
                                && player.getYRot() == 67 && player.getXRot() == -12,
                        "Restore Truth lost the player's pre-erasure mode, position or rotation");
                assertLiving(helper, author, player);
            } finally {
                cleanup(author, player);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void erasedCreatureReturnsThroughMark(GameTestHelper helper) {
        try (var writer = new OnlinePlayer(helper)) {
            var author = ascend(helper, writer.player);
            var zombie = helper.spawn(EntityType.ZOMBIE, TARGET);
            var snapshot = register(helper, author, zombie);
            // Change the body after registration so that loading the revive snapshot cannot pass.
            var name = Component.literal("After registration");
            zombie.setCustomName(name);
            zombie.setHealth(7);
            var origin = zombie.position().add(0.125, 0.25, 0.125);
            zombie.moveTo(origin, 73, -15);
            try {
                helper.assertTrue(DisplacedPlayers.erase(author, zombie, 600) && zombie.isRemoved()
                                && helper.getLevel().getEntity(zombie.getUUID()) == null,
                        "Erasure left the original creature in the world");
                restoreErased(helper, author, snapshot);
                var restored = helper.getLevel().getEntity(zombie.getUUID());
                helper.assertTrue(restored instanceof Zombie body && body.isAlive() && body.getHealth() == 7
                                && name.equals(body.getCustomName()) && body.position().equals(origin)
                                && body.getYRot() == 73 && body.getXRot() == -15 && !ReviveService.isRevived(body),
                        "Restore Truth lost the creature's identity, erasure-time state or exact return point");
                assertLiving(helper, author, (Zombie) restored);
            } finally {
                cleanup(author, zombie);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void transformedPlayerHasSeparateRestore(GameTestHelper helper) {
        try (var writer = new OnlinePlayer(helper); var subject = new OnlinePlayer(helper)) {
            var author = ascend(helper, writer.player);
            var player = subject.player;
            player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(TARGET)));
            player.setGameMode(GameType.ADVENTURE);
            var form = new ConversionResult(ConversionResult.Kind.ITEM, ResourceLocation.withDefaultNamespace("stick"));
            var cast = ConversionService.convert(author, player, form, 160, null, () -> true);
            try {
                helper.assertTrue(cast.success() && PlayerVessels.isBound(player) && player.isSpectator()
                                && player.isAlive() && !DisplacedPlayers.hasActiveErasure(player),
                        "The transformed player must be a living spectator bound to the item");
                var page = open(helper, author);
                helper.assertTrue(page.dead().isEmpty(), "The Truth Page listed the transformed player as dead");
                var vessels = page.restorable();
                helper.assertValueEqual(vessels.size(), 1, "Expected a separate restore row for the item vessel");
                var row = vessels.getFirst();
                var target = row.target();
                restoreTruth(helper, author, page, target);
                helper.assertTrue(!PlayerVessels.isBound(player) && player.isAlive()
                                && player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                                && cast.representation().isRemoved()
                                && ConversionService.record(author.server, cast.recordId()).isEmpty(),
                        "The author's restore row did not release the player and consume the vessel");
                var after = open(helper, author);
                helper.assertTrue(after.dead().isEmpty()
                                && after.restorable().isEmpty(),
                        "The restored vessel stayed on the Truth Page");
            } finally {
                if (cast.success() && PlayerVessels.isBound(player)) {
                    ConversionService.restore(author, cast.recordId(), () -> true);
                }
            }
        }
        helper.succeed();
    }

    private static ServerPlayer ascend(GameTestHelper helper, ServerPlayer author) {
        author.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                        && stand.summon(author, power) && TwohSoulEnergy.grantAscension(author),
                "Could not summon TWOH and complete Ascension");
        if (TwohCorpseLimits.restrictionsEnabled()) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(author);
        return author;
    }

    private static ReviveSnapshot register(GameTestHelper helper, ServerPlayer author, LivingEntity target) {
        helper.assertTrue(OverwriteMarks.contact(author, target), "Could not mark the living subject");
        var records = ReviveRecords.get(author.server);
        if (target instanceof ServerPlayer) {
            // The ordinary GameTest server is non-hardcore. Seed its player registration at the store boundary.
            var snapshot = ReviveSnapshot.capture(author.getUUID(), target, ReviveService.rules(),
                    ReviveSnapshot.DEFAULT_MAX_BYTES);
            helper.assertTrue(snapshot != null && records.remember(author.getUUID(), snapshot, ReviveService.limits(author)),
                    "Could not seed a player registration on the non-hardcore server");
        } else {
            helper.assertValueEqual(ReviveService.registerRevive(author, target), ReviveService.Check.OK,
                    "The creature could not be registered for revival");
        }
        var snapshot = records.live(author.getUUID(), target.getUUID());
        helper.assertTrue(snapshot != null, "Revive registration did not retain the living subject");
        return snapshot;
    }

    private static void restoreErased(GameTestHelper helper, ServerPlayer author, ReviveSnapshot snapshot) {
        var page = open(helper, author);
        helper.assertTrue(page.dead().isEmpty() && ReviveRecords.get(author.server).deadFor(author.getUUID()).isEmpty(),
                "Erasure put a registered living subject on the death list");
        helper.assertTrue(page.marks().size() == 1 && page.marks().getFirst().kind().equals("ERASED"),
                "The Truth Page lost the ERASED mark for a registered subject");
        var row = page.marks().getFirst();
        helper.assertValueEqual(row.snapshot().type(), snapshot.type(), "Erasure changed the marked subject's type");
        var target = new TargetRef(TargetKind.MARK, row.row());
        var registered = page.registered();
        helper.assertValueEqual(registered.size(), 1, "Erasure lost the revive registration");
        var entry = registered.getFirst();
        helper.assertTrue(entry.state() == rotp.addons.twoh.net.OverwriteWire.RegistrationState.ERASED
                        && !entry.revivable(),
                "An erased registration was offered for revival");
        var stale = new ReviveRecords.DeadRecord(UUID.randomUUID(), author.getUUID(), snapshot, UUID.randomUUID());
        helper.assertValueEqual(ReviveService.restore(author, stale), ReviveService.Check.DISABLED,
                "An erased identity reached ordinary revive processing");
        var bound = TwohOverwriteRuntime.state(author).session.resolve(target);
        var revive = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("revive"), TargetMode.LATEST_DEAD,
                0, "", "", false, null);
        helper.assertTrue(bound != null && TwohOverwriteChecks.check(author, bound, revive).code() != Code.OK,
                "The erased mark accepted a revive order");
        restoreTruth(helper, author, page, target);
    }

    private static void restoreTruth(GameTestHelper helper, ServerPlayer author, OverwritePagePayload page,
            TargetRef target) {
        var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR,
                0, "", "", false, null);
        var bound = TwohOverwriteRuntime.state(author).session.resolve(target);
        helper.assertTrue(bound != null && TwohOverwriteChecks.check(author, bound, order).code() == Code.OK,
                "The author's issued row did not accept Restore Truth");
        long souls = TwohSoulEnergy.get(author);
        TwohOverwriteWrites.arm(author, new OverwriteClientPayloads.Arm(page.nonce(), target, order.wire(-1), -1));
        helper.assertValueEqual(TwohSoulEnergy.get(author), souls, "Restoring one's own write must be free");
    }

    private static OverwritePagePayload open(GameTestHelper helper, ServerPlayer author) {
        helper.assertTrue(new TwohOverwriteRuntime().openPage(author), "Could not open the Truth Page");
        var state = TwohOverwriteRuntime.state(author);
        return state.session.open(author, state);
    }

    private static void assertLiving(GameTestHelper helper, ServerPlayer author, LivingEntity target) {
        var page = open(helper, author);
        helper.assertTrue(DisplacedPlayers.rows(author).isEmpty() && page.dead().isEmpty()
                        && OverwriteMarks.hasMark(author, target) && page.marks().size() == 1
                        && page.marks().getFirst().kind().equals("LIVING")
                        && page.marks().getFirst().entityId() == target.getId(),
                "Restore Truth did not return the erased mark to the living subject");
    }

    private static void cleanup(ServerPlayer author, LivingEntity target) {
        for (var row : DisplacedPlayers.rows(author)) {
            if (row.targetId().equals(target.getUUID())) DisplacedPlayers.restore(author, row.id());
        }
        ReviveRecords.get(author.server).forgetLiveSnapshot(author.getUUID(), target.getUUID());
    }
}
