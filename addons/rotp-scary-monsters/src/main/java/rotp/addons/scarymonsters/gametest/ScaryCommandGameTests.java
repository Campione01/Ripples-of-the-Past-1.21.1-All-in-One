package rotp.addons.scarymonsters.gametest;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import org.slf4j.Logger;

import net.minecraft.Util;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryBosses;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.command.DinosaurBonds;
import rotp.addons.scarymonsters.command.DinosaurCommand;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurRelations;
import rotp.addons.scarymonsters.network.DinosaurOrderPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterPayload;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreatureOutlines;
import rotp.core.api.creature.CreatureSize;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.Stance;
import rotp.core.api.entity.BossLikeEntities;

/**
 * Phase G: the dinosaurs on the core's shared creature layer (CREATURE-AI, core 9858101d) - their owner's creatures, his
 * friends theirs, drawn for him in the theme's cyan, and one boss set for every exclusion.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryCommandGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryCommandGameTests() {}

    @GameTest(template = "empty", batch = "scary_g_bond", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aDinosaurIsItsOwnersCreatureOnTheSharedLayer(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "GBond");
            try {
                Cow cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), cow);
                ScaryDinosaurEntity dinosaur = f.dinosaurFrom(cow);
                Cow other = f.mob(EntityType.COW, f.at(-2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), other);
                ScaryDinosaurEntity sibling = f.dinosaurFrom(other);

                Bond bond = CreatureBonds.bondOf(dinosaur);
                h.assertTrue(bond != null && f.owner.getUUID().equals(bond.owner()) && DinosaurBonds.BOND.equals(bond.source()),
                        "A converted dinosaur is not its owner's creature: " + bond);
                h.assertTrue(CreatureBonds.relation(dinosaur, f.owner) == Relation.OWNER
                                && CreatureBonds.relation(dinosaur, sibling) == Relation.FRIEND,
                        "The owner and his other dinosaur are not OWNER and FRIEND: "
                                + CreatureBonds.relation(dinosaur, f.owner) + ", " + CreatureBonds.relation(dinosaur, sibling));
                Integer theme = CreatureOutlines.themeOf(DinosaurBonds.BOND);
                h.assertTrue(theme != null && theme == 0x22D3EE, "The creator's view is not drawn in the theme's cyan: " + theme);
                // his own blow does not turn it on him (1.16 aiStep dropped the owner as a target; the core's layer now)
                sibling.hurt(f.level.damageSources().playerAttack(f.owner), 1.0F);
                h.startSequence().thenIdle(30).thenExecute(() -> {
                    h.assertTrue(sibling.getLastHurtByMob() == f.owner, "fixture: the owner's blow did not land");
                    h.assertTrue(sibling.getTarget() != f.owner, "A dinosaur turned on its owner when he hit it");
                    rest(h, f, dinosaur, sibling);
                }).thenExecute(f::close).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                f.close();
                throw failure;
            }
        });
    }

    private static void rest(GameTestHelper h, Fixture f, ScaryDinosaurEntity dinosaur, ScaryDinosaurEntity sibling) {
        // freed, it is nobody's creature at once (the core caches a bond until it is told)
        h.assertTrue(CreatureBonds.bondOf(dinosaur) != null, "fixture: the dinosaur lost its bond by itself");
        dinosaur.setOwnerUuid(null);
        boolean freed = CreatureBonds.bondOf(dinosaur) == null;
        // with its owner away it leaves every player alone, and only players
        dinosaur.setOwnerUuid(UUID.randomUUID());
        boolean awayRule = DinosaurRelations.isFriend(dinosaur, f.owner) && !DinosaurRelations.isFriend(dinosaur, sibling);
        dinosaur.discard();
        h.assertTrue(freed, "A dinosaur without an owner kept its bond");
        h.assertTrue(awayRule, "With its owner away, a dinosaur did not leave players alone (or spared another's dinosaur)");

        // the full form's ridden dinosaur is its rider's body, from the moment it carries him
        ScaryDinosaurEntity form = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
        h.assertTrue(form != null, "fixture: no form dinosaur");
        form.setOwnerUuid(f.owner.getUUID());
        h.assertTrue(CreatureBonds.bondOf(form) != null, "fixture: an owned dinosaur outside the form had no bond");
        form.setPlayerControlled(true);
        h.assertTrue(CreatureBonds.bondOf(form) == null, "The full form's body became its rider's creature");

        // one boss set: the core's, which Scary's adds its config list to
        h.assertTrue(BossLikeEntities.is(EntityType.WARDEN) && ScaryBosses.isBoss(EntityType.WARDEN)
                        && ScaryBosses.isBoss(EntityType.ELDER_GUARDIAN) && !ScaryBosses.isBoss(EntityType.COW),
                "Scary's bosses are not the core's set");
        LOGGER.info("R773_SCARY_G_BOND_PASS");
    }

    @GameTest(template = "empty", batch = "scary_g_orders", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theOwnerOrdersHisDinosaursWithTheServersNumbers(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "GOrder");
            int seconds = ScaryMonstersConfig.ORDER_SECONDS.get();
            int disguiseSeconds = ScaryMonstersConfig.DISGUISE_SECONDS.get();
            int most = ScaryMonstersConfig.MAX_DINOSAURS_PER_ORDER.get();
            BlockPos hidingPlace = BlockPos.containing(f.at(4.0D, 0.0D, 0.0D));
            ScaryDinosaurEntity[] another = new ScaryDinosaurEntity[1];
            try {
                ScaryMonstersConfig.ORDER_SECONDS.set(37);
                ScaryMonstersConfig.DISGUISE_SECONDS.set(41);
                ScaryDinosaurEntity small = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                        f.at(2.0D, 0.0D, 0.0D));
                ScaryDinosaurEntity medium = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor",
                        f.at(-2.0D, 0.0D, 0.0D));
                h.assertTrue(CreatureSize.of(small).isBelowMedium() && !CreatureSize.of(medium).isBelowMedium(),
                        "fixture: the hitboxes are not small and medium: " + small.getBbWidth() + "x" + small.getBbHeight()
                                + ", " + medium.getBbWidth() + "x" + medium.getBbHeight());
                CommanderProfile profile = CreatureOrders.profile(DinosaurOrders.PROFILE);
                h.assertTrue(profile != null, "Scary Monsters registered no commander profile");
                for (var order : List.of(CoreOrders.FOLLOW, CoreOrders.STAY, CoreOrders.GO_TO, CoreOrders.ATTACK,
                        CoreOrders.GUARD, CoreOrders.STANCE, CoreOrders.RECALL, CoreOrders.CLEAR, CoreOrders.DISGUISE)) {
                    h.assertTrue(profile.offers(order.getId()), "The dinosaurs' profile lacks " + order.getId());
                }

                // the owner's order runs for the server's time
                OrderResult follow = CreatureOrders.issue(f.owner, small, CoreOrders.FOLLOW.get(), OrderParam.none());
                h.assertTrue(follow.isOrdered(), "The owner could not order his dinosaur to follow: " + follow.refusalKey());
                OrderView view = CreatureOrders.active(small).stream()
                        .filter(order -> order.id().equals(CoreOrders.FOLLOW.getId())).findFirst().orElse(null);
                h.assertTrue(view != null && view.ticksTotal() == 37 * 20 && DinosaurOrders.PROFILE.equals(view.profile()),
                        "Follow did not run for the server's 37 seconds under the dinosaurs' profile: " + view);
                // the owner's default: no time limit (「恐龍指令一般無時間限制」), and the panel then shows no countdown
                h.assertTrue(ScaryMonstersConfig.ORDER_SECONDS.getDefault() == 0
                                && ScaryMonstersConfig.DISGUISE_SECONDS.getDefault() == 0,
                        "Orders have a time limit by default: " + ScaryMonstersConfig.ORDER_SECONDS.getDefault() + ", "
                                + ScaryMonstersConfig.DISGUISE_SECONDS.getDefault());
                ScaryMonstersConfig.ORDER_SECONDS.set(0);
                h.assertTrue(CreatureOrders.issue(f.owner, small, CoreOrders.GUARD.get(), OrderParam.none()).isOrdered(),
                        "fixture: Guard was refused");
                OrderView guard = active(small, CoreOrders.GUARD.getId());
                h.assertTrue(guard != null && guard.isUnlimited(), "Guard with no time limit has one: " + guard);
                h.assertTrue(DinosaurCommand.roster(f.owner).stream().filter(row -> row.entityId() == small.getId())
                                .flatMap(row -> row.orders().stream())
                                .anyMatch(order -> order.id().equals(CoreOrders.GUARD.getId()) && order.unlimited()),
                        "The panel would show a countdown for an order with no time limit");
                ScaryMonstersConfig.ORDER_SECONDS.set(37);

                // nobody orders another's dinosaur, nor the full form's body
                another[0] = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(0.0D, 0.0D, -2.0D));
                another[0].setOwnerUuid(UUID.randomUUID());
                assertRefused(h, CreatureOrders.issue(f.owner, another[0], CoreOrders.FOLLOW.get(), OrderParam.none()),
                        CreatureOrders.REFUSED_NOT_OWNER, "another's dinosaur");
                // ... nor its owner once he no longer has Scary Monsters
                OnlinePlayer standless = f.player("GOrderN", f.at(0.0D, 0.0D, -4.0D));
                another[0].setOwnerUuid(standless.getUUID());
                assertRefused(h, CreatureOrders.issue(standless, another[0], CoreOrders.FOLLOW.get(), OrderParam.none()),
                        CreatureOrders.REFUSED_NOT_OWNER, "an owner without Scary Monsters");
                ScaryDinosaurEntity form = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
                h.assertTrue(form != null, "fixture: no form dinosaur");
                form.moveTo(f.at(0.0D, 0.0D, 2.0D));
                form.setOwnerUuid(f.owner.getUUID());
                form.setPlayerControlled(true);
                assertRefused(h, CreatureOrders.issue(f.owner, form, CoreOrders.FOLLOW.get(), OrderParam.none()),
                        CreatureOrders.REFUSED_NOT_OWNER, "the full form's body");

                // how many at once is the server's
                ScaryMonstersConfig.MAX_DINOSAURS_PER_ORDER.set(1);
                assertRefused(h, CreatureOrders.issue(f.owner, List.of(small, medium), CoreOrders.STAY.get(), OrderParam.none()),
                        CreatureOrders.REFUSED_TOO_MANY, "two dinosaurs over a limit of one");
                ScaryMonstersConfig.MAX_DINOSAURS_PER_ORDER.set(most);

                // only one smaller than medium hides (the core's line: 1.2 wide, 1.8 high)
                f.level.setBlockAndUpdate(hidingPlace, Blocks.STONE.defaultBlockState());
                OrderParam place = OrderParam.block(f.level.dimension(), hidingPlace);
                assertRefused(h, CreatureOrders.issue(f.owner, medium, CoreOrders.DISGUISE.get(), place),
                        CreatureOrders.REFUSED_NOT_FOR_KIND, "a medium dinosaur's disguise");
                OrderResult disguise = CreatureOrders.issue(f.owner, small, CoreOrders.DISGUISE.get(), place);
                h.assertTrue(disguise.isOrdered(), "The small dinosaur could not be ordered to hide: " + disguise.refusalKey());
                OrderView hiding = CreatureOrders.active(small).stream()
                        .filter(order -> order.id().equals(CoreOrders.DISGUISE.getId())).findFirst().orElse(null);
                h.assertTrue(hiding != null && hiding.ticksTotal() == 41 * 20,
                        "The disguise did not run for the server's 41 seconds: " + hiding);
                LOGGER.info("R773_SCARY_G_ORDERS_PASS");
            }
            finally {
                ScaryMonstersConfig.ORDER_SECONDS.set(seconds);
                ScaryMonstersConfig.DISGUISE_SECONDS.set(disguiseSeconds);
                ScaryMonstersConfig.MAX_DINOSAURS_PER_ORDER.set(most);
                f.level.setBlockAndUpdate(hidingPlace, Blocks.AIR.defaultBlockState());
                if (another[0] != null) another[0].discard();
                f.close();
            }
            h.succeed();
        });
    }

    private static void assertRefused(GameTestHelper h, OrderResult result, String reason, String what) {
        h.assertTrue(!result.isOrdered() && (OrderResult.REFUSAL_PREFIX + reason).equals(result.refusalKey()),
                "Not refused (" + reason + ") for " + what + ": ordered " + result.ordered() + ", " + result.refusalKey());
    }

    @GameTest(template = "empty", batch = "scary_g_hide", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theCamouflageSlotHidesASmallDinosaurThatSpringsOnAFoe(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "GHide");
            var server = f.level.getServer();
            boolean pvp = server.isPvpAllowed();
            double cooldown = ScaryMonstersConfig.DISGUISE_COOLDOWN_SECONDS.get();
            BlockPos place = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
            ScaryDinosaurEntity[] another = new ScaryDinosaurEntity[1];
            Runnable restore = () -> {
                server.setPvpAllowed(pvp);
                ScaryMonstersConfig.DISGUISE_COOLDOWN_SECONDS.set(cooldown);
                f.level.setBlockAndUpdate(place, Blocks.AIR.defaultBlockState());
                if (another[0] != null) another[0].discard();
                f.close();
            };
            try {
                server.setPvpAllowed(true);
                // two presses in a row: the order's cooldown (the server's) would refuse the second
                ScaryMonstersConfig.DISGUISE_COOLDOWN_SECONDS.set(0.0D);
                f.level.setBlockAndUpdate(place, Blocks.STONE.defaultBlockState());
                // nearest to the place: another's small dinosaur, then his own medium one, then his small ones
                another[0] = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(3.0D, 0.0D, 1.0D));
                another[0].setOwnerUuid(UUID.randomUUID());
                ScaryDinosaurEntity medium = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor",
                        f.at(4.2D, 0.0D, 0.0D));
                ScaryDinosaurEntity hunter = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                        f.at(1.6D, 0.0D, 0.0D));
                ScaryDinosaurEntity lamp = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "lamp_saur",
                        f.at(3.0D, 0.0D, -1.8D));
                h.assertTrue(hunter.getKind().instinct().active() && !lamp.getKind().instinct().active()
                                && !CreatureDisguise.fits(medium) && CreatureDisguise.fits(hunter) && CreatureDisguise.fits(lamp),
                        "fixture: a hunting and a still small dinosaur and a medium one were not made");
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(place));
                ScaryMonstersService.disguiseDinosaur(f.owner);
                ScaryMonstersService.disguiseDinosaur(f.owner);
                h.assertTrue(placeOf(hunter) != null && place.equals(placeOf(hunter).block())
                                && placeOf(lamp) != null && place.equals(placeOf(lamp).block()),
                        "The camouflage slot did not send his two small dinosaurs, nearest first, into the aimed block: "
                                + placeOf(hunter) + ", " + placeOf(lamp));
                h.assertTrue(placeOf(medium) == null && placeOf(another[0]) == null,
                        "The camouflage slot sent a medium dinosaur or another's into hiding");
                OnlinePlayer[] foe = new OnlinePlayer[1];
                h.startSequence().thenIdle(10).thenExecute(() -> {
                    h.assertTrue(CreatureDisguise.isDisguised(hunter) && CreatureDisguise.isDisguised(lamp),
                            "fixture: the small dinosaurs did not hide");
                    foe[0] = f.player("GHideFoe", f.at(3.0D, 0.0D, 1.6D));
                }).thenIdle(10).thenExecute(() -> {
                    h.assertTrue(!CreatureDisguise.isDisguised(hunter) && !CreatureDisguise.isDisguised(lamp),
                            "A stranger at the hiding place did not spring the disguise");
                    h.assertTrue(hunter.getTarget() == foe[0], "The hunting kind did not go for who sprang it: "
                            + hunter.getTarget());
                    h.assertTrue(lamp.getTarget() == null, "A kind that hunts nothing went for who sprang it: "
                            + lamp.getTarget());
                    LOGGER.info("R773_SCARY_G_HIDE_PASS");
                }).thenExecute(restore).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                restore.run();
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", batch = "scary_g_reveal", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theRevealSlotBringsOutHiddenDinosaursAndOwnOldStones(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "GReveal");
            BlockPos place = BlockPos.containing(f.at(2.0D, 0.0D, 0.0D));
            List<Entity> strays = new java.util.ArrayList<>();
            Runnable restore = () -> {
                f.level.setBlockAndUpdate(place, Blocks.AIR.defaultBlockState());
                for (Entity stray : strays) {
                    stray.getPersistentData().remove(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
                    stray.discard();
                }
                f.close();
            };
            try {
                f.level.setBlockAndUpdate(place, Blocks.STONE.defaultBlockState());
                ScaryDinosaurEntity hider = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                        f.at(1.0D, 0.0D, 0.0D));
                h.assertTrue(CreatureOrders.issue(f.owner, hider, CoreOrders.DISGUISE.get(),
                        OrderParam.block(f.level.dimension(), place)).isOrdered(), "fixture: the small dinosaur could not hide");
                // camouflage stones of an older save: his own, an ownerless one, another's
                ItemEntity own = oldStone(f, null, f.at(-2.0D, 0.0D, 0.0D));
                ItemEntity ownerless = oldStone(f, Util.NIL_UUID, f.at(-2.0D, 0.0D, 2.0D));
                ItemEntity others = oldStone(f, UUID.randomUUID(), f.at(-2.0D, 0.0D, -2.0D));
                strays.add(others);
                UUID ownId = stoneDinosaur(own);
                UUID ownerlessId = stoneDinosaur(ownerless);
                h.startSequence().thenIdle(5).thenExecute(() -> {
                    h.assertTrue(CreatureDisguise.isDisguised(hider), "fixture: the small dinosaur did not hide");
                    int revealed = ScaryMonstersService.revealDinosaurs(f.owner);
                    h.assertTrue(!CreatureDisguise.isDisguised(hider) && CreatureDisguise.hidingPlace(hider) == null,
                            "The reveal slot did not bring the hidden dinosaur out");
                    Entity ownBack = f.level.getEntity(ownId);
                    Entity ownerlessBack = f.level.getEntity(ownerlessId);
                    if (ownerlessBack != null) strays.add(ownerlessBack);
                    h.assertTrue(ownBack instanceof ScaryDinosaurEntity && own.isRemoved()
                                    && ownerlessBack instanceof ScaryDinosaurEntity && ownerless.isRemoved(),
                            "His own or an ownerless old stone did not turn back: " + ownBack + ", " + ownerlessBack);
                    h.assertTrue(!others.isRemoved() && others.getPersistentData().contains(ScaryDinosaurEntity.CAMOUFLAGE_TAG),
                            "Another's old stone turned back at his reveal");
                    h.assertTrue(revealed == 3, "The reveal did not count 3 (1 hidden, 2 stones): " + revealed);
                    LOGGER.info("R773_SCARY_G_REVEAL_PASS");
                }).thenExecute(restore).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                restore.run();
                throw failure;
            }
        });
    }

    @Nullable
    private static CreatureDisguise.HidingPlace placeOf(ScaryDinosaurEntity dinosaur) {
        return CreatureDisguise.hidingPlace(dinosaur);
    }

    /** An older save's camouflage stone; {@code owner} null keeps the fixture's owner, NIL_UUID leaves it ownerless. */
    private static ItemEntity oldStone(Fixture f, @Nullable UUID owner, Vec3 at) {
        ScaryDinosaurEntity dinosaur = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", at);
        if (owner != null) dinosaur.setOwnerUuid(Util.NIL_UUID.equals(owner) ? null : owner);
        ItemEntity stone = ScaryOwnerDeathGameTests.oldSaveStone(dinosaur);
        stone.setNoGravity(true);
        return stone;
    }

    private static UUID stoneDinosaur(ItemEntity stone) {
        return stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG).getUUID("UUID");
    }

    @GameTest(template = "empty", batch = "scary_g_panel", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theOrderPanelListsHisDinosaursAndOrdersThoseHePicks(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "GPanel");
            BlockPos point = BlockPos.containing(f.at(5.0D, -1.0D, 0.0D));
            ScaryDinosaurEntity[] strays = new ScaryDinosaurEntity[2];
            int seconds = ScaryMonstersConfig.ORDER_SECONDS.get();
            try {
                // the owner's default, whatever an earlier config file of the test server says
                ScaryMonstersConfig.ORDER_SECONDS.set(0);
                ScaryDinosaurEntity near = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                        f.at(1.5D, 0.0D, 1.5D));
                ScaryDinosaurEntity far = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor", f.at(-6.0D, 0.0D, 0.0D));
                near.setHealth(near.getMaxHealth() - 1.0F);
                strays[0] = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(0.0D, 0.0D, -2.0D));
                strays[0].setOwnerUuid(UUID.randomUUID());
                strays[1] = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
                h.assertTrue(strays[1] != null, "fixture: no form dinosaur");
                strays[1].moveTo(f.at(-3.0D, 0.0D, 3.0D));
                strays[1].setNoGravity(true);
                strays[1].setOwnerUuid(f.owner.getUUID());
                strays[1].setPlayerControlled(true);
                h.assertTrue(f.level.addFreshEntity(strays[1]), "fixture: the form dinosaur was not added");

                // his own dinosaurs he may order, nearest first; another's and the full form's body are not his to order
                List<DinosaurCommand.Row> rows = DinosaurCommand.roster(f.owner);
                h.assertTrue(rows.stream().map(DinosaurCommand.Row::entityId).toList().equals(List.of(near.getId(), far.getId())),
                        "The panel did not list exactly his two dinosaurs, nearest first: " + rows);
                DinosaurCommand.Row first = rows.getFirst();
                h.assertTrue(first.kind().equals(near.getKind().id()) && "small".equals(first.size())
                                && first.health() == near.getHealth() && first.maxHealth() == near.getMaxHealth()
                                && !first.hidden() && first.orders().isEmpty(),
                        "The panel's row does not describe the dinosaur: " + first);

                // the stance from the panel, for those he picked that are his
                OrderResult stance = DinosaurCommand.order(f.owner, List.of(near.getId(), far.getId(), strays[0].getId(),
                        strays[1].getId()), CoreOrders.STANCE.getId(), "defensive");
                h.assertTrue(stance.isOrdered() && stance.ordered() == 2, "The panel's stance did not reach his two dinosaurs: "
                        + stance.ordered() + ", " + stance.refusalKey());
                h.assertTrue(CreatureBonds.stanceOf(near) == Stance.DEFENSIVE && CreatureBonds.stanceOf(far) == Stance.DEFENSIVE
                                && CreatureOrders.active(strays[0]).isEmpty() && CreatureOrders.active(strays[1]).isEmpty(),
                        "The stance did not hold on his dinosaurs, or reached another's or the form's body");
                h.assertTrue(DinosaurCommand.roster(f.owner).getFirst().orders().stream().anyMatch(order ->
                                order.id().equals(CoreOrders.STANCE.getId()) && "defensive".equals(order.mode())
                                        && order.unlimited()),
                        "The panel does not show the stance it gave");
                assertRefused(h, DinosaurCommand.order(f.owner, List.of(near.getId()), CoreOrders.STANCE.getId(), "furious"),
                        CreatureOrders.REFUSED_BAD_PARAM, "a stance there is none of");

                // Attack: what he aims at
                Cow target = f.mob(EntityType.COW, f.at(0.0D, 0.0D, 4.0D));
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
                h.assertTrue(DinosaurCommand.order(f.owner, List.of(near.getId()), CoreOrders.ATTACK.getId(), "").isOrdered(),
                        "The panel could not order an attack on what he aims at");
                OrderView attack = active(near, CoreOrders.ATTACK.getId());
                h.assertTrue(attack != null && target.getUUID().equals(attack.param().entityId()),
                        "The attack is not on what he aimed at: " + attack);
                // Go to: the top of the block he aims at
                f.level.setBlockAndUpdate(point, Blocks.STONE.defaultBlockState());
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(point));
                h.assertTrue(DinosaurCommand.order(f.owner, List.of(far.getId()), CoreOrders.GO_TO.getId(), "").isOrdered(),
                        "The panel could not send a dinosaur where he aims");
                OrderView goTo = active(far, CoreOrders.GO_TO.getId());
                h.assertTrue(goTo != null && Vec3.atBottomCenterOf(point.above()).equals(goTo.param().position()),
                        "Go to is not to the top of the block he aimed at: " + goTo);
                // nothing aimed at, an order not offered, nobody of his
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.at(0.0D, 60.0D, 0.0D));
                assertRefusedKey(h, DinosaurCommand.order(f.owner, List.of(far.getId()), CoreOrders.ATTACK.getId(), ""),
                        DinosaurCommand.NO_AIM, "an attack aimed at nothing");
                assertRefused(h, DinosaurCommand.order(f.owner, List.of(near.getId()), ScaryMonstersAddon.id("fly"), ""),
                        CreatureOrders.REFUSED_NOT_IN_PROFILE, "an order there is none of");
                assertRefused(h, DinosaurCommand.order(f.owner, List.of(strays[0].getId()), CoreOrders.FOLLOW.getId(), ""),
                        CreatureOrders.REFUSED_NO_CREATURE, "only another's dinosaur");

                // the panel's messages travel whole
                RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
                List<DinosaurCommand.Row> roster = DinosaurCommand.roster(f.owner);
                DinosaurRosterPayload.STREAM_CODEC.encode(buffer, new DinosaurRosterPayload(roster));
                h.assertTrue(DinosaurRosterPayload.STREAM_CODEC.decode(buffer).rows().equals(roster),
                        "The roster changed on its way to the client: " + roster);
                DinosaurOrderPayload sent = new DinosaurOrderPayload(List.of(near.getId(), far.getId()),
                        CoreOrders.STANCE.getId(), "aggressive");
                DinosaurOrderPayload.STREAM_CODEC.encode(buffer, sent);
                h.assertTrue(DinosaurOrderPayload.STREAM_CODEC.decode(buffer).equals(sent),
                        "The panel's order changed on its way to the server");
                LOGGER.info("R773_SCARY_G_PANEL_PASS");
            }
            finally {
                ScaryMonstersConfig.ORDER_SECONDS.set(seconds);
                for (ScaryDinosaurEntity stray : strays) if (stray != null) stray.discard();
                f.level.setBlockAndUpdate(point, Blocks.AIR.defaultBlockState());
                f.close();
            }
            h.succeed();
        });
    }

    @Nullable
    private static OrderView active(ScaryDinosaurEntity dinosaur, ResourceLocation order) {
        return CreatureOrders.active(dinosaur).stream().filter(view -> view.id().equals(order)).findFirst().orElse(null);
    }

    private static void assertRefusedKey(GameTestHelper h, OrderResult result, String key, String what) {
        h.assertTrue(!result.isOrdered() && key.equals(result.refusalKey()),
                "Not refused (" + key + ") for " + what + ": ordered " + result.ordered() + ", " + result.refusalKey());
    }
}
