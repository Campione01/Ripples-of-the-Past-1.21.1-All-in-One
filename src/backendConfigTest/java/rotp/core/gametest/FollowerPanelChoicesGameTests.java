package rotp.core.gametest;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureAim;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreatureSquads;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderVariants;
import rotp.core.impl.stands.goldexperience.GoldExperienceCommandLifeformAbility;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.subsystems.creature.FollowerPanelRequests;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(FollowerPanelChoicesGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class FollowerPanelChoicesGameTests {
    static final String NAMESPACE = "rotp_backend_config";
    private static final String BATCH = "r774_follower_panel_choices";

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH, timeoutTicks = 80)
    public static void theRosterOffersNearbyEligibleTargetsAndKeepsDistantPlayerHunt(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 300);
        var owner = scene.player("ChoiceOwner", scene.at(0, 0));
        Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 3), false, false);
        Cat friend = scene.tamed(EntityType.CAT, owner, scene.at(0, -4), false);
        Zombie foe = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
        new GameTestChunkTickets(helper).holdChunk(new ChunkPos(scene.blockAt(80, 0)));
        var prey = scene.player("DistantPrey", scene.at(80, 0));
        owner.recordPackets();

        List<UUID> ids = List.of(wolf.getUUID());
        TrFollowerRosterPacket roster = exchange(scene, owner, browse(true, ids, CoreOrders.ATTACK.getId(), 0, null));
        helper.assertTrue(offered(roster, foe.getUUID()) && !offered(roster, friend.getUUID())
                && !offered(roster, prey.getUUID()), "Attack must offer nearby eligible creatures and exclude friends and distant prey");
        pick(ids, CoreOrders.ATTACK.getId(), OrderParam.entity(foe), null).handle(owner);
        helper.assertTrue(has(wolf, CoreOrders.ATTACK.getId(), OrderParam.entity(foe)),
                "A valid nearby creature must take the Attack order without a captured aim");
        helper.runAfterDelay(FollowerPanelRequests.ASK_INTERVAL + 1, () -> {
            var hunt = exchange(scene, owner, browse(true, ids, CoreOrders.HUNT.getId(), foe.getId(), null));
            helper.assertTrue(offered(hunt, prey.getUUID()) && !offered(hunt, foe.getUUID()),
                    "Hunt must offer distant players in the dimension and exclude even an aimed mob");
            pick(ids, CoreOrders.HUNT.getId(), OrderParam.entity(prey), null).handle(owner);
            helper.assertTrue(has(wolf, CoreOrders.HUNT.getId(), OrderParam.entity(prey)), "Distant Hunt must succeed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void guardKeepsTheIssuerAsItsDefault(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 301);
        var owner = scene.player("GuardChoicesOwner", scene.at(0, 0));
        Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(0, 3), false);
        Zombie foe = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
        owner.recordPackets();
        List<UUID> ids = List.of(wolf.getUUID());
        var guard = exchange(scene, owner, browse(true, ids, CoreOrders.GUARD.getId(), foe.getId(), null));
        helper.assertTrue(Boolean.TRUE.equals(choice(guard, "defaultAvailable")) && !offered(guard, foe.getUUID()),
                "Guard choices must keep the issuer fallback and exclude hostile targets");
        pick(ids, CoreOrders.GUARD.getId(), OrderParam.NONE, null).handle(owner);
        helper.assertTrue(has(wolf, CoreOrders.GUARD.getId(), OrderParam.NONE), "Guard must still accept its issuer default");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void positionChoicesValidateTheCapturedSurfaceAndUseServerFeet(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 302);
        var owner = scene.player("DestinationOwner", scene.at(0, 0));
        Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(0, 3), false);
        owner.recordPackets();
        BlockHitResult block = lookAtBlock(scene, owner, scene.blockAt(6, 0));
        List<UUID> ids = List.of(wolf.getUUID());
        ResourceLocation goTo = CoreOrders.GO_TO.getId();
        OrderParam there = OrderParam.block(scene.level.dimension(), block.getBlockPos().relative(block.getDirection()));

        var roster = exchange(scene, owner, browse(true, ids, goTo, 0, block));
        helper.assertTrue(there.equals(choice(roster, "aimedPlace")) && Boolean.TRUE.equals(choice(roster, "defaultAvailable")),
                "Go to must offer both the captured destination and Here");
        pick(ids, goTo, there, block).handle(owner);
        helper.assertTrue(has(wolf, goTo, there), "Go to must use the chosen block rather than the issuer's feet");
        BlockPos wall = scene.blockAt(3, 0);
        scene.block(wall, Blocks.STONE.defaultBlockState());
        scene.block(wall.above(), Blocks.STONE.defaultBlockState());
        pick(ids, goTo, there, block).handle(owner);
        helper.assertTrue(owner.sent(TrFollowerRosterPacket.class).getLast().refused(),
                "An obstructed captured destination must be refused at issuance");
        pick(ids, goTo, OrderParam.NONE, null).handle(owner);
        helper.assertTrue(has(wolf, goTo, OrderParam.position(scene.level.dimension(), owner.position())),
                "Here must use the issuer's current server position");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void theIndividualPageCapturesItsOwnAim(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 303);
        var owner = scene.player("PageAimOwner", scene.at(0, 0));
        Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 3), false, true);
        Zombie foe = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
        owner.recordPackets();
        ClFollowerPanelPacket.open(wolf.getUUID()).handle(owner);

        List<UUID> ids = List.of(wolf.getUUID());
        ResourceLocation attack = CoreOrders.ATTACK.getId();
        var response = exchange(scene, owner, browse(false, ids, attack, foe.getId(), null));
        helper.assertTrue(!response.full() && response.aimed() != null && foe.getUUID().equals(response.aimed().id())
                && offered(response, foe.getUUID()), "The individual page must capture and offer its own eligible aimed target");
        pick(ids, attack, OrderParam.entity(foe), null).handle(owner);
        helper.assertTrue(has(wolf, attack, OrderParam.entity(foe)), "The individual page could not issue its selected target");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void aSmallLifeformCanDisguiseAtTheCapturedBlock(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 304);
        var owner = scene.player("DisguiseChoices", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        var rabbit = scene.mob(EntityType.RABBIT, scene.at(6, 1), false);
        scene.lifeform(power, rabbit);
        owner.recordPackets();
        BlockHitResult block = lookAtBlock(scene, owner, scene.blockAt(6, 0));
        List<UUID> ids = List.of(rabbit.getUUID());
        ResourceLocation disguise = CoreOrders.DISGUISE.getId();
        OrderParam hidingPlace = OrderParam.block(scene.level.dimension(), block.getBlockPos());

        var roster = exchange(scene, owner, browse(true, ids, disguise, 0, block));
        helper.assertTrue(panelCanFillDisguise() && hidingPlace.equals(choice(roster, "aimedPlace")),
                "Disguise must offer the aimed block itself as a hiding place");
        pick(ids, disguise, hidingPlace, block).handle(owner);
        helper.assertTrue(has(rabbit, disguise, hidingPlace), "The small lifeform must accept Disguise from the roster");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void theRosterShortcutDoesNotOrderTheWorldSquadAndClearResetsIt(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 305);
        var owner = scene.player("RosterShortcut", scene.at(0, 0));
        owner.recordPackets();
        Ability order = scene.goldExperience(owner, false).getMoveset().abilities.values().stream()
                .filter(GoldExperienceCommandLifeformAbility.class::isInstance).findFirst().orElseThrow();
        Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(0, 3), false);
        Zombie foe = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
        CreatureSquads.toggle(owner, wolf);
        try (var aim = new AimBuffer()) {
            GoldExperienceCommandLifeformAbility.writeAim(aim.buffer, new EntityHitResult(foe));
            aim.buffer.writeBoolean(true);
            order.onClick(scene.level, owner, aim.buffer);
        }
        helper.assertTrue(CreatureOrders.active(wolf).isEmpty() && CreatureSquads.members(owner).equals(List.of(wolf)),
                "Opening the roster while aimed at a foe must leave the squad and orders alone");
        var clear = invoke(ClFollowerPanelPacket.class, "clearSquad", new Class<?>[0]);
        helper.assertTrue(clear instanceof ClFollowerPanelPacket, "The roster needs a Clear squad request");
        ((ClFollowerPanelPacket) clear).handle(owner);
        helper.assertTrue(CreatureSquads.members(owner).isEmpty(), "The roster request must clear the world squad");
        helper.succeed();
    }

    private static BlockHitResult lookAtBlock(CreatureScene scene, CreatureScene.TestPlayer owner, BlockPos pos) {
        scene.block(pos, Blocks.STONE.defaultBlockState());
        owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
        HitResult hit = CreatureAim.aim(owner);
        scene.helper.assertTrue(hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
                && block.getBlockPos().equals(pos), "Premise: the player must hit the test block");
        return (BlockHitResult) hit;
    }

    private static boolean has(Mob creature, ResourceLocation order, OrderParam param) {
        return CreatureOrders.active(creature).stream().anyMatch(view -> order.equals(view.id()) && param.equals(view.param()));
    }

    private static TrFollowerRosterPacket exchange(CreatureScene scene, CreatureScene.TestPlayer player, ClFollowerPanelPacket request) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
        try {
            request.write(buf);
            new ClFollowerPanelPacket(buf).handle(player);
            scene.helper.assertTrue(!buf.isReadable(), "The server must read the entire follower request");
            player.sent(TrFollowerRosterPacket.class).getLast().write(buf);
            var response = new TrFollowerRosterPacket(buf);
            scene.helper.assertTrue(!buf.isReadable(), "The client must read the entire follower response");
            return response;
        }
        finally {
            buf.release();
        }
    }

    // Use the previous requests on the baseline when the new factories or response accessor are absent.
    private static ClFollowerPanelPacket browse(boolean full, List<UUID> ids, ResourceLocation order, int aim,
            @Nullable BlockHitResult block) {
        var packet = invoke(ClFollowerPanelPacket.class, "browse",
                new Class<?>[] {boolean.class, List.class, ResourceLocation.class, int.class, BlockHitResult.class},
                full, ids, order, aim, block);
        return packet instanceof ClFollowerPanelPacket request ? request
                : full ? ClFollowerPanelPacket.list(aim) : ClFollowerPanelPacket.rows(ids);
    }

    private static ClFollowerPanelPacket pick(List<UUID> ids, ResourceLocation order, OrderParam param,
            @Nullable BlockHitResult block) {
        var packet = invoke(ClFollowerPanelPacket.class, "pickOrder",
                new Class<?>[] {List.class, ResourceLocation.class, OrderParam.class, BlockHitResult.class},
                ids, order, param, block);
        return packet instanceof ClFollowerPanelPacket request ? request : ClFollowerPanelPacket.order(ids, order, param);
    }

    private static boolean panelCanFillDisguise() {
        var offered = invoke(OrderVariants.class, "panelCanFill",
                new Class<?>[] {CreatureOrderType.class, int.class, boolean.class}, CoreOrders.DISGUISE.get(), 0, true);
        return Boolean.TRUE.equals(offered);
    }

    private static boolean offered(TrFollowerRosterPacket response, UUID id) {
        return choice(response, "targets") instanceof List<?> targets
                && targets.stream().anyMatch(target -> target instanceof TrFollowerRosterPacket.Aimed aimed && id.equals(aimed.id()));
    }

    private static Object choice(TrFollowerRosterPacket response, String name) {
        Object choices = invoke(response, "choices", new Class<?>[0]);
        return choices == null ? null : invoke(choices, name, new Class<?>[0]);
    }

    @Nullable
    private static Object invoke(Object receiver, String name, Class<?>[] arguments, Object... values) {
        Class<?> type = receiver instanceof Class<?> owner ? owner : receiver.getClass();
        try {
            Method method = type.getMethod(name, arguments);
            return method.invoke(receiver instanceof Class<?> ? null : receiver, values);
        }
        catch (NoSuchMethodException baseline) {
            return null;
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError(name, error);
        }
    }

    private static final class AimBuffer implements AutoCloseable {
        final FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

        @Override
        public void close() {
            buffer.release();
        }
    }
}
