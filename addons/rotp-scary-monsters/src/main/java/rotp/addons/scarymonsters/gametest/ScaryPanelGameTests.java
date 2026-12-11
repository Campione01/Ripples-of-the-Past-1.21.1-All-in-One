package rotp.addons.scarymonsters.gametest;

import java.util.List;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerSettings;
import rotp.core.api.creature.OrderResult;

/**
 * Phase Q (design 0.6.8, core a86d1680): the dinosaur's own panel on the core's follower panels - its owner's right
 * click opens it, its pack has its kind's slots for its size, its orders fit it, its standing settings are the core's,
 * and what it carries falls where it turns back. A container source keeps its contents in itself.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryPanelGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;
    private static final ResourceLocation FOLLOWER_MENU = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "follower");

    private ScaryPanelGameTests() {}

    @GameTest(template = "empty", batch = "scary_q_open", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theOwnersClickOpensHisDinosaursPanelWithItsKindsPack(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "QOpen");
            ScaryDinosaurEntity form = null;
            try {
                ScaryDinosaurEntity small = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                        f.at(2.0D, 0.0D, 0.0D));
                ScaryDinosaurEntity medium = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor",
                        f.at(-2.0D, 0.0D, 0.0D));
                int slots = medium.getKind().profile().backpackSlots(ScaryDinosaurType.MEDIUM);
                h.assertTrue(slots > 0 && small.getKind().profile().backpackSlots(ScaryDinosaurType.SMALL) == 0,
                        "fixture: the utahraptor carries nothing, or the compsognathus does");
                h.assertTrue(CreatureBackpacks.slots(small) == 0 && CreatureBackpacks.slots(medium) == (slots + 8) / 9 * 9,
                        "The packs are not the kinds' slots for their size: " + CreatureBackpacks.slots(small) + ", "
                                + CreatureBackpacks.slots(medium));
                // its owner's plain right-click with an empty hand opens its panel; nobody else's does
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                f.owner.interactOn(medium, InteractionHand.MAIN_HAND);
                h.assertTrue(f.owner.containerMenu != f.owner.inventoryMenu
                                && FOLLOWER_MENU.equals(BuiltInRegistries.MENU.getKey(f.owner.containerMenu.getType())),
                        "The owner's click did not open his dinosaur's panel");
                f.owner.closeContainer();
                // core 4023ef42: Scary Monsters commands followers (its user's Followers page), and each row opens its page
                h.assertTrue(CreaturePanels.isCommandingStand(ScaryMonstersAddon.SCARY_MONSTERS.getId()),
                        "Scary Monsters is not a commanding Stand: its user sees no Followers page");
                h.assertTrue(CreaturePanels.rowOf(f.owner, medium).page(), "The dinosaur's row has no page to open");
                OnlinePlayer stranger = f.player("QOpenS", f.at(0.0D, 0.0D, 2.0D));
                stranger.interactOn(medium, InteractionHand.MAIN_HAND);
                h.assertTrue(stranger.containerMenu == stranger.inventoryMenu, "Another player's click opened the panel");
                // the full form's body is its rider's: no panel of its own, nothing to carry
                form = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
                h.assertTrue(form != null, "fixture: no form dinosaur");
                form.moveTo(f.at(0.0D, 0.0D, -2.0D));
                form.setOwnerUuid(f.owner.getUUID());
                form.setPlayerControlled(true);
                h.assertTrue(!CreaturePanels.opensOnClick(form, false, true) && CreatureBackpacks.slots(form) == 0,
                        "The full form's body opens a panel or carries a pack");
                LOGGER.info("R773_SCARY_Q_OPEN_PASS");
            }
            finally {
                if (form != null) form.discard();
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_q_orders", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aDinosaursOrdersAndSettingsFitIt(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "QOrders");
            try {
                ScaryDinosaurEntity small = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                        f.at(2.0D, 0.0D, 0.0D));
                ScaryDinosaurEntity medium = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor",
                        f.at(-2.0D, 0.0D, 0.0D));
                CommanderProfile profile = CreatureOrders.profile(DinosaurOrders.PROFILE);
                h.assertTrue(profile != null, "fixture: no dinosaur profile");
                List<ResourceLocation> forSmall = profile.ordersFor(f.owner, small);
                List<ResourceLocation> forMedium = profile.ordersFor(f.owner, medium);
                // the coordinator: Hunt tracks a player and attacks; only the small class hides (owner: 「比中型小」)
                h.assertTrue(forSmall.contains(CoreOrders.HUNT.getId()) && forMedium.contains(CoreOrders.HUNT.getId())
                                && forSmall.contains(CoreOrders.FOLLOW.getId()) && forMedium.contains(CoreOrders.GUARD.getId()),
                        "The dinosaurs are not offered the core's orders with Hunt: " + forSmall + " / " + forMedium);
                h.assertTrue(forSmall.contains(CoreOrders.DISGUISE.getId()) && !forMedium.contains(CoreOrders.DISGUISE.getId()),
                        "Disguise is not offered to the small class alone: " + forSmall + " / " + forMedium);
                // the standing settings: follow, fight, pick up (a dinosaur with a pack)
                OrderResult packless = CreaturePanels.setSettings(f.owner, List.of(small), true, FollowerMode.PICKUP);
                h.assertTrue(!packless.isOrdered()
                                && (OrderResult.REFUSAL_PREFIX + CreaturePanels.REFUSED_NO_BACKPACK).equals(packless.refusalKey()),
                        "A dinosaur without a pack was set to pick up: " + packless.refusalKey());
                OrderResult pickup = CreaturePanels.setSettings(f.owner, List.of(medium), true, FollowerMode.PICKUP);
                OrderResult fight = CreaturePanels.setSettings(f.owner, List.of(small), true, FollowerMode.FIGHT);
                FollowerSettings mediumSettings = FollowerSettings.existing(medium);
                FollowerSettings smallSettings = FollowerSettings.existing(small);
                h.assertTrue(pickup.isOrdered() && fight.isOrdered() && mediumSettings != null && mediumSettings.follow()
                                && mediumSettings.mode() == FollowerMode.PICKUP && smallSettings != null
                                && smallSettings.mode() == FollowerMode.FIGHT
                                && DinosaurOrders.PROFILE.equals(mediumSettings.profile()),
                        "The owner could not set his dinosaurs to follow and fight or pick up: " + pickup.refusalKey() + ", "
                                + fight.refusalKey());
                LOGGER.info("R773_SCARY_Q_ORDERS_PASS");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_q_pack", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void whatADinosaurCarriesFallsWhereItTurnsBackAndAChestKeepsItsOwn(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "QPack");
            BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
            try {
                ScaryDinosaurEntity medium = ScaryInstinctGameTests.made(f, EntityType.COW, "utahraptor",
                        f.at(-2.0D, 0.0D, 0.0D));
                h.assertTrue(CreatureBackpacks.slots(medium) > 0, "The utahraptor has no pack to carry anything in");
                CreatureBackpacks.items(medium).setItem(0, new ItemStack(Items.DIAMOND, 3));
                Vec3 where = medium.position();
                h.assertTrue(ScaryMonstersService.cureDinosaur(medium) && medium.isRemoved(),
                        "fixture: the dinosaur did not turn back");
                List<ItemEntity> dropped = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(2.0D),
                        item -> item.getItem().is(Items.DIAMOND));
                h.assertTrue(dropped.stream().mapToInt(item -> item.getItem().getCount()).sum() == 3,
                        "What the dinosaur carried did not fall where it turned back");
                dropped.forEach(ItemEntity::discard);

                // a chest's own contents are its pack: the core's pack would copy them
                f.level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
                ((ChestBlockEntity) f.level.getBlockEntity(pos)).setItem(0, new ItemStack(Items.EMERALD, 2));
                ScaryMakeDinosaurGameTests.aim(f, Vec3.atCenterOf(pos));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == ScaryMonstersService.Made.OBJECT,
                        "fixture: the chest was not taken");
                ScaryDinosaurEntity chest = ScaryMakeDinosaurGameTests.onlyDinosaur(f);
                CompoundTag saved = new CompoundTag();
                h.assertTrue(chest.saveAsPassenger(saved), "fixture: the chest dinosaur could not be saved");
                var reloaded = EntityType.create(saved, f.level).orElse(null);
                h.assertTrue(chest.sourceClasses().contains(SourceClass.CONTAINER) && CreatureBackpacks.slots(chest) == 0
                                && reloaded instanceof ScaryDinosaurEntity copy
                                && copy.sourceClasses().contains(SourceClass.CONTAINER),
                        "A chest dinosaur got the core's pack, or forgot its source was a container: " + chest.sourceClasses());
                LOGGER.info("R773_SCARY_Q_PACK_PASS");
            }
            finally {
                f.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                f.close();
            }
            h.succeed();
        });
    }
}
