package rotp.addons.twoh.overwrite.growth;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.FrogVariant;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GrowthOverwriteGameTests {
    private static final BlockPos TEST_POS = new BlockPos(2, 2, 2);

    private GrowthOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohGrowth")
    public static void limits36GrowthStages(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var cow = helper.spawn(EntityType.COW, TEST_POS);
        helper.assertTrue(!GrowthOverwrite.canApply(cow, "adult"), "Adult cow was offered adult");
        helper.assertTrue(GrowthOverwrite.apply(author, cow, "baby") == cow && cow.isBaby()
                && cow.getAge() == AgeableMob.BABY_START_AGE,
                "Cow did not reset to a newborn");
        helper.assertTrue(GrowthOverwrite.apply(author, cow, "baby") == null, "Baby cow was offered baby");

        checkVillager(helper, author);
        checkEquines(helper, author);
        checkHostileMobs(helper, author);
        checkFrogs(helper, author);
        checkRefusals(helper, author);

        helper.runAfterDelay(2, () -> {
            helper.assertTrue(cow.getAge() > AgeableMob.BABY_START_AGE && cow.isBaby(), "Newborn cow did not age naturally");
            helper.assertTrue(GrowthOverwrite.apply(author, cow, "adult") == cow && !cow.isBaby() && cow.getAge() == 0,
                    "Cow did not mature");
            helper.succeed();
        });
    }

    private static void checkVillager(GameTestHelper helper, ServerPlayer author) {
        var villager = helper.spawn(EntityType.VILLAGER, TEST_POS);
        TwohTestIsolation.of(helper).guard(villager);
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
        villager.setVillagerXp(7);
        var offer = new MerchantOffer(new ItemCost(Items.WHEAT, 3), new ItemStack(Items.EMERALD), 9, 2, 0.05F);
        offer.increaseUses();
        var offers = new MerchantOffers();
        offers.add(offer);
        villager.setOffers(offers);

        helper.assertTrue(GrowthOverwrite.apply(author, villager, "baby") == villager && villager.isBaby(),
                "Villager did not become a baby");
        helper.assertTrue(GrowthOverwrite.apply(author, villager, "adult") == villager
                && villager.getVillagerData().getProfession() == VillagerProfession.FARMER
                && villager.getVillagerXp() == 7 && villager.getOffers().getFirst() == offer && offer.getUses() == 1,
                "Villager lost profession, trade data or experience");
    }

    private static void checkEquines(GameTestHelper helper, ServerPlayer author) {
        var level = helper.getLevel();
        var horse = helper.spawn(EntityType.HORSE, TEST_POS);
        horse.getInventory().setItem(0, new ItemStack(Items.SADDLE));
        horse.setBodyArmorItem(new ItemStack(Items.IRON_HORSE_ARMOR));
        horse.setOwnerUUID(author.getUUID());
        horse.setTamed(true);
        helper.assertTrue(author.startRiding(horse, true), "Could not mount the test horse");

        Consumer<EntityJoinLevelEvent> denyArmor = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof ItemEntity item
                    && item.getItem().is(Items.IRON_HORSE_ARMOR) && item.position().distanceToSqr(horse.position()) < 1) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(denyArmor);
        try {
            helper.assertTrue(GrowthOverwrite.apply(author, horse, "baby") == null && !horse.isBaby()
                    && author.getVehicle() == horse && horse.isSaddled()
                    && horse.getBodyArmorItem().is(Items.IRON_HORSE_ARMOR)
                    && drops(helper, horse, Items.SADDLE) == 0, "Spawn veto lost or duplicated mounted gear");
        } finally {
            NeoForge.EVENT_BUS.unregister(denyArmor);
        }

        helper.assertTrue(GrowthOverwrite.apply(author, horse, "baby") == horse && horse.isBaby()
                && author.getVehicle() == null && !horse.isSaddled() && horse.getBodyArmorItem().isEmpty()
                && horse.isTamed() && author.getUUID().equals(horse.getOwnerUUID())
                && drops(helper, horse, Items.SADDLE) == 1 && drops(helper, horse, Items.IRON_HORSE_ARMOR) == 1,
                "Horse did not dismount and drop exactly one of each gear item while retaining its owner");

        var llama = EntityType.LLAMA.create(level);
        helper.assertTrue(llama != null, "Could not create the test llama");
        llama.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(TEST_POS)));
        llama.finalizeSpawn(level, level.getCurrentDifficultyAt(llama.blockPosition()), MobSpawnType.COMMAND, null);
        helper.assertTrue(level.addFreshEntity(llama), "Could not spawn the test llama");
        helper.assertTrue(llama.getSlot(499).set(new ItemStack(Items.CHEST)) && llama.hasChest(),
                "Could not chest the test llama");
        llama.getInventory().setItem(1, new ItemStack(Items.HAY_BLOCK, 7));
        helper.assertTrue(GrowthOverwrite.apply(author, llama, "baby") == llama && llama.isBaby()
                && !llama.hasChest() && llama.getInventory().getContainerSize() == 1
                && drops(helper, llama, Items.CHEST) == 1 && drops(helper, llama, Items.HAY_BLOCK) == 7,
                "Llama did not drop its chest and all seven items in it");
    }

    private static int drops(GameTestHelper helper, Mob target, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(target.position(), 2, 2, 2))
                .stream().filter(drop -> drop.getItem().is(item)).mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static void checkHostileMobs(GameTestHelper helper, ServerPlayer author) {
        for (EntityType<? extends Mob> type : List.of(EntityType.ZOMBIE, EntityType.DROWNED, EntityType.HUSK,
                EntityType.ZOMBIE_VILLAGER, EntityType.ZOMBIFIED_PIGLIN, EntityType.PIGLIN, EntityType.ZOGLIN)) {
            Mob mob = helper.spawn(type, TEST_POS);
            boolean wasBaby = mob.isBaby();
            double originalAttack = type == EntityType.ZOGLIN ? mob.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) : 0;
            String firstStage = wasBaby ? "adult" : "baby";
            String secondStage = wasBaby ? "baby" : "adult";
            helper.assertTrue(GrowthOverwrite.apply(author, mob, firstStage) == mob && mob.isBaby() != wasBaby,
                    "Native baby setter did not change stage for " + type);
            helper.assertTrue(GrowthOverwrite.apply(author, mob, secondStage) == mob && mob.isBaby() == wasBaby,
                    "Native baby setter did not restore stage for " + type);
            if (type == EntityType.ZOGLIN && !wasBaby) {
                helper.assertTrue(mob.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == originalAttack,
                        "Adult zoglin retained the baby's attack damage");
            }
        }
    }

    private static void checkFrogs(GameTestHelper helper, ServerPlayer author) {
        var frog = helper.spawn(EntityType.FROG, TEST_POS);
        var variant = BuiltInRegistries.FROG_VARIANT.getHolderOrThrow(FrogVariant.WARM);
        var leashHolder = helper.spawn(EntityType.SHEEP, TEST_POS);
        frog.setVariant(variant);
        frog.setLeashedTo(leashHolder, false);
        frog.setCustomName(Component.literal("Growth frog fixture"));
        frog.setCustomNameVisible(true);
        helper.assertTrue(!GrowthOverwrite.canApply(frog, "adult"), "Frog was offered adult");
        var young = GrowthOverwrite.apply(author, frog, "baby");
        helper.assertTrue(young instanceof Tadpole tadpole && frog.isRemoved() && tadpole.isPersistenceRequired()
                && tadpole.getLeashHolder() == leashHolder && tadpole.getCustomName().equals(frog.getCustomName())
                && tadpole.isCustomNameVisible() && !GrowthOverwrite.canApply(tadpole, "baby"),
                "Frog regression lost name, leash, persistence or stage");
        var adult = GrowthOverwrite.apply(author, young, "adult");
        helper.assertTrue(adult instanceof Frog grown && young.isRemoved() && grown.getVariant().equals(variant)
                && grown.getLeashHolder() == leashHolder && grown.isPersistenceRequired()
                && grown.getCustomName().equals(frog.getCustomName()) && grown.isCustomNameVisible(),
                "Tadpole maturation lost name, leash, persistence or frog variant");

        var natural = (Tadpole) GrowthOverwrite.apply(author, adult, "baby");
        var age = new CompoundTag();
        age.putInt("Age", Tadpole.ticksToBeFrog);
        natural.loadFromBucketTag(age);
        helper.assertTrue(natural.isRemoved() && helper.getLevel()
                .getEntitiesOfClass(Frog.class, AABB.ofSize(natural.position(), 2, 2, 2)).stream()
                .anyMatch(grown -> grown.getVariant().equals(variant) && grown.getLeashHolder() == leashHolder),
                "Vanilla natural maturation lost the reverted frog's variant or leash");

        // The flag itself is not TWOH's to write, so a frog that came with NoAI gets a tadpole that has no goals.
        var still = helper.spawn(EntityType.FROG, TEST_POS);
        var noAi = new CompoundTag();
        noAi.putBoolean("NoAI", true);
        still.readAdditionalSaveData(noAi);
        helper.assertTrue(still.isNoAi(), "The NoAI frog fixture is not NoAI");
        var stillYoung = GrowthOverwrite.apply(author, still, "baby");
        var ordinary = GrowthOverwrite.apply(author, helper.spawn(EntityType.FROG, TEST_POS), "baby");
        helper.assertTrue(stillYoung instanceof Tadpole && ordinary instanceof Tadpole,
                "Frogs did not revert to tadpoles: " + stillYoung + " " + ordinary);
        // Joining the level adds a goal of its own to both, so the native goals are told by the difference.
        int quiet = ((Tadpole) stillYoung).goalSelector.getAvailableGoals().size();
        int active = ((Tadpole) ordinary).goalSelector.getAvailableGoals().size();
        helper.assertTrue(quiet < active,
                "A NoAI frog's tadpole kept its goals: " + quiet + " goals against " + active + " of an ordinary tadpole");
    }

    private static void checkRefusals(GameTestHelper helper, ServerPlayer author) {
        // Give a known boss a working setter so this tests the boss gate independently.
        var boss = new WitherBoss(EntityType.WITHER, helper.getLevel()) {
            private boolean baby;

            @Override
            public boolean isBaby() { return baby; }

            @Override
            public void setBaby(boolean baby) { this.baby = baby; }
        };
        var skeleton = helper.spawn(EntityType.SKELETON, TEST_POS);
        var noOp = new Zombie(EntityType.ZOMBIE, helper.getLevel()) {
            @Override
            public void setBaby(boolean baby) {}
        };
        helper.assertTrue(!GrowthOverwrite.canApply(boss, "baby") && GrowthOverwrite.apply(author, boss, "baby") == null,
                "Boss was offered growth");
        helper.assertTrue(!GrowthOverwrite.canApply(author, "baby") && GrowthOverwrite.apply(author, author, "baby") == null,
                "Player was offered growth");
        helper.assertTrue(!GrowthOverwrite.canApply(skeleton, "baby"), "Mob with the base no-op setter was offered growth");
        helper.assertTrue(GrowthOverwrite.canApply(noOp, "baby") && GrowthOverwrite.apply(author, noOp, "baby") == null
                && !noOp.isBaby(), "A mod-style setter that failed its postcondition reported success");
    }
}
