package rotp.addons.neo_stand.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.neo_stand.NeoStandAddon;
import rotp.addons.neo_stand.ability.BulletTimeService;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModItems;

@GameTestHolder(NeoStandAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NeoStandTimeImmunityGameTests {
    private static final String IMMUNE = "neo_stand_gametest_slow_immune";
    private static final String ACCELERATED = "neo_stand_gametest_fast_item";
    private static final Vec3 MOTION = new Vec3(0.25D, 0.0D, 0.0D);
    private static boolean registered;

    private NeoStandTimeImmunityGameTests() {}

    @GameTest(template = "empty", templateNamespace = NeoStandAddon.MOD_ID,
            batch = "neo_stand_c5_slow_immunity", timeoutTicks = 40)
    public static void bulletTimeLeavesExemptRatesAndMotionAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        if (level.getGameTime() % 3L != 0L) {
            helper.runAfterDelay(1, () -> bulletTimeLeavesExemptRatesAndMotionAlone(helper));
            return;
        }
        registerRules();
        Vec3 center = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        FakePlayer owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "NeoTimeImmunity"));
        owner.setPos(center);
        Pig immune = pig(level, center.add(0.0D, 0.0D, 2.0D));
        Pig ordinary = pig(level, center.add(0.0D, 0.0D, 4.0D));
        ItemEntity immuneItem = item(level, center.add(0.0D, 0.0D, 6.0D));
        ItemEntity ordinaryItem = item(level, center.add(0.0D, 0.0D, 8.0D));
        immune.addTag(IMMUNE);
        immuneItem.addTag(IMMUNE);
        List<Entity> targets = List.of(immune, ordinary, immuneItem, ordinaryItem);
        try {
            for (Entity target : targets) {
                target.noPhysics = true;
                target.setDeltaMovement(MOTION);
                helper.assertTrue(level.addFreshEntity(target), "setup: could not add the target");
            }
            BulletTimeService.activate(owner);
            var row = WorldEffects.list(level).stream()
                    .filter(effect -> effect.type() == WorldEffects.Type.SLOW_FIELD && effect.owner() == owner)
                    .findFirst().orElseThrow();
            var outside = pig(level, center.add(512, 0, 0));
            try {
                helper.assertTrue(row.covers(immune) && row.covers(ordinary) && !row.covers(outside) && !row.covers(owner),
                        "Coverage must keep immune subjects but exclude the owner and bodies outside the field");
            } finally {
                outside.discard();
            }
            helper.assertTrue(EntityTimeRates.rate(EntityTimeRates.Channel.BEING, ordinary) == 0.25F
                    && EntityTimeRates.rate(EntityTimeRates.Channel.ENTITY_TICK, ordinaryItem) == 1.0F,
                    "Ordinary targets did not receive bullet time's rates");
            helper.assertTrue(applyMotion(ordinary) == MOTION.x * BulletTimeService.DILATION_FACTOR
                    && applyMotion(ordinaryItem) == MOTION.x * BulletTimeService.DILATION_FACTOR,
                    "Ordinary targets did not receive bullet time's movement");

            List<String> failures = new ArrayList<>();
            for (Pig thrower : List.of(immune, ordinary)) {
                KnifeEntity knife = new KnifeEntity(level, thrower, new ItemStack(ModItems.KNIFE.get()));
                knife.setPos(center);
                if (BulletTimeService.dilationFor(knife) != (thrower == immune ? 1.0F : BulletTimeService.DILATION_FACTOR)) {
                    failures.add("wrong rate for the knife of the " + (thrower == immune ? "exempt" : "ordinary") + " thrower: "
                            + BulletTimeService.dilationFor(knife));
                }
            }
            if (EntityTimeRates.rate(EntityTimeRates.Channel.BEING, immune) != 1.0F) {
                failures.add("exempt being rate slowed");
            }
            if (EntityTimeRates.rate(EntityTimeRates.Channel.ENTITY_TICK, immuneItem) != 2.0F) {
                failures.add("exempt item tick rate capped");
            }
            if (applyMotion(immune) != MOTION.x || !immune.getDeltaMovement().equals(MOTION)) {
                failures.add("exempt being motion scaled");
            }
            if (applyMotion(immuneItem) != MOTION.x || !immuneItem.getDeltaMovement().equals(MOTION)) {
                failures.add("exempt item motion scaled");
            }
            helper.assertTrue(failures.isEmpty(), String.join(", ", failures));
        }
        finally {
            BulletTimeService.cancel(owner);
            targets.forEach(Entity::discard);
        }
        helper.succeed();
    }

    private static void registerRules() {
        if (registered) {
            return;
        }
        registered = true;
        var key = NeoStandAddon.id("gametest_c5_slow_immunity");
        TimeImmunities.register(key, (entity, question, point) -> question == TimeImmunities.Question.EXEMPT_FROM_SLOW
                && entity.getTags().contains(IMMUNE));
        EntityTimeRates.register(key, (entity, channel) -> channel == EntityTimeRates.Channel.ENTITY_TICK
                && entity.getTags().contains(ACCELERATED) ? 2.0F : EntityTimeRates.NO_RATE);
    }

    private static Pig pig(ServerLevel level, Vec3 at) {
        Pig pig = new Pig(EntityType.PIG, level);
        pig.setPos(at);
        pig.setNoAi(true);
        return pig;
    }

    private static ItemEntity item(ServerLevel level, Vec3 at) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK));
        item.addTag(ACCELERATED);
        return item;
    }

    private static double applyMotion(Entity entity) {
        double x = entity.getX();
        BulletTimeService.tickEntity(entity);
        entity.move(MoverType.SELF, entity.getDeltaMovement());
        return entity.getX() - x;
    }
}
