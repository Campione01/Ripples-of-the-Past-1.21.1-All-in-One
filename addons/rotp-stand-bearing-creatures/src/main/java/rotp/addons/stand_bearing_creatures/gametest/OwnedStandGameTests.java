package rotp.addons.stand_bearing_creatures.gametest;

import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.util.OwnedStand;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwnedStandGameTests {
    private static Wolf wolf(GameTestHelper h, UUID owner) {
        Wolf wolf = EntityType.WOLF.create(h.getLevel());
        wolf.setTame(true, false);
        wolf.setOwnerUUID(owner);
        return wolf;
    }

    private static void grant(GameTestHelper h, Wolf wolf, UUID owner) {
        var power = PowerClass.STAND.attachGet(wolf);
        h.assertTrue(MobPowerUtil.grantStand(wolf, ModStands.CRAZY_DIAMOND.get(), false), "Could not give the wolf a Stand");
        h.assertTrue(power.getStandInstance().orElseThrow().getStandName(false).equals(OwnedStand.nameFor(owner, wolf)),
                "Owner did not receive the Stand name");
    }

    @GameTest(template = "empty")
    public static void ownerSeesStand(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        grant(h, wolf(h, owner), owner);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anotherPlayerGetsNothing(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var pet = wolf(h, owner);
        grant(h, pet, owner);
        h.assertTrue(OwnedStand.nameFor(h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL).getUUID(), pet) == null,
                "Another player received the Stand");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void untamedMobGetsNoLine(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var pet = wolf(h, owner);
        grant(h, pet, owner);
        pet.setOwnerUUID(null);
        pet.setTame(false, false);
        h.assertTrue(OwnedStand.nameFor(owner, pet) == null, "Wild Stand was exposed");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void standlessPetGetsNoLine(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var pet = wolf(h, owner);
        PowerClass.STAND.attachGet(pet);
        h.assertTrue(OwnedStand.nameFor(owner, pet) == null, "Empty Stand slot produced a line");
        grant(h, pet, owner);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void formerOwnerLosesAccess(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var pet = wolf(h, owner);
        grant(h, pet, owner);
        pet.setOwnerUUID(UUID.randomUUID());
        h.assertTrue(OwnedStand.nameFor(owner, pet) == null, "Former owner retained access");
        h.succeed();
    }
}
