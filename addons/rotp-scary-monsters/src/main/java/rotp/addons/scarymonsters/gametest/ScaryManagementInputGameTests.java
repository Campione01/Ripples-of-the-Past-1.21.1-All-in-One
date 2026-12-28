package rotp.addons.scarymonsters.gametest;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.command.DinosaurCommand.Row;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.ChooseDinosaurPayload;
import rotp.addons.scarymonsters.network.DinosaurChoicesPayload;
import rotp.addons.scarymonsters.network.DinosaurOrderPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterRequestPayload;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload.Action;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
import rotp.addons.scarymonsters.network.DinosaurToolsRequestPayload;
import rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload;
import rotp.addons.scarymonsters.network.ScaryMonstersStatePayload;
import rotp.addons.scarymonsters.state.DinosaurChoices;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.ToolPlace;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.Stance;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryManagementInputGameTests {
    private static final int TIMEOUT = GameTestChunkTickets.WAIT_TICKS + 100;
    private static final String TOOL_NOTICE = "scary_monsters.dinosaurize_tool.manage.";

    private ScaryManagementInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_tool_panel_request", timeoutTicks = TIMEOUT)
    public static void toolPanelRequestRepliesWithTheSendersTool(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ToolQuery")) {
                var borrower = f.player("QueryBorrower", f.at(2, 0, 0));
                var sword = new ItemStack(Items.IRON_SWORD);
                ScaryToolGameTests.apply(f, sword);
                sword.setDamageValue(37);
                UUID id = DinosaurTools.get(sword).id();
                borrower.setItemInHand(InteractionHand.MAIN_HAND, sword);
                var ownerPackets = observe(f.owner);
                var borrowerPackets = observe(borrower);
                try {
                    requestTools(f, context(f.owner));
                    var snapshot = toolReply(f, ownerPackets, 1);
                    var resolve = f.power.getResolveLevel();
                    h.assertTrue(snapshot.used() == 1 && snapshot.rows().size() == 1
                                    && snapshot.cap() == DinosaurTools.cap(resolve, DinosaurTools.serverTuning())
                                    && snapshot.nextRise() == DinosaurTools.nextRise(resolve),
                            "The tool request did not return the owner's slot usage and cap");
                    var row = snapshot.rows().getFirst();
                    var decodedMark = DinosaurTools.get(row.icon());
                    h.assertTrue(id.equals(row.id()) && row.icon().is(Items.IRON_SWORD) && decodedMark != null
                                    && id.equals(decodedMark.id()) && f.owner.getUUID().equals(decodedMark.owner())
                                    && row.damage() == 37 && row.maxDamage() == sword.getMaxDamage()
                                    && row.place() == ToolPlace.OTHER_PLAYER && !row.removable()
                                    && borrower.getDisplayName().getString().equals(row.who().getString()),
                            "The tool request did not return the borrowed sword and its holder");

                    requestTools(f, context(borrower));
                    h.assertTrue(payloads(borrowerPackets, DinosaurToolsPayload.class).isEmpty()
                                    && payloads(ownerPackets, DinosaurToolsPayload.class).size() == 1,
                            "A request from a non-user leaked a tool snapshot");
                } finally {
                    DinosaurToolData.get(f.level).remove(id);
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_tool_panel_actions", timeoutTicks = TIMEOUT)
    public static void toolPanelActionsRemoveCarriedAndRevokeLoanedTools(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            // Fixture listens for test completion and keeps both players online for the deferred refresh.
            Fixture f = new Fixture(h, "ToolActions");
            var borrower = f.player("ActionBorrower", f.at(2, 0, 0));
            var sword = new ItemStack(Items.IRON_SWORD);
            var pickaxe = new ItemStack(Items.IRON_PICKAXE);
            ScaryToolGameTests.apply(f, sword);
            ScaryToolGameTests.apply(f, pickaxe);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, sword);
            borrower.setItemInHand(InteractionHand.MAIN_HAND, pickaxe);
            UUID carried = DinosaurTools.get(sword).id();
            UUID loaned = DinosaurTools.get(pickaxe).id();
            var packets = observe(f.owner);
            IPayloadContext context = context(f.owner);

            toolAction(f, context, loaned, Action.REMOVE);
            h.assertTrue(DinosaurTools.isDinosaurized(pickaxe) && DinosaurTools.used(f.owner) == 2,
                    "The REMOVE payload removed the borrower's tool");
            var before = toolReply(f, packets, 1);
            h.assertTrue(before.used() == 2 && before.rows().size() == 2,
                    "The refused tool action did not return the two unchanged rows");
            h.assertTrue((TOOL_NOTICE + "not_carried").equals(toolResult(h, before)),
                    "The tool refusal did not reach the panel with its rows");

            toolAction(f, context, carried, Action.REMOVE);
            h.assertTrue(!DinosaurTools.isDinosaurized(sword) && DinosaurTools.used(f.owner) == 1,
                    "The REMOVE payload did not restore the carried sword and free its slot");
            toolAction(f, context, loaned, Action.REVOKE);
            h.assertTrue(!DinosaurTools.isDinosaurized(pickaxe) && DinosaurTools.used(f.owner) == 0,
                    "The REVOKE payload did not restore the loaned pickaxe and free its slot");
            toolAction(f, context, loaned, Action.REVOKE);

            boolean actionBarNotice = packets.stream()
                    .filter(ClientboundSystemChatPacket.class::isInstance).map(ClientboundSystemChatPacket.class::cast)
                    .filter(ClientboundSystemChatPacket::overlay).map(packet -> packet.content().getContents())
                    .filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast)
                    .map(TranslatableContents::getKey).anyMatch(key -> key.startsWith(TOOL_NOTICE));
            h.assertTrue(!actionBarNotice, "The tool result was still sent to the action bar behind the panel");
            h.assertTrue(payloads(packets, DinosaurToolsPayload.class).size() == 1,
                    "The tool actions bypassed the panel's refresh throttle");
            requestTools(f, context);
            // The embedded connection does not participate in the server's connection tick.
            for (int tick = 1; tick <= 11; tick++) h.runAfterDelay(tick, f.owner::doTick);
            h.runAfterDelay(12, () -> {
                var after = toolReply(f, packets, 2);
                h.assertTrue(after.used() == 0 && after.rows().isEmpty(),
                        "The deferred tool reply retained removed or revoked rows");
                h.assertTrue((TOOL_NOTICE + "missing").equals(toolResult(h, after)),
                        "A refresh discarded the refusal of the second revoke");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_tool_panel_request", timeoutTicks = TIMEOUT)
    public static void throttledToolRefreshStillReturnsOneSnapshot(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "ToolRefresh");
            var packets = observe(f.owner);
            var context = context(f.owner);
            requestTools(f, context);
            requestTools(f, context);
            requestTools(f, context);
            toolReply(f, packets, 1);

            for (int tick = 1; tick <= 11; tick++) h.runAfterDelay(tick, f.owner::doTick);
            h.runAfterDelay(12, () -> {
                toolReply(f, packets, 2);
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_choose_panel_input", timeoutTicks = TIMEOUT)
    public static void chooseAbilityOpensWithTheServerSnapshot(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ChooseOpen")) {
                var packets = observe(f.owner);
                var list = KindList.LIVING;
                var size = ScaryDinosaurType.SMALL;
                var family = Body.FLYING;
                var kind = DinosaurKinds.id("compsognathus");
                f.owner.getData(ScaryMonstersAddon.CHOICES).set(list, size, family, kind);

                f.power.getAbility("choose_dinosaur").onClick(f.level, f.owner, null);
                var opening = reply(f, packets, DinosaurChoicesPayload.class, DinosaurChoicesPayload.STREAM_CODEC, 1);
                h.assertTrue(Boolean.TRUE.equals(accessor(h, opening, "opensPicker")),
                        "The ability sent a background sync instead of opening the picker with the snapshot");
                h.assertTrue(kind.equals(choiceReply(f, packets, 1).get(list, size, family)),
                        "The picker opened without the saved server choice");
                h.assertTrue(payloads(packets, MakeDinosaurCostsPayload.class).size() == 1,
                        "The picker opened without its stamina costs and caps");

                choose(f, context(f.owner), new ChooseDinosaurPayload(list, size, family, null));
                var followUp = reply(f, packets, DinosaurChoicesPayload.class, DinosaurChoicesPayload.STREAM_CODEC, 2);
                h.assertTrue(Boolean.FALSE.equals(accessor(h, followUp, "opensPicker")),
                        "The response to a saved choice tried to reopen the picker");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_choose_panel_input", timeoutTicks = TIMEOUT)
    public static void choosePanelPayloadSetsRejectsAndClearsTheChoice(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ChooseInput")) {
                var packets = observe(f.owner);
                var context = context(f.owner);
                var list = KindList.LIVING;
                var size = ScaryDinosaurType.SMALL;
                var sourceFamily = Body.FLYING;
                var kind = DinosaurKinds.id("compsognathus");
                var choices = f.owner.getData(ScaryMonstersAddon.CHOICES);

                choose(f, context, new ChooseDinosaurPayload(list, size, sourceFamily, kind));
                h.assertTrue(kind.equals(choices.get(list, size, sourceFamily)) && choices.get(list, size, Body.GROUND) == null,
                        "The Choose payload did not store the selected kind for flying sources");
                h.assertTrue(kind.equals(choiceReply(f, packets, 1).get(list, size, sourceFamily)),
                        "The Choose reply did not include the saved choice");

                choose(f, context, new ChooseDinosaurPayload(list, size, sourceFamily, DinosaurKinds.id("lamp_saur")));
                h.assertTrue(kind.equals(choices.get(list, size, sourceFamily))
                                && kind.equals(choiceReply(f, packets, 2).get(list, size, sourceFamily)),
                        "An object kind replaced a living choice or was echoed back to the screen");

                choose(f, context, new ChooseDinosaurPayload(list, size, sourceFamily, null));
                h.assertTrue(choices.get(list, size, sourceFamily) == null
                                && choiceReply(f, packets, 3).get(list, size, sourceFamily) == null,
                        "The Random choice did not clear both the server choice and the screen reply");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_order_panel_input", timeoutTicks = TIMEOUT)
    public static void addonOrderPayloadChangesOnlyTheSelectedOwnedDinosaur(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "OrderInput")) {
                var selected = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(2, 0, 0));
                var unselected = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(3, 0, 0));
                var foreign = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(1, 0, 0));
                foreign.setOwnerUuid(UUID.randomUUID());
                try {
                    var packets = observe(f.owner);
                    var context = context(f.owner);
                    DinosaurRosterRequestPayload.handle(roundTrip(f, DinosaurRosterRequestPayload.STREAM_CODEC,
                            DinosaurRosterRequestPayload.INSTANCE), context);
                    List<Row> initial = rosterReply(f, packets, 1).rows();
                    h.assertTrue(initial.stream().map(Row::entityId).toList().equals(List.of(selected.getId(), unselected.getId()))
                                    && initial.getFirst().orders().isEmpty(),
                            "The addon roster request did not return exactly the two owned dinosaurs before the order");

                    ResourceLocation stance = CoreOrders.STANCE.getId();
                    var request = new DinosaurOrderPayload(List.of(foreign.getId(), initial.getFirst().entityId()), stance, "defensive");
                    DinosaurOrderPayload.handle(roundTrip(f, DinosaurOrderPayload.STREAM_CODEC, request), context);
                    h.assertTrue(CreatureBonds.stanceOf(selected) == Stance.DEFENSIVE
                                    && CreatureOrders.has(selected, stance) && !CreatureOrders.has(unselected, stance)
                                    && !CreatureOrders.has(foreign, stance),
                            "The addon order payload did not apply defensive stance only to the selected owned dinosaur");
                    List<Row> refreshed = rosterReply(f, packets, 2).rows();
                    h.assertTrue(refreshed.stream().map(Row::entityId).toList().equals(List.of(selected.getId(), unselected.getId()))
                                    && refreshed.getFirst().orders().stream().anyMatch(order -> stance.equals(order.id())
                                            && "defensive".equals(order.mode()) && order.unlimited())
                                    && refreshed.getLast().orders().isEmpty(),
                            "The addon order reply did not refresh the roster with the selected dinosaur's defensive stance");
                } finally {
                    foreign.discard();
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_order_panel_input", timeoutTicks = TIMEOUT)
    public static void rosterIncludesOwnDinosaursPastTheFirstPacket(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "OrderPages")) {
                var expected = new HashSet<UUID>();
                for (int i = 0; i < 33; i++) {
                    var dinosaur = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus",
                            f.at(2.0D + i % 6 * 0.3D, 0.0D, i / 6 * 0.4D));
                    expected.add(dinosaur.getUUID());
                }
                var packets = observe(f.owner);
                var context = context(f.owner);
                DinosaurRosterRequestPayload.handle(DinosaurRosterRequestPayload.INSTANCE, context);
                var pages = payloads(packets, DinosaurRosterPayload.class);
                h.assertTrue(pages.size() == 2 && pages.stream().mapToInt(page -> page.rows().size()).sum() == expected.size(),
                        "The order list lost nearby dinosaurs beyond the first 32");
                int received = DinosaurRosterPayload.received();
                DinosaurRosterPayload.handle(roundTrip(f, DinosaurRosterPayload.STREAM_CODEC, pages.getFirst()), context);
                h.assertTrue(DinosaurRosterPayload.received() == received, "The panel saw an incomplete order list");
                DinosaurRosterPayload.handle(roundTrip(f, DinosaurRosterPayload.STREAM_CODEC, pages.getLast()), context);
                var orderable = new HashSet<>();
                for (Row row : DinosaurRosterPayload.latest()) orderable.add(accessor(h, row, "uuid"));
                h.assertTrue(DinosaurRosterPayload.received() == received + 1 && orderable.equals(expected),
                        "The complete roster omitted the UUIDs used to open each dinosaur's own page");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_armed_virus_sync", timeoutTicks = TIMEOUT)
    public static void armedWindowIsSentOnlyToTheOwnerAndCleared(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ArmedWindow")) {
                var watcher = f.player("WindowWatcher", f.at(2, 0, 0));
                f.power.setResolveLevel(2);
                var ownerPackets = observe(f.owner);
                var watcherPackets = observe(watcher);
                long duration = ScaryMonstersConfig.ARMED_WINDOW_TICKS.get()
                        + 2L * ScaryMonstersConfig.RESOLVE_WINDOW_TICKS.get();
                long expiresAt = f.level.getGameTime() + duration;
                f.arm();
                ScaryMonstersService.sync(f.owner);
                var privatePackets = privateWindows(ownerPackets);
                h.assertTrue(privatePackets.size() == 1, "Arming must send one private countdown");
                var armed = roundTrip(f, ScaryMonstersStatePayload.STREAM_CODEC, privatePackets.getFirst()).armedVirus();
                h.assertTrue(armed.expiresAt() == expiresAt && armed.durationTicks() == duration,
                        "The owner packet did not carry the exact armed deadline and duration");
                h.assertTrue(privateWindows(watcherPackets).isEmpty()
                                && ScaryMonstersStatePayload.from(f.owner).armedVirus() == null,
                        "The private armed window reached an observer");

                ScaryInfections.cancelOwner(f.owner);
                ScaryMonstersService.sync(f.owner);
                privatePackets = privateWindows(ownerPackets);
                h.assertTrue(privatePackets.size() == 2 && privatePackets.getLast().armedVirus().durationTicks() == 0,
                        "The clear packet left the owner's armed countdown active");
            }
            h.succeed();
        });
    }

    private static List<ScaryMonstersStatePayload> privateWindows(List<Packet<?>> packets) {
        return payloads(packets, ScaryMonstersStatePayload.class).stream()
                .filter(payload -> payload.armedVirus() != null).toList();
    }

    private static String toolResult(GameTestHelper helper, DinosaurToolsPayload reply) {
        return (String) accessor(helper, accessor(helper, reply, "result"), "translationKey");
    }

    private static Object accessor(GameTestHelper helper, Object value, String name) {
        try {
            return value.getClass().getMethod(name).invoke(value);
        } catch (ReflectiveOperationException exception) {
            helper.fail("The payload is missing " + name + ": " + exception);
            return null;
        }
    }

    private static void requestTools(Fixture f, IPayloadContext context) {
        DinosaurToolsRequestPayload.handle(roundTrip(f, DinosaurToolsRequestPayload.STREAM_CODEC,
                DinosaurToolsRequestPayload.INSTANCE), context);
    }

    private static void toolAction(Fixture f, IPayloadContext context, UUID id, Action action) {
        DinosaurToolActionPayload.handle(roundTrip(f, DinosaurToolActionPayload.STREAM_CODEC,
                new DinosaurToolActionPayload(id, action)), context);
    }

    private static void choose(Fixture f, IPayloadContext context, ChooseDinosaurPayload request) {
        ChooseDinosaurPayload.handle(roundTrip(f, ChooseDinosaurPayload.STREAM_CODEC, request), context);
    }

    private static DinosaurToolsPayload toolReply(Fixture f, List<Packet<?>> packets, int count) {
        return reply(f, packets, DinosaurToolsPayload.class, DinosaurToolsPayload.STREAM_CODEC, count);
    }

    private static DinosaurChoices choiceReply(Fixture f, List<Packet<?>> packets, int count) {
        var payload = reply(f, packets, DinosaurChoicesPayload.class, DinosaurChoicesPayload.STREAM_CODEC, count);
        var decodedChoices = new DinosaurChoices();
        decodedChoices.deserializeNBT(f.level.registryAccess(), payload.choices());
        return decodedChoices;
    }

    private static DinosaurRosterPayload rosterReply(Fixture f, List<Packet<?>> packets, int count) {
        return reply(f, packets, DinosaurRosterPayload.class, DinosaurRosterPayload.STREAM_CODEC, count);
    }

    private static List<Packet<?>> observe(OnlinePlayer player) {
        List<Packet<?>> packets = new ArrayList<>();
        player.observePackets(packets::add);
        return packets;
    }

    private static <T extends CustomPacketPayload> List<T> payloads(List<Packet<?>> packets, Class<T> type) {
        return packets.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                .map(ClientboundCustomPayloadPacket.class::cast).map(ClientboundCustomPayloadPacket::payload)
                .filter(type::isInstance).map(type::cast).toList();
    }

    private static <T extends CustomPacketPayload> T reply(Fixture f, List<Packet<?>> packets, Class<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, int count) {
        List<T> replies = payloads(packets, type);
        f.helper.assertTrue(replies.size() == count,
                "Expected " + count + " " + type.getSimpleName() + " replies, received " + replies.size());
        return roundTrip(f, codec, replies.getLast());
    }

    private static IPayloadContext context(OnlinePlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) return player;
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static <T> T roundTrip(Fixture f, StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
        try {
            codec.encode(buffer, packet);
            T decoded = codec.decode(buffer);
            f.helper.assertTrue(!buffer.isReadable(), "Payload left unread bytes: " + packet.getClass().getSimpleName());
            return decoded;
        } finally {
            buffer.release();
        }
    }
}
