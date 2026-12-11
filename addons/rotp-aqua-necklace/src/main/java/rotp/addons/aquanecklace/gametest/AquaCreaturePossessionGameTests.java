package rotp.addons.aquanecklace.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.aquanecklace.AquaNecklaceAddon;
import rotp.addons.aquanecklace.entity.AquaNecklaceEntity;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(AquaNecklaceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AquaCreaturePossessionGameTests {
    @GameTest(template = "empty", batch = "aqua_creature_pulses", timeoutTicks = 140)
    public static void creaturePossessionHitsThreeTimes(GameTestHelper helper) {
        Fixture scene = fixture(helper);
        helper.assertTrue(scene.stand.startCreaturePossession(scene.host)
                        && scene.stand.getPossessedTarget() == scene.host,
                "The husk did not enter the host");
        helper.assertTrue(scene.host.hasEffect(MobEffects.CONFUSION), "The host did not get nausea");
        helper.runAfterDelay(45, () -> helper.assertTrue(scene.host.getHealth() == 8.0F, "First inner hit missing"));
        helper.runAfterDelay(85, () -> helper.assertTrue(scene.host.getHealth() == 6.0F, "Second inner hit missing"));
        helper.runAfterDelay(125, () -> {
            helper.assertTrue(scene.host.getHealth() == 4.0F, "Third inner hit missing or extra damage");
            helper.assertTrue(!scene.stand.isPossessing(), "Possession did not end after six seconds");
            scene.close();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "aqua_creature_milk", timeoutTicks = 20)
    public static void milkEndsCreaturePossession(GameTestHelper helper) {
        Fixture scene = fixture(helper);
        try {
            helper.assertTrue(scene.stand.startCreaturePossession(scene.host), "No creature possession to clear");
            var milk = Items.MILK_BUCKET.getDefaultInstance();
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(scene.host, milk, 0,
                    Items.BUCKET.getDefaultInstance()));
            helper.assertTrue(!scene.stand.isPossessing(), "Milk did not release the host");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    public static Fixture fixture(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(origin);
        Vec3 position = new Vec3(chunk.getMiddleBlockX() + 0.5, origin.getY() + 40, chunk.getMiddleBlockZ() + 0.5);
        Husk mob = EntityType.HUSK.create(level);
        Cow host = EntityType.COW.create(level);
        mob.moveTo(position.x, position.y, position.z, 0.0F, 0.0F);
        host.moveTo(position.x + 3, position.y, position.z, 0.0F, 0.0F);
        for (var entity : java.util.List.of(mob, host)) {
            entity.setNoAi(true);
            entity.setNoGravity(true);
            entity.setPersistenceRequired();
            helper.assertTrue(level.addFreshEntity(entity), "Fixture entity could not spawn");
        }
        StandPower power = PowerClass.STAND.attachGet(mob);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(AquaNecklaceAddon.AQUA_NECKLACE.get())).applied(),
                "Fixture could not give Aqua Necklace");
        helper.assertTrue(AquaNecklaceAddon.AQUA_NECKLACE.get().summon(mob, power), "Fixture could not summon");
        return new Fixture(mob, host, power, AquaNecklaceAddon.activeStand(mob));
    }

    public record Fixture(Husk mob, Cow host, StandPower power, AquaNecklaceEntity stand) {
        public void close() {
            AquaNecklaceAddon.AQUA_NECKLACE.get().forceUnsummon(mob, power);
            mob.discard();
            host.discard();
        }
    }
}
