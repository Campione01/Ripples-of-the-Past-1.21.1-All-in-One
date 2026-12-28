package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.VariantHolder;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Markings;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;

@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class ResetGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;

    private ResetGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihResetOrbit", timeoutTicks = 40)
    public static void resetOrbitRestoresGravity(GameTestHelper helper) {
        List<Entity> made = new ArrayList<>();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = start(scene);
            owner.setNoGravity(false);
            Pig pig = wild(scene, EntityType.PIG, made);
            Pig floating = wild(scene, EntityType.PIG, made);
            floating.setNoGravity(true);
            int start = CriticalPointService.END_TICK - ResetOrbit.DURATION;
            tick(scene, start - 1);
            helper.assertTrue(!pig.isNoGravity(), "Gravity disappeared before the orbit");
            tick(scene, start);
            Vec3 delta = pig.position().subtract(owner.position());
            Vec3 motion = pig.getDeltaMovement();
            helper.assertTrue(pig.isNoGravity() && owner.isNoGravity() && motion.y > 0
                            && delta.x * motion.z - delta.z * motion.x > 0,
                    "The crossing must lift the user and give a nearby mob a tangential velocity");
            helper.assertTrue(EntityType.WITHER.is(ResetOrbit.IMMUNE) && EntityType.ENDER_DRAGON.is(ResetOrbit.IMMUNE),
                    "The default reset exclusion tag must protect both bosses");
            CompoundTag during = pig.saveWithoutId(new CompoundTag());
            during.remove("UUID");
            Pig reloaded = EntityType.PIG.create(scene.level);
            reloaded.load(during);
            made.add(reloaded);
            helper.assertTrue(scene.level.addFreshEntity(reloaded) && !reloaded.isNoGravity(),
                    "A saved orbit must not leave a reloaded mob weightless");
            tick(scene, CriticalPointService.END_TICK);
            helper.assertTrue(!pig.isNoGravity() && !owner.isNoGravity() && floating.isNoGravity()
                            && pig.getDeltaMovement().lengthSqr() == 0.0D,
                    "The cut must stop the orbit and restore each original gravity flag");
        }
        finally {
            made.forEach(Entity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihResetMonsters", timeoutTicks = 40)
    public static void resetConvertsHuskAndStray(GameTestHelper helper) {
        List<Entity> made = new ArrayList<>();
        try (Scene scene = new Scene(helper)) {
            start(scene);
            // first in line: the others are turned all the same
            Husk faulty = wild(scene, new FaultyHusk(scene.level), made);
            Husk husk = wild(scene, EntityType.HUSK, made);
            Stray stray = wild(scene, EntityType.STRAY, made);
            husk.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            husk.setHealth(9.0F);
            tick(scene, CriticalPointService.END_TICK - 1);
            helper.assertTrue(husk.isAlive() && stray.isAlive(), "The old mobs must survive until the cut");
            tick(scene, CriticalPointService.END_TICK);
            var zombies = scene.level.getEntities(EntityType.ZOMBIE, husk.getBoundingBox(), Entity::isAlive);
            var skeletons = scene.level.getEntities(EntityType.SKELETON, stray.getBoundingBox(), Entity::isAlive);
            made.addAll(zombies);
            made.addAll(skeletons);
            helper.assertTrue(husk.isRemoved() && zombies.size() == 1 && stray.isRemoved() && skeletons.size() == 1,
                    "At the crossing a husk must become one zombie and a stray one skeleton");
            helper.assertTrue(faulty.isAlive() && !faulty.isRemoved(), "A husk that cannot be saved must stay a husk");
            var zombie = zombies.getFirst();
            helper.assertTrue(zombie.getHealth() == 9.0F && zombie.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                            && zombie.isNoAi() && !zombie.isNoGravity(),
                    "Conversion must retain health, equipment and NoAI without leaking the orbit");
        }
        finally {
            made.forEach(Entity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihResetLooks", timeoutTicks = 40)
    public static void resetReshufflesVillagesAndWildlife(GameTestHelper helper) {
        List<Entity> made = new ArrayList<>();
        try (Scene scene = new Scene(helper)) {
            start(scene);
            Villager villager = wild(scene, EntityType.VILLAGER, made);
            VillagerData before = villager.getVillagerData().setProfession(VillagerProfession.FARMER).setLevel(2);
            villager.setVillagerData(before);
            villager.setVillagerXp(25);
            MerchantOffers offers = villager.getOffers();
            Sheep sheep = wild(scene, EntityType.SHEEP, made);
            DyeColor fleece = sheep.getColor();
            Horse horse = wild(scene, EntityType.HORSE, made);
            Markings markings = horse.getMarkings();
            List<VariantHolder<?>> animals = List.of(horse, wild(scene, EntityType.CAT, made),
                    wild(scene, EntityType.WOLF, made), wild(scene, EntityType.RABBIT, made),
                    wild(scene, EntityType.FOX, made), wild(scene, EntityType.PARROT, made),
                    wild(scene, EntityType.LLAMA, made), wild(scene, EntityType.AXOLOTL, made),
                    wild(scene, EntityType.FROG, made));
            var looks = animals.stream().map(VariantHolder::getVariant).toList();
            tick(scene, CriticalPointService.END_TICK - 1);
            tick(scene, CriticalPointService.END_TICK);
            VillagerData after = villager.getVillagerData();
            helper.assertTrue(after.getProfession() != before.getProfession() && after.getType() != before.getType()
                            && after.getLevel() == 2 && villager.getVillagerXp() == 25 && villager.getOffers() == offers,
                    "The reset must change profession and biome while keeping earned trades and experience");
            helper.assertTrue(sheep.getColor() != fleece && horse.getMarkings() != markings,
                    "The reset must change fleece and horse markings");
            for (int i = 0; i < animals.size(); i++) {
                helper.assertTrue(!animals.get(i).getVariant().equals(looks.get(i)),
                        "The reset did not change the variant of " + animals.get(i));
            }
        }
        finally {
            made.forEach(Entity::discard);
        }
        helper.succeed();
    }

    private static ServerPlayer start(Scene scene) {
        ServerPlayer owner = scene.madeInHeaven("orbit-owner");
        TimeAccelerationState climb = new TimeAccelerationState();
        climb.beginMergedClimb(owner.getUUID());
        UniverseResetService.onClimbEnd(owner, climb);
        scene.helper.assertTrue(scene.data.criticalInProgress(), "The merged climb must reach the crossing");
        return owner;
    }

    private static void tick(Scene scene, int elapsed) {
        scene.data.criticalElapsed = elapsed - 1;
        scene.data.criticalLastTick = scene.server.getTickCount() - 1;
        UniverseResetService.tick(scene.server);
    }

    // GameTestHelper.spawn marks a mob persistent, which deliberately exempts it from a reroll.
    private static <T extends Mob> T wild(Scene scene, EntityType<T> type, List<Entity> made) {
        T mob = type.create(scene.level);
        scene.helper.assertTrue(mob != null, "Cannot create " + type);
        return wild(scene, mob, made);
    }

    private static <T extends Mob> T wild(Scene scene, T mob, List<Entity> made) {
        Vec3 at = scene.helper.absoluteVec(new Vec3(3.5D + made.size() % 4, 2.0D, 1.5D + made.size() / 4));
        mob.moveTo(at.x, at.y, at.z);
        mob.setNoAi(true);
        made.add(mob);
        scene.helper.assertTrue(scene.level.addFreshEntity(mob), "Cannot spawn " + mob.getType());
        return mob;
    }

    /** Stands for another mod's creature with a fault of its own. */
    private static final class FaultyHusk extends Husk {
        FaultyHusk(Level level) {
            super(EntityType.HUSK, level);
        }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {
            throw new IllegalStateException("this husk cannot be written");
        }
    }
}
