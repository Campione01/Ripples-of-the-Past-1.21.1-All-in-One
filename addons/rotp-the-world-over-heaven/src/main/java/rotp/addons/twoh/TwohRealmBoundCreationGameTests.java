package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.overwrite.OverwriteCost.FormKind;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmBoundCreationGameTests {
    private TwohRealmBoundCreationGameTests() {}

    @GameTest(template = "empty", batch = "twoh_realm_bound_creation")
    public static void realmConvertedCreatureGivesNoLootExperienceOrSouls(GameTestHelper helper) throws IOException {
        try (var scene = new Scene(helper)) {
            var cow = (LivingEntity) scene.convert(EntityType.COW, false, 3).representation();
            var control = (LivingEntity) scene.convert(EntityType.COW, true, 6).representation();
            helper.assertTrue(TwohSoulEnergy.realmBinding(cow).filter(scene.realm::equals).isPresent(),
                    "The discounted creature never received its live realm binding");
            helper.assertTrue(TwohSoulEnergy.realmBinding(control).isEmpty(),
                    "The permanent conversion acquired a temporary realm binding");

            assertRewards(helper, scene, cow, false);
            assertRewards(helper, scene, control, true);
        }
        helper.succeed();
    }

    private static void assertRewards(GameTestHelper helper, Scene scene, LivingEntity cow, boolean allowRewards) {
        var source = cow.damageSources().playerAttack(scene.owner);
        var drop = new ItemEntity(cow.level(), cow.getX(), cow.getY(), cow.getZ(), new ItemStack(Items.BEEF));
        var drops = new ArrayList<>(List.of(drop));
        var xp = new LivingExperienceDropEvent(cow, scene.owner, 3);
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(cow, source, drops, true));
        NeoForge.EVENT_BUS.post(xp);
        helper.assertValueEqual(drops.size(), allowRewards ? 1 : 0, "Converted creature loot count");
        helper.assertValueEqual(xp.getDroppedExperience(), allowRewards ? 3 : 0, "Converted creature experience");
        TwohSoulEnergy.set(scene.owner, 0L);
        helper.assertTrue(cow.hurt(source, 100.0F) && cow.isDeadOrDying(), "The converted cow did not die");
        helper.assertTrue((TwohSoulEnergy.get(scene.owner) > 0L) == allowRewards,
                "A discounted kill yielded souls or a permanent kill lost its souls");
    }

    @GameTest(template = "empty", batch = "twoh_realm_bound_creation")
    public static void realmConvertedCreatureCannotLeaveAndRestoresOriginal(GameTestHelper helper) throws IOException {
        try (var scene = new Scene(helper)) {
            var source = scene.zombie(3);
            var conversion = scene.convert(source, EntityType.COW, false);
            var cow = conversion.representation();
            var initial = cow.position();
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(cow));
            var arena = RealmService.geometry(scene.owner.server, scene.realm).orElseThrow();
            cow.setPos(arena.centre().x + arena.radius() + 4, initial.y, initial.z);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(cow));
            helper.assertValueEqual(cow.position(), initial, "The converted creature crossed its arena boundary");

            var travel = new EntityTravelToDimensionEvent(cow, Level.OVERWORLD);
            NeoForge.EVENT_BUS.post(travel);
            helper.assertTrue(travel.isCanceled(), "The converted creature could travel to another dimension");
            helper.assertTrue(RealmService.back(scene.owner), "Could not end the conversion realm");
            helper.assertTrue(cow.isRemoved() && scene.source.getEntity(source.getUUID()) instanceof Zombie restored
                            && TwohSoulEnergy.realmBinding(restored).isEmpty()
                            && ConversionService.record(scene.owner.server, conversion.recordId()).isEmpty(),
                    "Closing the realm did not restore the original zombie and settle the conversion");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_bound_creation")
    public static void realmConvertedObjectsDropNoNewItems(GameTestHelper helper) throws IOException {
        try (var scene = new Scene(helper)) {
            for (var type : List.of(EntityType.BOAT, EntityType.ARMOR_STAND, EntityType.CHEST_BOAT)) {
                var bound = scene.convert(scene.armedZombie(3), type, false).representation();
                var full = scene.convert(type, true, 8).representation();
                helper.assertTrue(TwohSoulEnergy.realmBinding(bound).filter(scene.realm::equals).isPresent(),
                        "The discounted object never received its live realm binding");
                helper.assertTrue(TwohSoulEnergy.realmBinding(full).isEmpty(),
                        "The full-price object acquired a temporary realm binding");
                assertObjectDrops(helper, scene, bound, false);
                assertObjectDrops(helper, scene, full, true);
            }
        }
        helper.succeed();
    }

    private static void assertObjectDrops(GameTestHelper helper, Scene scene, Entity object, boolean expected) {
        var level = scene.owner.serverLevel();
        var area = AABB.ofSize(object.position(), 4, 4, 4);
        var spawned = new ArrayList<ItemEntity>();
        Consumer<EntityJoinLevelEvent> observe = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof ItemEntity item && area.contains(item.position())) {
                spawned.add(item);
            }
        };
        if (object instanceof Container inventory) {
            inventory.setItem(0, new ItemStack(Items.STICK));
        }
        // A permanent vessel's original dies with its own random loot when the vessel breaks. Only the vessel's drops count.
        var mobLoot = level.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean mobLootBefore = mobLoot.get();
        if (expected) mobLoot.set(false, level.getServer());
        NeoForge.EVENT_BUS.addListener(observe);
        try {
            var damage = object.damageSources().playerAttack(scene.owner);
            if (object instanceof ArmorStand stand) {
                stand.brokenByPlayer(level, damage);
            } else {
                helper.assertTrue(object.hurt(damage, 20.0F) && object.isRemoved(), "The converted vehicle did not break");
            }
            int expectedDrops = expected ? (object instanceof Container ? 2 : 1) : 0;
            helper.assertValueEqual(spawned.size(), expectedDrops, "Drop count for converted object " + object.getType());
        } finally {
            NeoForge.EVENT_BUS.unregister(observe);
            mobLoot.set(mobLootBefore, level.getServer());
            spawned.forEach(Entity::discard);
            object.discard();
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final TwohMockPlayer owner;
        final ServerLevel source;
        final UUID realm;
        final List<UUID> spawned = new ArrayList<>();

        Scene(GameTestHelper helper) throws IOException {
            this.helper = helper;
            source = helper.getLevel();
            TwohRealmGameTests.heavenLevel(source);
            owner = new TwohMockPlayer(helper);
            NetworkRegistry.configureMockConnection(owner.connection.getConnection());
            owner.setPos(helper.absoluteVec(new Vec3(0.5, 6, 0.5)));
            owner.setNoGravity(true);
            source.addNewPlayer(owner);
            PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner), 45), "Could not open a conversion realm");
            realm = TwohRealm.ownSessionId(owner).orElseThrow();
        }

        Zombie zombie(int offset) {
            var level = owner.serverLevel();
            var entity = EntityType.ZOMBIE.create(level);
            entity.setPersistenceRequired();
            entity.setPos(owner.getX() + offset, owner.getY(), owner.getZ());
            helper.assertTrue(level.addFreshEntity(entity), "Could not spawn the conversion source");
            spawned.add(entity.getUUID());
            return entity;
        }

        /** Its original drops a diamond for certain when it dies, so a bound conversion that rewards it cannot go unseen. */
        Zombie armedZombie(int offset) {
            var entity = zombie(offset);
            entity.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND));
            entity.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
            return entity;
        }

        ConversionService.Outcome convert(EntityType<?> type, boolean permanent, int offset) {
            return convert(zombie(offset), type, permanent);
        }

        ConversionService.Outcome convert(Zombie entity, EntityType<?> type, boolean permanent) {
            var result = ConversionResult.entity(owner.serverLevel(), type).orElseThrow();
            var kind = result.kind() == ConversionResult.Kind.CREATURE ? FormKind.LIFE : FormKind.OBJECT;
            var price = RealmPricing.formCreation(owner, entity, kind, permanent);
            helper.assertTrue(price.binding().isPresent() != permanent, "The FORM price did not resolve its live realm");
            var conversion = ConversionService.convert(owner, entity, result, 100L, price.binding().orElse(null), () -> true);
            helper.assertTrue(conversion.success(), "Could not perform the priced conversion: " + conversion.code());
            spawned.add(conversion.representation().getUUID());
            return conversion;
        }

        @Override
        public void close() {
            RealmService.back(owner);
            for (var id : spawned) {
                for (var level : owner.server.getAllLevels()) {
                    var entity = level.getEntity(id);
                    if (entity != null) entity.discard();
                }
            }
        }
    }
}
