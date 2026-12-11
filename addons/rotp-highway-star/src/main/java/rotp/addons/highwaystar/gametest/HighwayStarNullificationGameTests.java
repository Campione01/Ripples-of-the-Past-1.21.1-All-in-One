package rotp.addons.highwaystar.gametest;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.highwaystar.HighwayStarAddon;
import rotp.addons.highwaystar.entity.HighwayStarRoomEntity;
import rotp.addons.highwaystar.entity.HighwayStarSoleEntity;
import rotp.addons.highwaystar.room.HighwayStarRoomService.Placement;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Highway Star's answers to the Stand nullification (R773 HS1, HS2). The owners are ids and the caster an un-added mob; the
 * checks run in the tick of the press, before a Room or a Sole of an owner who is not really there would drop itself.
 */
@GameTestHolder(HighwayStarAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HighwayStarNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private HighwayStarNullificationGameTests() {}

    // R773 HS1: another owner's Room in range is removed; one out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID,
            batch = "highwaystar_stand_nullification_room", timeoutTicks = 40)
    public static void anotherOwnersRoomEndsAndTheCastersOwnStays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = caster(level, centre);
        BlockPos at = BlockPos.containing(centre);
        HighwayStarRoomEntity other = room(level, at.east(), UUID.randomUUID());
        HighwayStarRoomEntity far = room(level, at.offset(5, 0, 0), UUID.randomUUID());
        HighwayStarRoomEntity own = room(level, at.west(), caster.getUUID());
        try {
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(other.isRemoved(), "Another owner's Room in range must be removed");
            helper.assertTrue(!far.isRemoved(), "A Room out of range must stay");
            helper.assertTrue(!own.isRemoved(), "The caster's own Room must stay");
        }
        finally {
            discard(other, far, own);
        }
        helper.succeed();
    }

    // R773 HS2: another owner's Sole in range is removed; one out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID,
            batch = "highwaystar_stand_nullification_sole", timeoutTicks = 40)
    public static void anotherOwnersSoleEndsAndTheCastersOwnStays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = caster(level, centre);
        HighwayStarSoleEntity other = sole(level, centre.add(0.5D, 0.0D, 0.0D), UUID.randomUUID());
        HighwayStarSoleEntity far = sole(level, centre.add(4.0D, 0.0D, 0.0D), UUID.randomUUID());
        HighwayStarSoleEntity own = sole(level, centre.add(-0.5D, 0.0D, 0.0D), caster.getUUID());
        try {
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(other.isRemoved(), "Another owner's Sole in range must be removed");
            helper.assertTrue(!far.isRemoved(), "A Sole out of range must stay");
            helper.assertTrue(!own.isRemoved(), "The caster's own Sole must stay");
        }
        finally {
            discard(other, far, own);
        }
        helper.succeed();
    }

    private static Zombie caster(ServerLevel level, Vec3 at) {
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return caster;
    }

    private static HighwayStarRoomEntity room(ServerLevel level, BlockPos wall, UUID owner) {
        HighwayStarRoomEntity room = HighwayStarAddon.ROOM_ENTITY.get().create(level);
        room.bind(owner, new Placement(wall, Direction.NORTH), level.getGameTime());
        level.addFreshEntity(room);
        return room;
    }

    private static HighwayStarSoleEntity sole(ServerLevel level, Vec3 at, UUID owner) {
        HighwayStarSoleEntity sole = HighwayStarAddon.SOLE_ENTITY.get().create(level);
        sole.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        sole.setNoAi(true);
        sole.setOwnerUUID(owner);
        level.addFreshEntity(sole);
        return sole;
    }

    private static void discard(Entity... entities) {
        for (Entity entity : entities) {
            if (!entity.isRemoved()) {
                entity.discard();
            }
        }
    }
}
