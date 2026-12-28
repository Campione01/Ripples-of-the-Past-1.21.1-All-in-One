package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.AuthoredState;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.StandRow;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.entity.MobAiPause;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** The list of his own overwrites: everything he can take back, and undoing each from its row wherever its target is. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOwnWritesGameTests {
    private static final String BATCH = "twoh_own_writes";
    private static final String NOTED = "gui.rotp_twoh.external.noted";

    private TwohOwnWritesGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void everyWriteIsListedNewestFirstAndUndoneFromItsRow(GameTestHelper helper) {
        var level = helper.getLevel();
        var scene = new TwohBlockUndoGameTests.Scene(helper);
        var author = scene.author;
        var cow = standing(helper, EntityType.COW, 1, 1);
        var husk = standUser(helper, 1, 3);
        var pig = standing(helper, EntityType.PIG, 3, 1);
        var chicken = standing(helper, EntityType.CHICKEN, 3, 3);
        var arrow = new Arrow(EntityType.ARROW, level);
        arrow.setNoGravity(true);
        arrow.setPos(helper.absoluteVec(new Vec3(2.5, 5, 2.5)));
        level.addFreshEntity(arrow);
        author.onClose(arrow::discard);
        TwohSoulEnergy.grantAscension(author.player);
        TwohSoulEnergy.set(author.player, 100_000);
        helper.startSequence()
                .thenExecute(() -> hasten(helper, author.player, cow))
                .thenExecuteAfter(1, () -> scene.write("block_stasis"))
                .thenExecuteAfter(1, () -> helper.assertTrue(TwohProjectileStasis.freeze(author.player, arrow,
                        TheWorldOverHeavenAddon.id("proj_stasis"), 3, Optional.empty()), "The fixture could not hold the arrow"))
                .thenExecuteAfter(1, () -> helper.assertTrue(ConversionService.convert(author.player, pig,
                        new ConversionResult(ConversionResult.Kind.CREATURE, EntityType.getKey(EntityType.SHEEP)), 120, null,
                        () -> true).success(), "The fixture could not reshape the pig"))
                .thenExecuteAfter(1, () -> seal(helper, author.player, husk))
                .thenExecuteAfter(1, () -> helper.assertTrue(DisplacedPlayers.erase(author.player, chicken, 600),
                        "The fixture could not erase the chicken"))
                .thenExecuteAfter(1, () -> {
                    var shown = author.openBook(helper).authored();
                    helper.assertValueEqual(operations(shown), List.of("erase", "seal_all", "form", "proj_stasis",
                            "block_stasis", "effect_beneficial"), "The writes on his list");
                    helper.assertValueEqual(shown.stream().map(AuthoredState::place).toList(),
                            Stream.of(chicken.blockPosition(), husk.blockPosition(), pig.blockPosition(), arrow.blockPosition(),
                                    scene.pos, cow.blockPosition()).map(pos -> GlobalPos.of(level.dimension(), pos)).toList(),
                            "The places on his list");
                    for (var row : shown) author.send(new OverwriteClientPayloads.EndProcess(row.id()));
                    helper.assertValueEqual(operations(TwohOverwriteView.authored(author.player)), List.of(),
                            "The writes left on his list after undoing each");
                    helper.assertTrue(level.getEntity(chicken.getUUID()) != null, "The erased chicken did not return");
                    helper.assertTrue(StandOverwrites.records(husk).isEmpty(), "The Stand stayed sealed");
                    helper.assertTrue(level.getEntity(pig.getUUID()) != null
                            && level.getEntity(pig.getUUID()).getType() == EntityType.PIG, "The pig is still a sheep");
                    helper.assertTrue(TwohProjectileStasis.state(arrow) == null, "The arrow is still held");
                    helper.assertTrue(scene.written().isEmpty(), "The block kept its overwrite");
                    helper.assertTrue(OverwriteStates.records(cow).isEmpty(), "The cow kept its speed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedStandStaysOnThePagesWithoutItsMark(GameTestHelper helper) {
        var author = new Online(helper);
        var husk = standUser(helper, 2, 2);
        seal(helper, author.player, husk);
        var page = author.openBook(helper);
        helper.assertValueEqual(operations(page.authored()), List.of("seal_all"), "The writes on his list");
        var stand = page.stands().stream().filter(row -> row.standId().equals(ModStands.STAR_PLATINUM.getId())).findFirst();
        helper.assertTrue(stand.map(StandRow::states).filter(states -> states.size() == 1
                        && states.getFirst().restorePrice() == 0).isPresent(),
                "The sealed Stand is not among the book's Stands, or its seal cannot be undone there: " + stand);
        author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.STAND, stand.get().row()),
                TwohBlockUndoGameTests.operation("restore_truth", stand.get().states().getFirst().index()), -1));
        helper.assertTrue(StandOverwrites.records(husk).isEmpty(), "Undoing the seal from the Stand page did nothing");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void undoOfAnUnloadedTargetIsNotedAndRunsWhenItComesBack(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = new Online(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
        cow.setNoGravity(true);
        long row = hasten(helper, author.player, cow);
        var body = new CompoundTag();
        helper.assertTrue(cow.save(body), "The fixture's cow has no saved form");
        cow.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.assertTrue(listed(author.player, row), "Unloading the target dropped the overwrite from the list");

        author.send(new OverwriteClientPayloads.EndProcess(row));
        helper.assertTrue(author.told(NOTED) && listed(author.player, row),
                "He was not told that the undo of an unloaded target is noted down");
        var back = new Entity[1];
        helper.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertTrue(listed(author.player, row), "The noted undo ended before its target came back");
                    back[0] = EntityType.loadEntityRecursive(body, level, entity -> entity);
                    helper.assertTrue(back[0] != null && level.addFreshEntity(back[0]), "The cow did not come back");
                })
                .thenWaitUntil(() -> helper.assertTrue(OverwriteStates.records(back[0]).isEmpty() && !listed(author.player, row),
                        "The noted undo did not run once the target was back"))
                .thenExecute(() -> author.assertLines(1))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 240)
    public static void undoOfAnOfflinePlayerWaitsForHimAndIsDoneWithoutTheAuthor(GameTestHelper helper) {
        var author = new Online(helper);
        var target = new Online(helper);
        long row = hasten(helper, author.player, target.player);
        target.logout();
        helper.assertTrue(listed(author.player, row), "The target's logout dropped the overwrite from the list");
        author.send(new OverwriteClientPayloads.EndProcess(row));
        helper.assertTrue(author.told(NOTED), "He was not told that the undo of an offline player is noted down");
        author.logout();
        target.login();
        helper.assertTrue(!OverwriteStates.records(target.player).isEmpty(), "The fixture's target lost the state by himself");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(OverwriteStates.records(target.player).isEmpty(),
                        "The noted undo did not run when the player came back"))
                .thenExecute(author::login)
                .thenWaitUntil(() -> helper.assertTrue(!listed(author.player, row), "What had been undone meanwhile stays on his list"))
                .thenExecute(() -> author.assertLines(0))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 240)
    public static void undoOfAnErasedOfflinePlayerIsDoneAtHisLogin(GameTestHelper helper) {
        var author = new Online(helper);
        var target = new Online(helper);
        TwohSoulEnergy.grantAscension(author.player);
        helper.assertTrue(DisplacedPlayers.erase(author.player, target.player, 0), "The fixture could not erase the player");
        target.logout();
        var row = TwohOverwriteView.authored(author.player).getFirst();
        helper.assertTrue(row.operation().getPath().equals("erase") && !row.waiting(), "He has no erased player on his list: " + row);
        author.send(new OverwriteClientPayloads.EndProcess(row.id()));
        helper.assertTrue(author.told(NOTED) && TwohOverwriteView.authored(author.player).getFirst().waiting(),
                "He was not told that the return of an offline player is noted down");
        target.login();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!listed(author.player, row.id()) && NotedUndos.get(target.player.server)
                        .waiting().stream().noneMatch(undo -> undo.author().equals(author.player.getUUID())),
                        "The erased player is back, but his return is still noted"))
                .thenExecute(() -> {
                    helper.assertValueEqual(target.player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL,
                            "The game mode of the player who came back");
                    author.assertLines(1);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 240)
    public static void callingAnOfflinePlayerBackByHisMarkSaysThatItWaits(GameTestHelper helper) {
        var author = new Online(helper);
        var target = new Online(helper);
        TwohSoulEnergy.grantAscension(author.player);
        hold(author.player, CorpsePower.allPartIds());
        helper.assertTrue(OverwriteMarks.contact(author.player, target.player)
                && DisplacedPlayers.erase(author.player, target.player, 0), "The fixture could not mark and erase the player");
        target.logout();
        var page = author.openBook(helper);
        author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.MARK, page.marks().getFirst().row()),
                TwohBlockUndoGameTests.operation("restore_truth", -1), -1));
        var answer = author.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(answer != null && answer.results().size() == 1
                && answer.results().getFirst().code() == ResultCode.WAITS, "The answer about a player who is away: " + answer);
        var row = TwohOverwriteView.authored(author.player).getFirst();
        helper.assertTrue(row.waiting(), "The row does not show that it waits");
        target.login();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!listed(author.player, row.id()), "The player who was called back is still erased"))
                .thenExecute(() -> helper.assertValueEqual(target.player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL,
                        "The game mode of the player who came back"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 240)
    public static void undoOfAnOfflinePlayersFormIsDoneAtHisLogin(GameTestHelper helper) {
        var author = new Online(helper);
        var target = new Online(helper);
        helper.assertTrue(ConversionService.convert(author.player, target.player, new ConversionResult(ConversionResult.Kind.CREATURE,
                EntityType.getKey(EntityType.COW)), 0, null, () -> true).success(), "The fixture could not reshape the player");
        target.logout();
        var row = TwohOverwriteView.authored(author.player).getFirst();
        helper.assertTrue(row.operation().getPath().equals("form") && !row.waiting(), "He has no reshaped player on his list: " + row);
        author.send(new OverwriteClientPayloads.EndProcess(row.id()));
        helper.assertTrue(author.told(NOTED) && TwohOverwriteView.authored(author.player).getFirst().waiting(),
                "He was not told that the undo of an offline player's form is noted down");
        author.logout();
        target.login();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ConversionService.records(target.player.server).stream()
                        .noneMatch(form -> form.subject().equals(target.player.getUUID())), "The noted undo did not run when the player came back"))
                .thenExecute(author::login)
                .thenWaitUntil(() -> helper.assertTrue(!listed(author.player, row.id()), "The form that was undone stays on his list"))
                .thenExecute(() -> author.assertLines(0))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anUndoItsAddonCannotDoNowIsNotedAndDoneLater(GameTestHelper helper) {
        var author = new Online(helper);
        var other = new Online(helper).player;
        TwohExternalHostGameTests.writtenOn(helper, author.player, other);
        long row = TwohOverwriteView.authored(author.player).getFirst().id();
        var data = other.getPersistentData();
        String handler = TwohExternalHostGameTests.HANDLER.toString();
        var state = data.getCompound(handler);
        data.remove(handler);
        author.send(new OverwriteClientPayloads.EndProcess(row));
        helper.assertTrue(author.told("gui.rotp_twoh.external.later") && !author.told(NOTED)
                        && TwohOverwriteView.authored(author.player).getFirst().waiting(),
                "He was not told that the undo is noted down and done as soon as it can be");
        data.put(handler, state);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!listed(author.player, row), "The noted undo did not run"))
                .thenExecute(() -> {
                    helper.assertTrue(author.all(OverwriteFxPayload.class).stream().anyMatch(fx ->
                            fx.operations().stream().anyMatch(shown -> shown.operationId().getPath().equals("restore_truth"))
                                    && fx.targets().getFirst().entityId() == other.getId()),
                            "The noted undo came true without a picture on its target");
                    author.assertLines(1);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void anUndoThatHasToBringSomebodyBackNeedsOnlyOnePress(GameTestHelper helper) {
        var author = new Online(helper);
        var other = new Online(helper).player;
        var cow = standing(helper, EntityType.COW, 2, 2);
        TwohExternalHostGameTests.writtenOnBoth(helper, author.player, other, cow);
        long row = TwohOverwriteView.authored(author.player).getFirst().id();
        TwohExternalHostGameTests.partnerDies(helper, author.player, cow);
        author.send(new OverwriteClientPayloads.EndProcess(row));
        helper.assertTrue(author.told("gui.rotp_twoh.external.later") && !author.told(NOTED) && listed(author.player, row),
                "He was not told that the undo is noted down and done as soon as it can be");
        helper.startSequence()
                .thenWaitUntil(() -> {
                    // His client has the place, so he sees the cow come back while the undo is still at work.
                    author.player.connection.chunkSender.dropChunk(author.player, cow.chunkPosition());
                    helper.assertTrue(!listed(author.player, row), "The undo waits for another press");
                })
                .thenExecute(() -> {
                    helper.assertValueEqual(TwohExternalHostGameTests.state(other).getString("reason"), "MANUAL", "What ended the write");
                    helper.assertTrue(helper.getLevel().getEntity(cow.getUUID()) instanceof LivingEntity back && back != cow
                                    && TwohExternalHostGameTests.value(back) == 29 && TwohExternalHostGameTests.value(other) == 17,
                            "The dead cow is not back as it was before the write");
                    author.assertLines(1);
                })
                .thenSucceed();
    }

    /** A cured zombie villager stands in the world before the game tells of it, the cow of a sheared mooshroom only after. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void whatHeWroteOnACreatureStaysOnWhatTheGameMakesOfIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = new Online(helper);
        var player = author.player;
        hold(player, CorpsePower.allPartIds());
        var zombie = standing(helper, EntityType.ZOMBIE_VILLAGER, 2, 2);
        var mooshroom = standing(helper, EntityType.MOOSHROOM, 5, 2);
        for (var being : List.of(zombie, mooshroom)) being.setCustomName(Component.literal(being.getStringUUID()));
        writeOnTouched(helper, author, zombie, "attr/attack_damage", "", 50);
        writeOnTouched(helper, author, zombie, "attr_set", "minecraft:generic.movement_speed", 0.3);
        writeOnTouched(helper, author, zombie, "will_stop", "", 0);
        writeOnTouched(helper, author, mooshroom, "attr_set", "minecraft:generic.max_health", 14);
        mooshroom.setHealth(13);
        TwohExternalHostGameTests.writtenOnBoth(helper, player, new Online(helper).player, zombie);
        var written = TwohOverwriteView.authored(player);
        helper.assertValueEqual(written.size(), 5, "The fixture's writes");

        var cure = new CompoundTag();
        cure.putInt("ConversionTime", 1);
        zombie.readAdditionalSaveData(cure);
        mooshroom.shear(SoundSource.PLAYERS);
        var cured = new Mob[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(zombie.isRemoved(), "The zombie villager was not cured"))
                .thenExecuteAfter(1, () -> {
                    var villager = cured[0] = made(helper, EntityType.VILLAGER, zombie);
                    var cow = made(helper, EntityType.COW, mooshroom);
                    var rows = TwohOverwriteView.authored(player);
                    // A villager cannot strike, so that write has nothing left to stand on.
                    helper.assertValueEqual(rows.stream().map(AuthoredState::id).collect(Collectors.toSet()),
                            written.stream().filter(row -> !row.operation().getPath().equals("attr/attack_damage"))
                                    .map(AuthoredState::id).collect(Collectors.toSet()), "His overwrites, now " + operations(rows));
                    helper.assertTrue(Math.abs(villager.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.3) < 1.0E-6,
                            "The villager's speed is " + villager.getAttributeValue(Attributes.MOVEMENT_SPEED));
                    helper.assertTrue(MobAiPause.isPaused(villager), "The villager walks about");
                    helper.assertValueEqual(TwohExternalHostGameTests.value(villager), 30, "What another add-on wrote on the villager");
                    helper.assertValueEqual(List.of(cow.getMaxHealth(), cow.getHealth()), List.of(14F, 13F), "The cow's health");

                    rows.forEach(row -> author.send(new OverwriteClientPayloads.EndProcess(row.id())));
                    helper.assertValueEqual(operations(TwohOverwriteView.authored(player)), List.of(), "What cannot be undone any more");
                    helper.assertValueEqual(villager.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.5, "The villager's own speed");
                    helper.assertValueEqual(TwohExternalHostGameTests.value(villager), 29, "The villager after another add-on's undo");
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertFalse(MobAiPause.isPaused(cured[0]), "The villager still stands still");
                    var cow = made(helper, EntityType.COW, mooshroom);
                    // The game itself lowers what is above the maximum, with the creature's next tick.
                    helper.assertValueEqual(List.of(cow.getMaxHealth(), cow.getHealth()), List.of(10F, 10F), "The cow's own health");
                })
                .thenSucceed();
    }

    private static void writeOnTouched(GameTestHelper helper, Online author, LivingEntity target, String name, String option,
            double magnitude) {
        helper.assertTrue(OverwriteMarks.contact(author.player, target), "The fixture could not touch the creature");
        var page = author.openBook(helper);
        var mark = page.marks().stream().filter(row -> row.entityId() == target.getId()).findFirst().orElseThrow();
        author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.MARK, mark.row()),
                new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(name), TargetMode.CROSSHAIR, magnitude, "", option, false, null)
                        .wire(-1), -1));
        var answer = author.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(answer != null && answer.results().size() == 1
                && answer.results().getFirst().code() == ResultCode.SUCCESS, name + " was not written: " + answer);
    }

    /** What the game made of this creature. It hands the name on, and creatures of other tests stand as close. */
    private static <T extends Entity> T made(GameTestHelper helper, EntityType<T> type, Entity former) {
        var found = helper.getLevel().getEntities(type, former.getBoundingBox().inflate(1.5),
                being -> being.isAlive() && being.getName().equals(former.getName()));
        helper.assertValueEqual(found.size(), 1, "Creatures made of the one at " + former.position());
        return found.getFirst();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void whatHeWroteOnAStandLeavesHisListWhenItsUserDies(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = new Online(helper);
        var husk = standUser(helper, 2, 2);
        seal(helper, author.player, husk);
        long row = TwohOverwriteView.authored(author.player).getFirst().id();
        var body = new CompoundTag();
        helper.assertTrue(husk.save(body), "The fixture's creature has no saved form");
        var back = new Entity[1];
        author.onClose(() -> {
            if (back[0] != null) back[0].discard();
        });
        husk.kill();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(husk.isRemoved(), "The creature is not dead"))
                .thenExecute(() -> {
                    helper.assertValueEqual(operations(TwohOverwriteView.authored(author.player)), List.of(),
                            "What his list still shows of a dead creature");
                    back[0] = EntityType.loadEntityRecursive(body, level, entity -> entity);
                    helper.assertTrue(back[0] != null && level.addFreshEntity(back[0]), "The creature did not come back");
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(listed(author.player, row), "The seal is not on his list although the creature is back");
                    author.send(new OverwriteClientPayloads.EndProcess(row));
                    helper.assertTrue(!listed(author.player, row) && StandOverwrites.records((LivingEntity) back[0]).isEmpty(),
                            "The seal could not be undone once the creature was back");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anErasedStandWhosePlaceIsTakenSaysSoAndReturnsLater(GameTestHelper helper) {
        var author = new Online(helper);
        var husk = standUser(helper, 2, 2);
        var power = PowerClass.STAND.attachGet(husk);
        hold(author.player, CorpsePower.allPartIds());
        helper.assertTrue(StandOverwrites.apply(author.player, StandOverwrites.target(husk, ModStands.STAR_PLATINUM.getId()),
                StandOverwrites.Operation.STAND_ERASE, 0, 0, 120, Optional.empty()) && !power.hasPower(),
                "The fixture could not erase the Stand");
        long row = TwohOverwriteView.authored(author.player).getFirst().id();
        power.setStand(ModStands.THE_WORLD.get());
        author.send(new OverwriteClientPayloads.EndProcess(row));
        helper.assertTrue(author.told("gui.rotp_twoh.external.stand_taken") && listed(author.player, row)
                && power.getPowerType() == ModStands.THE_WORLD.get(), "He was not told that another Stand is in the way");
        power.setStand(null);
        author.send(new OverwriteClientPayloads.EndProcess(row));
        helper.assertTrue(!listed(author.player, row) && power.getPowerType() == ModStands.STAR_PLATINUM.get(),
                "The erased Stand did not return once its place was free");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aWalkingTargetSendsTheListOnlyNowAndThen(GameTestHelper helper) {
        var author = new Online(helper);
        var cow = standing(helper, EntityType.COW, 2, 2);
        hasten(helper, author.player, author.player);
        long row = hasten(helper, author.player, cow);
        author.openBook(helper);
        helper.startSequence()
                .thenExecuteFor(60, () -> {
                    cow.setPos(cow.position().add(0, 0.25, 0));
                    author.tick();
                })
                .thenExecute(() -> {
                    var updates = author.all(OverwritePageUpdatePayload.class);
                    helper.assertFalse(updates.isEmpty(), "The open page was not brought up to date");
                    helper.assertTrue(updates.stream().noneMatch(OverwritePageUpdatePayload::replaceAuthored),
                            "His list was sent again for every step of its targets");
                })
                .thenWaitUntil(() -> {
                    author.tick();
                    var shown = author.all(OverwritePageUpdatePayload.class).stream()
                            .filter(OverwritePageUpdatePayload::replaceAuthored).map(OverwritePageUpdatePayload::authored)
                            .reduce((earlier, later) -> later).orElse(List.of());
                    helper.assertTrue(shown.stream().anyMatch(state -> state.id() == row
                                    && state.place().equals(GlobalPos.of(helper.getLevel().dimension(), cow.blockPosition())))
                                    && shown.stream().anyMatch(state -> state.id() != row && state.place() == null),
                            "The open page does not show where the target went, or gives him a place of his own: " + shown);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takingHisItemWritesOffIsFreeAndAnEnchantmentGoesBack(GameTestHelper helper) {
        var author = new Online(helper);
        var player = author.player;
        hold(player, CorpsePower.allPartIds());
        TwohSoulEnergy.set(player, 100_000);
        var sword = new ItemStack(Items.IRON_SWORD);
        var sharpness = sharpness(player);
        sword.enchant(sharpness, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        int option = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getId(sharpness.value());

        long paid = writeHeld(helper, author, "item_enchant", 5, option, null);
        paid = Math.min(paid, writeHeld(helper, author, "item_enchant", 3, option, null));
        long back = writeHeld(helper, author, "item_enchant", 2, option, null);
        helper.assertTrue(paid > 0 && player.getMainHandItem().getEnchantments().getLevel(sharpness) == 2,
                "The fixture's enchantment was not written and taken back");
        helper.assertValueEqual(back, 0L, "The price of the level that was there before his first write");

        writeHeld(helper, author, "item_unbreakable", 1, -1, null);
        helper.assertValueEqual(writeHeld(helper, author, "item_unbreakable", 0, -1, null), 0L, "The price of taking unbreakable off");
        writeHeld(helper, author, "item_durability", 100, -1, edit("durability", 100, false));
        helper.assertValueEqual(writeHeld(helper, author, "item_durability", 0, -1, edit("durability", 0, false)), 0L,
                "The price of taking extra durability off");
        writeHeld(helper, author, "item_aura", 0, -1, edit("aura", 0, false));
        helper.assertValueEqual(writeHeld(helper, author, "item_aura", 0, -1, edit("aura", 0, true)), 0L,
                "The price of taking granted effects off");
        helper.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), sword),
                "The sword is not what it was before his writes: " + player.getMainHandItem().getComponentsPatch());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void hisWritesOnWhatHeCarriesAreListedAndUndone(GameTestHelper helper) {
        var author = new Online(helper);
        var player = author.player;
        TwohSoulEnergy.set(player, 100_000);
        var sharpness = sharpness(player);
        int option = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getId(sharpness.value());
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(sharpness, 1);
        var chest = player.getEnderChestInventory();
        helper.startSequence()
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, sword.copy());
                    writeHeld(helper, author, "item_enchant", 4, option, null);
                    chest.setItem(0, player.getMainHandItem());
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 5));
                })
                .thenExecuteAfter(1, () -> {
                    writeHeld(helper, author, "item_meal", 0, -1, edit("meal", 0, false));
                    player.getInventory().setItem(20, player.getMainHandItem().split(2));
                    player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.EGG));
                })
                .thenExecuteAfter(1, () -> {
                    var rows = TwohOverwriteView.authored(player);
                    helper.assertValueEqual(operations(rows), List.of("item_meal", "item_enchant"), "His item writes on the list");
                    rows.forEach(row -> author.send(new OverwriteClientPayloads.EndProcess(row.id())));
                    helper.assertValueEqual(operations(TwohOverwriteView.authored(player)), List.of(), "The item writes left");
                    helper.assertTrue(ItemStack.matches(chest.getItem(0), sword), "The sword in his ender chest kept the enchantment");
                    var bread = new ItemStack(Items.BREAD);
                    helper.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), bread)
                                    && ItemStack.isSameItemSameComponents(player.getInventory().getItem(20), bread),
                            "The split bread is not plain bread again");
                    helper.assertValueEqual(author.undoneOn(player), List.of(TargetKind.HELD_MAIN, TargetKind.CELL),
                            "Where the undoing shows: at the bread in his hand, then at a sword he does not hold");
                })
                .thenSucceed();
    }

    private static Holder.Reference<Enchantment> sharpness(ServerPlayer player) {
        return player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(ResourceLocation.withDefaultNamespace("sharpness")).orElseThrow();
    }

    private static ItemEdit edit(String mode, int durability, boolean remove) {
        var speed = new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 1);
        return new ItemEdit(mode, remove || mode.equals("durability") ? List.of() : List.of(speed), remove ? 0 : 200, false,
                remove, durability, false, false);
    }

    /** Writes on what he holds, from the book; the souls it took. */
    private static long writeHeld(GameTestHelper helper, Online author, String name, double magnitude, int option,
            @Nullable ItemEdit edit) {
        long souls = TwohSoulEnergy.get(author.player);
        int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(name));
        var page = author.openBook(helper);
        author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.HELD_MAIN, -1),
                new Operation(index, TargetMode.HELD_MAIN, magnitude, -1, option, false, null, -1), -1, List.of(), edit));
        var answer = author.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(answer != null && answer.results().size() == 1
                && answer.results().getFirst().code() == ResultCode.SUCCESS, name + " was not written: " + answer);
        return souls - TwohSoulEnergy.get(author.player);
    }

    static List<String> operations(List<AuthoredState> rows) {
        return rows.stream().map(row -> row.operation().getPath()).toList();
    }

    private static <T extends Mob> T standing(GameTestHelper helper, EntityType<T> type, int x, int z) {
        var mob = helper.spawnWithNoFreeWill(type, new BlockPos(x, 2, z));
        mob.setNoGravity(true);
        return mob;
    }

    private static LivingEntity standUser(GameTestHelper helper, int x, int z) {
        var user = standing(helper, EntityType.HUSK, x, z);
        PowerClass.STAND.attachGet(user).setStand(ModStands.STAR_PLATINUM.get());
        helper.assertTrue(StandPower.get(user).hasPower(), "The fixture's creature has no Stand");
        return user;
    }

    static void hold(ServerPlayer author, Collection<ResourceLocation> parts) {
        if (!TwohCorpseLimits.restrictionsEnabled()) return;
        int slot = 9;
        for (var part : parts) author.getInventory().setItem(slot++, new ItemStack(BuiltInRegistries.ITEM.get(part)));
        author.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
    }

    private static void seal(GameTestHelper helper, ServerPlayer author, LivingEntity user) {
        hold(author, List.of(TwohCorpseLimits.part("right_eye")));
        helper.assertTrue(StandOverwrites.apply(author, StandOverwrites.target(user, ModStands.STAR_PLATINUM.getId()),
                StandOverwrites.Operation.SEAL_ALL, 0, 0, 150, Optional.empty()), "The fixture could not seal the Stand");
    }

    /** The author's lasting speed on this creature; the id of its row in his list. */
    static long hasten(GameTestHelper helper, ServerPlayer author, LivingEntity target) {
        helper.assertTrue(LivingOverwriteHandlers.apply(author, target,
                OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("effect_beneficial")),
                "minecraft:speed", 1, null, 20), "The fixture could not write the state");
        return TwohOverwriteView.authoredStateId(OverwriteStates.records(target).getFirst().id());
    }

    private static boolean listed(ServerPlayer author, long row) {
        return TwohOverwriteView.authored(author).stream().anyMatch(shown -> shown.id() == row);
    }

    /** A Stand user on the server's own player list, who can leave and come back; what he was sent is kept. */
    static final class Online implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final GameProfile profile;
        private final List<Packet<?>> sent = new ArrayList<>();
        private final List<Runnable> cleanup = new ArrayList<>();
        private EmbeddedChannel channel;
        ServerPlayer player;

        Online(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            UUID id = UUID.randomUUID();
            profile = new GameProfile(id, "own" + id.toString().substring(0, 8));
            login();
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
            TwohTestIsolation.of(helper).guard(player);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player);
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "Could not summon the fixture's Stand");
            TwohSoulEnergy.set(player, 1000);
            helper.testInfo.addListener(this);
        }

        void login() {
            var info = ClientInformation.createDefault();
            player = new ServerPlayer(level.getServer(), level, profile, info);
            player.setNoGravity(true);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
                @Override
                public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                    if (message instanceof Packet<?> packet) sent.add(packet);
                    super.write(context, message, promise);
                }
            }, transport);
            NetworkRegistry.configureMockConnection(transport);
            level.getServer().getPlayerList().placeNewPlayer(transport, player,
                    new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
        }

        void logout() {
            var power = StandPower.get(player);
            if (power != null && power.isSummoned()) power.getPowerType().forceUnsummon(player, power);
            level.getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            player = null;
            sent.clear();
        }

        /** The server ticks a player through his connection, and this one is on no list of connections. */
        void tick() {
            player.doTick();
        }

        void onClose(Runnable step) {
            cleanup.add(step);
        }

        void send(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
        }

        OverwritePagePayload openBook(GameTestHelper helper) {
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The book did not open");
            return last(OverwritePagePayload.class);
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            var all = all(type);
            return all.isEmpty() ? null : all.getLast();
        }

        <T extends CustomPacketPayload> List<T> all(Class<T> type) {
            return sent.stream().flatMap(packet -> packet instanceof ClientboundBundlePacket bundle
                            ? StreamSupport.stream(bundle.subPackets().spliterator(), false) : Stream.of(packet))
                    .filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
                    .filter(type::isInstance).map(type::cast).toList();
        }

        /** What each undo that he saw at this body was on, the oldest first: {@link TargetKind#NONE} for the body itself. */
        List<TargetKind> undoneOn(Entity body) {
            return all(OverwriteFxPayload.class).stream().filter(fx -> fx.kind() == FxKind.SUCCESS && fx.operations().stream()
                            .anyMatch(operation -> operation.operationId().equals(OwnWrites.RESTORE)))
                    .flatMap(fx -> fx.targets().stream()).filter(target -> target.entityId() == body.getId())
                    .map(target -> target.target().kind()).toList();
        }

        /** At which slot of this body each write on an item in its cells showed to him, the oldest first; null for none of them. */
        List<EquipmentSlot> shownIn(Entity body) {
            return all(OverwriteFxPayload.class).stream().filter(fx -> fx.kind() == FxKind.SUCCESS).flatMap(fx -> fx.targets().stream())
                    .filter(target -> target.entityId() == body.getId() && target.target().kind() == TargetKind.CELL)
                    .map(target -> OverwriteFxPayload.slotOf(target.target())).toList();
        }

        /** What reached him on the action bar and in the chat. */
        List<Component> lines() {
            return sent.stream().filter(ClientboundSystemChatPacket.class::isInstance)
                    .map(packet -> ((ClientboundSystemChatPacket) packet).content()).toList();
        }

        boolean told(String key) {
            return lines().stream().anyMatch(line -> line.getContents() instanceof TranslatableContents words && words.getKey().equals(key));
        }

        /** What this add-on has said to him since his login: an undo that comes true is not among it. */
        void assertLines(int count) {
            var own = lines().stream().filter(line -> line.getContents() instanceof TranslatableContents words
                    && words.getKey().contains(TheWorldOverHeavenAddon.MOD_ID)).toList();
            helper.assertTrue(own.size() == count, "He was told " + own + " instead of " + count + " lines");
        }

        private void close() {
            try {
                if (player != null) {
                    TwohOverwriteRuntime.clear(player);
                    var power = StandPower.get(player);
                    if (power != null) {
                        if (power.isSummoned()) power.getPowerType().forceUnsummon(player, power);
                        power.setStand(null);
                    }
                    logout();
                }
            } finally {
                cleanup.forEach(Runnable::run);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
