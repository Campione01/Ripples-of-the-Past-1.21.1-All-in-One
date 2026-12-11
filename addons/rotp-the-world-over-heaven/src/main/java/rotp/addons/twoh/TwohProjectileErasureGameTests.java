package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.impl.stands.hierophant.HGEmeraldEntity;
import rotp.core.init.ModItems;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohProjectileErasureGameTests {
    private TwohProjectileErasureGameTests() {}

    @GameTest(template = "empty", batch = "twoh_projectile_erasure")
    public static void o66BarrageAndGuardDiscardProjectilesInTheirVolumes(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            withTag(BuiltInRegistries.ENTITY_TYPE, TwohProjectileErasure.ERASABLE, EntityType.ARMOR_STAND, () ->
                withTag(BuiltInRegistries.ENTITY_TYPE, TwohProjectileErasure.IMMUNE, EntityType.SNOWBALL, () -> {
                    for (String ability : List.of("barrage", "guard")) {
                        scene.start(ability);
                        List<Entity> projectiles = List.of(
                                scene.spawn(EntityType.ARROW, scene.front()),
                                scene.spawn(EntityType.TRIDENT, scene.front()),
                                scene.spawn(EntityType.FIREBALL, scene.front()),
                                scene.spawn(EntityType.POTION, scene.front()),
                                scene.spawn(EntityType.FIREWORK_ROCKET, scene.front()),
                                scene.add(new HGEmeraldEntity(scene.enemy, helper.getLevel()), scene.front()),
                                scene.spawn(EntityType.ARMOR_STAND, scene.front()));
                        var own = scene.add(new KnifeEntity(helper.getLevel(), scene.user,
                                new ItemStack(ModItems.KNIFE.get())), scene.front());
                        var immune = scene.spawn(EntityType.SNOWBALL, scene.front());
                        var rear = scene.spawn(EntityType.ARROW, scene.stand.getEyePosition().add(-1.8, 0, 0));
                        scene.tick();
                        for (Entity entity : projectiles) {
                            helper.assertTrue(entity.getRemovalReason() == Entity.RemovalReason.DISCARDED,
                                    ability + " did not silently discard " + entity.getType());
                        }
                        helper.assertTrue(own.isAlive(), ability + " erased the holder's own knife");
                        helper.assertTrue(immune.isAlive(), ability + " erased a projectile in the immune tag");
                        helper.assertTrue(rear.isAlive(), ability + " erased a projectile behind the Stand");
                    }
                }));
            helper.assertTrue(TwohSoulEnergy.get(scene.user) == 20, "Projectile erasure changed the holder's souls");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_projectile_erasure")
    public static void o66BarrageAndGuardCancelProjectileImpactOnBodyAndHolder(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            for (String ability : List.of("barrage", "guard")) {
                scene.start(ability);
                for (Entity victim : List.of(scene.stand, scene.user)) {
                    var arrow = new Arrow(level, scene.enemy, new ItemStack(Items.ARROW), null);
                    helper.assertTrue(EventHooks.onProjectileImpact(arrow, new EntityHitResult(victim)),
                            ability + " did not cancel a projectile impact on " + victim.getType());
                    helper.assertTrue(arrow.getRemovalReason() == Entity.RemovalReason.DISCARDED,
                            ability + " cancelled impact without discarding the projectile");
                    var own = new KnifeEntity(level, scene.stand, new ItemStack(ModItems.KNIFE.get()));
                    helper.assertTrue(!EventHooks.onProjectileImpact(own, new EntityHitResult(victim)) && own.isAlive(),
                            ability + " erased its own Stand's knife");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_projectile_erasure")
    public static void o66IdleDisabledAndStandProofKeepProjectiles(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var idle = scene.spawn(EntityType.ARROW, scene.front());
            scene.tick();
            helper.assertTrue(idle.isAlive() && !EventHooks.onProjectileImpact(idle, new EntityHitResult(scene.user)),
                    "Idle TWOH erased a projectile");
            scene.start("guard");
            boolean original = TwohConfig.BARRAGE_ERASES_PROJECTILES.get();
            try {
                TwohConfig.BARRAGE_ERASES_PROJECTILES.set(false);
                scene.tick();
                helper.assertTrue(idle.isAlive() && !EventHooks.onProjectileImpact(idle, new EntityHitResult(scene.user)),
                        "Disabled projectile erasure still removed a projectile");
            } finally {
                TwohConfig.BARRAGE_ERASES_PROJECTILES.set(original);
            }
            withTag(BuiltInRegistries.ITEM, StandProof.ITEMS, Items.ARROW, () -> {
                var protectedArrow = scene.add(new Arrow(helper.getLevel(), scene.enemy, new ItemStack(Items.ARROW), null),
                        scene.front());
                scene.tick();
                helper.assertTrue(protectedArrow.isAlive()
                                && !EventHooks.onProjectileImpact(protectedArrow, new EntityHitResult(scene.user)),
                        "Guard discarded a projectile carrying a StandProof item");
            });
        }
        helper.succeed();
    }

    private static <T> void withTag(Registry<T> registry, TagKey<T> tag, T value, Runnable action) {
        Map<TagKey<T>, List<Holder<T>>> original = new IdentityHashMap<>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        var tags = new IdentityHashMap<>(original);
        var members = new ArrayList<>(original.getOrDefault(tag, List.of()));
        members.add(registry.getHolder(registry.getResourceKey(value).orElseThrow()).orElseThrow());
        tags.put(tag, members);
        try {
            registry.bindTags(tags);
            action.run();
        } finally {
            registry.bindTags(original);
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final TwohMockPlayer user;
        private final TwohMockPlayer enemy;
        private final StandEntity stand;
        private final List<Entity> entities = new ArrayList<>();

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            user = new TwohMockPlayer(helper);
            enemy = new TwohMockPlayer(helper);
            var power = PowerClass.STAND.attachGet(user);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(user, power), "Could not summon TWOH");
            stand = Objects.requireNonNull(power.getSummonedStandEntity());
            stand.summonLockTicks = 0;
            stand.setPos(helper.absoluteVec(new Vec3(4.5, 8, 4.5)));
            stand.setManuallyControlled(true);
            stand.setXRot(0);
            stand.setYRot(-90);
            stand.setYHeadRot(-90);
            TwohSoulEnergy.set(user, 20);
        }

        private void start(String ability) {
            var type = (EntityActionType) PowerClass.STAND.attachGet(user).getAbility(ability);
            var action = type.createActionObj();
            action.phasesLength.put(ActionPhase.PERFORM, 60F);
            action.setStartingPhase();
            LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
            helper.assertTrue(stand.getCurStandAction() == action && action.getPhase() == ActionPhase.PERFORM,
                    "TWOH did not enter the " + ability + " perform phase");
        }

        private Vec3 front() {
            return stand.getEyePosition().add(0.85, 0, 0);
        }

        private void tick() {
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(stand));
        }

        private <T extends Entity> T spawn(EntityType<T> type, Vec3 position) {
            return add(Objects.requireNonNull(type.create(helper.getLevel())), position);
        }

        private <T extends Entity> T add(T entity, Vec3 position) {
            entity.setPos(position);
            entity.setNoGravity(true);
            helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Could not spawn " + entity.getType());
            entities.add(entity);
            return entity;
        }

        @Override
        public void close() {
            LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
            entities.forEach(Entity::discard);
        }
    }
}
