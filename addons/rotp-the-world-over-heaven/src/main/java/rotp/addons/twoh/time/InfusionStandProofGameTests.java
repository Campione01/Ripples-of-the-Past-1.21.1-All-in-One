package rotp.addons.twoh.time;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.StandProofGameTests;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InfusionStandProofGameTests {
    private InfusionStandProofGameTests() {}

    @GameTest(template = "empty", batch = "twohA49Infusion")
    public static void a49InfusionDeathDropsOriginalProtectedEquipment(GameTestHelper helper) {
        StandProofGameTests.withProtectedItem(item -> checkInfusionDeath(helper, item));
        helper.succeed();
    }

    private static void checkInfusionDeath(GameTestHelper helper, Item item) {
        var level = helper.getLevel();
        var players = level.getServer().getPlayerList();
        var identity = UUID.randomUUID();
        var profile = new GameProfile(identity, "a49" + identity.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var author = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        try {
            NetworkRegistry.configureMockConnection(connection);
            players.placeNewPlayer(connection, author, cookie);
            TwohTestIsolation.of(helper).guard(author);
            author.setGameMode(GameType.SURVIVAL);
            author.setPos(helper.absoluteVec(new Vec3(0.5, 1, 0.5)));
            author.setNoGravity(true);
            PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
            checkDrops(helper, author, item);
        } finally {
            try {
                players.remove(author);
            } finally {
                channel.finishAndReleaseAll();
            }
        }
    }

    private static void checkDrops(GameTestHelper helper, ServerPlayer author, Item item) {
        var level = helper.getLevel();
        var pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos.below(), Blocks.STONE);
        var target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, pos);
        target.setNoGravity(true);
        target.setCanPickUpLoot(false);
        var protectedGear = new ItemStack(item);
        protectedGear.set(DataComponents.CUSTOM_NAME, Component.literal("A49 equipment " + target.getUUID()));
        var ordinaryGear = new ItemStack(Items.BLAZE_ROD);
        target.setItemSlot(EquipmentSlot.MAINHAND, protectedGear.copy());
        target.setItemSlot(EquipmentSlot.OFFHAND, ordinaryGear.copy());
        target.setDropChance(EquipmentSlot.MAINHAND, 2);
        target.setDropChance(EquipmentSlot.OFFHAND, 2);
        helper.assertTrue(StandProof.protects(target.getMainHandItem()), "A49 fixture gear must be in stand_proof");

        var deaths = new ArrayList<DamageSource>();
        var drops = new ArrayList<ItemEntity>();
        Consumer<LivingDeathEvent> deathListener = event -> {
            if (event.getEntity() == target) deaths.add(event.getSource());
        };
        Consumer<LivingDropsEvent> dropsListener = event -> {
            if (event.getEntity() == target) drops.addAll(event.getDrops());
        };
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, deathListener);
        NeoForge.EVENT_BUS.addListener(LivingDropsEvent.class, dropsListener);
        try {
            var infusion = Objects.requireNonNull(OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("infuse")));
            helper.assertTrue(LivingOverwriteHandlers.apply(author, target, infusion, "", 0, null, 30),
                    "A49 fixture could not write the infusion");
            var clock = level.getServer().getWorldData().overworldData();
            long before = clock.getGameTime();
            try {
                // Run only this entity's native terminal pulse while the temporary tag binding is active.
                clock.setGameTime(OverwriteStates.records(target).getFirst().createdGameTime() + 800);
                level.tickNonPassenger(target);
            } finally {
                clock.setGameTime(before);
            }

            helper.assertTrue(target.isDeadOrDying() && deaths.size() == 1
                    && deaths.getFirst().is(TwohSoulEnergy.OVERWRITE_DAMAGE) && deaths.getFirst().getEntity() == author
                    && OverwriteStates.records(target).isEmpty(), "A49 infusion must end through one attributed native death");
            var present = level.getEntitiesOfClass(ItemEntity.class, target.getBoundingBox().inflate(2), drops::contains);
            helper.assertTrue(containsExactlyOne(present, protectedGear),
                    "A49_INFUSION_PROTECTED_DROP: the original tagged equipment must survive as one actual drop");
            helper.assertTrue(containsExactlyOne(present, ordinaryGear), "A49 infusion must also drop ordinary equipment");
        } finally {
            NeoForge.EVENT_BUS.unregister(deathListener);
            NeoForge.EVENT_BUS.unregister(dropsListener);
            drops.forEach(ItemEntity::discard);
            target.discard();
        }
    }

    private static boolean containsExactlyOne(List<ItemEntity> drops, ItemStack expected) {
        return drops.stream().filter(drop -> ItemStack.matches(drop.getItem(), expected)).count() == 1;
    }
}
