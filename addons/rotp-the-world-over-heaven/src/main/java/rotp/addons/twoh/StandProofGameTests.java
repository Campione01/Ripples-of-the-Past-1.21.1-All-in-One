package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class StandProofGameTests {
    private static final ResourceLocation TEST_ITEM = TheWorldOverHeavenAddon.id("test_stand_proof");

    private StandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (GameTestHooks.isGametestEnabled()) {
            event.register(Registries.ITEM, TEST_ITEM, () -> new Item(new Item.Properties()));
        }
    }

    public static void withProtectedItem(Consumer<Item> action) {
        var fixture = BuiltInRegistries.ITEM.getHolder(TEST_ITEM).orElseThrow();
        withItemTag(StandProof.ITEMS, fixture.value(), () -> action.accept(fixture.value()));
    }

    static void withItemTag(TagKey<Item> tag, Item item, Runnable action) {
        var registry = BuiltInRegistries.ITEM;
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        // bindTags retains named sets for omitted keys, so explicitly clear a newly introduced test tag.
        original.putIfAbsent(tag, List.of());
        var binding = new IdentityHashMap<>(original);
        var members = new ArrayList<>(original.get(tag));
        members.add(registry.getHolder(registry.getKey(item)).orElseThrow());
        binding.put(tag, members);
        try {
            registry.bindTags(binding);
            action.run();
        } finally {
            registry.bindTags(original);
        }
    }

    @GameTest(template = "empty", batch = "twohStandProof")
    public static void a49ProtectedResultRequestReturnsSpecial(GameTestHelper helper) {
        withProtectedItem(item -> {
            var packets = new ArrayList<OverwriteArmedPayload>();
            var player = caster(helper, packets);
            var request = new ResultRef(FormKind.ITEM, BuiltInRegistries.ITEM.getId(item));
            arm(helper, player, TargetRef.NONE, operation(TargetMode.CROSSHAIR, request));
            assertSpecial(helper, packets, TargetRef.NONE);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohStandProof")
    public static void a49ProtectedHeldItemRequestReturnsSpecial(GameTestHelper helper) {
        withProtectedItem(item -> {
            var packets = new ArrayList<OverwriteArmedPayload>();
            var player = caster(helper, packets);
            var target = new TargetRef(TargetKind.HELD_MAIN, -1);
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
            arm(helper, player, target, operation(TargetMode.HELD_MAIN, null));
            assertSpecial(helper, packets, target);
            helper.assertTrue(player.getMainHandItem().is(item), "A protected held stack was changed");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohStandProof")
    public static void a49ObjectErasePreservesProtectedArrowAndThrownStack(GameTestHelper helper) {
        withProtectedItem(item -> {
            var player = caster(helper, new ArrayList<>());
            var run = new WriteRun(player, TheWorldOverHeavenAddon.id("erase"), null);
            var level = helper.getLevel();
            var protectedArrow = new Arrow(level, player, new ItemStack(item), null);
            var protectedSnowball = new Snowball(level, player);
            protectedSnowball.setItem(new ItemStack(item));
            var ordinaryArrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);

            for (var entity : List.of(protectedArrow, protectedSnowball)) {
                var target = new Resolution(Code.OK, 0, null, null, entity);
                helper.assertValueEqual(ObjectErasure.quote(player, target).code(), Code.SPECIAL,
                        "A49 embedded protected projectile payload was offered for erasure");
                helper.assertTrue(!ObjectErasure.apply(player, target, run) && entity.isAlive(),
                        "A49 object erasure destroyed a protected projectile payload");
            }
            var ordinary = new Resolution(Code.OK, 0, null, null, ordinaryArrow);
            helper.assertValueEqual(ObjectErasure.quote(player, ordinary).code(), Code.OK,
                    "A49 refused an ordinary projectile");
            helper.assertTrue(ObjectErasure.apply(player, ordinary, run) && ordinaryArrow.isRemoved(),
                    "A49 could not erase an ordinary projectile");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohStandProof")
    public static void a49EraseCannotDiscardProtectedEquipment(GameTestHelper helper) {
        withProtectedItem(item -> {
            var player = caster(helper, new ArrayList<>());
            TwohSoulEnergy.grantAscension(player);
            var carrier = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
            var control = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(3, 1, 2));
            carrier.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
            control.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));

            helper.assertTrue(OverwriteMarks.contact(player, carrier), "Erase fixture could not mark its carrier");
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("erase"), TargetMode.CROSSHAIR,
                    0, "", "", false, null);
            var quote = TwohOverwriteChecks.check(player,
                    new TwohOverwriteRuntime.Bound(TargetKind.MARK, carrier.getUUID(), false), order);
            helper.assertTrue(quote.code() == Code.SPECIAL && quote.cost() == 0,
                    "Protected equipment must be refused before payment: " + quote);
            helper.assertTrue(!DisplacedPlayers.erase(player, carrier, 0) && carrier.isAlive()
                    && carrier.getMainHandItem().is(item), "Erase discarded the owner of protected equipment");
            helper.assertTrue(DisplacedPlayers.erase(player, control, 0), "The item gate blocked an ordinary carrier");
        });
        helper.succeed();
    }

    private static TwohMockPlayer caster(GameTestHelper helper, List<OverwriteArmedPayload> messages) {
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket wrapped && wrapped.payload() instanceof OverwriteArmedPayload armed) {
                messages.add(armed);
            }
        });
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "Cannot summon the TWOH fixture");
        return player;
    }

    private static Operation operation(TargetMode mode, ResultRef result) {
        return new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("harm")),
                mode, 4, -1, -1, false, result, -1);
    }

    private static void arm(GameTestHelper helper, TwohMockPlayer player, TargetRef target, Operation operation) {
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(player), "Cannot open the actual overwrite page");
        var state = TwohOverwriteRuntime.state(player);
        var page = state.session.open(player, state);
        TwohSoulEnergy.set(player, 5_000);
        TwohOverwriteWrites.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), target, operation, -1));
        helper.assertTrue(TwohSoulEnergy.get(player) == 5_000, "A protected request spent souls");
    }

    private static void assertSpecial(GameTestHelper helper, List<OverwriteArmedPayload> messages, TargetRef target) {
        helper.assertTrue(messages.stream().anyMatch(armed -> armed.skipped().contains(new ArmSkip(target, Code.SPECIAL))),
                "The server did not send SPECIAL for the protected item");
    }
}
