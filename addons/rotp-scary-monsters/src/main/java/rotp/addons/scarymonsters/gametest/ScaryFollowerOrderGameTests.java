package rotp.addons.scarymonsters.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.CreatureAim;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;

import rotp.core.api.creature.FollowerRow;
import rotp.core.client.ui.utils.SearchQuery;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryFollowerOrderGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TIMEOUT = 120 + GameTestChunkTickets.WAIT_TICKS;
    private static final ResourceLocation FOLLOWER_MENU = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "follower");

    private ScaryFollowerOrderGameTests() {}

    @GameTest(template = "empty", batch = "scary_panel_pose", timeoutTicks = TIMEOUT)
    public static void followersOfferAndReplaceTheNamedSourcePoseModes(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "PanelPose")) {
                var replies = observeRoster(f);
                var dinosaur = objectDinosaur(f, f.at(2, 0, 0), Blocks.CHEST.defaultBlockState(), "table_ankylo",
                        SourceClass.CONTAINER);
                var pose = DinosaurOrders.POSE_AS_SOURCE.get();
                ClFollowerPanelPacket.list().handle(f.owner);
                h.assertTrue(offered(lastReply(h, replies), dinosaur, pose.id()), "Followers did not offer source posing");
                h.assertTrue(pose.modes().equals(List.of("on_use", "on_approach", "on_order")),
                        "Followers source pose modes are missing or out of order: " + pose.modes());
                f.power.setStamina(f.power.getMaxStamina());
                var cooldown = ScaryMonstersConfig.POSE_COOLDOWN_SECONDS;
                double previous = cooldown.get();
                cooldown.set(0.0D);
                try {
                    var ids = List.of(dinosaur.getUUID());
                    for (String mode : List.of("on_approach", "on_order")) {
                        send(f, ClFollowerPanelPacket.order(ids, pose.id(), OrderParam.mode(mode)));
                        h.assertTrue(!lastReply(h, replies).refused() && CreatureDisguise.isHeld(dinosaur),
                                "The Followers mode did not pose the dinosaur: " + mode);
                        assertPoseMode(h, dinosaur, mode);
                    }
                    send(f, ClFollowerPanelPacket.order(ids, pose.id(), OrderParam.mode("on_sneeze")));
                    assertRefused(h, lastReply(h, replies), CreatureOrders.REFUSED_BAD_PARAM);
                    assertPoseMode(h, dinosaur, "on_order");
                    h.assertTrue(ScaryMonstersService.revealDinosaurs(f.owner) == 1 && !CreatureDisguise.isHeld(dinosaur),
                            "The owner's Reveal slot did not end the Followers pose");
                } finally {
                    cooldown.set(previous);
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_panel_aim", timeoutTicks = TIMEOUT)
    public static void followersAndTheDinosaurPageIssueSelfDestructAtTheApprovedAim(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "PanelAim")) {
                var replies = observeRoster(f);
                var dinosaur = objectDinosaur(f, f.at(0, 0, 2), Blocks.TNT.defaultBlockState(), "blast_raptor",
                        SourceClass.EXPLOSIVE);
                var target = f.mob(EntityType.ZOMBIE, f.at(6, 0, 0));
                var other = f.mob(EntityType.ZOMBIE, f.at(6, 0, 3));
                target.setCustomName(Component.literal("Aimed zombie"));
                f.stand.moveTo(f.at(-3, 0, 0));
                ScaryMakeDinosaurGameTests.aim(f, target.getEyePosition());
                var hit = CreatureAim.aim(f.owner);
                h.assertTrue(hit instanceof EntityHitResult entity && entity.getEntity() == target,
                        "The shared aim did not hit the named zombie");
                send(f, ClFollowerPanelPacket.list(((EntityHitResult) hit).getEntity().getId()));
                var roster = roundTrip(f, TrFollowerRosterPacket.Handler.STREAM_CODEC, lastReply(h, replies));
                var aim = new TrFollowerRosterPacket.Aimed(target.getUUID(), target.getId(),
                        BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.ZOMBIE), target.getName());
                var type = DinosaurOrders.SELF_DESTRUCT.getId();
                var ids = List.of(dinosaur.getUUID());
                h.assertTrue(roster.full() && aim.equals(roster.aimed()) && offered(roster, dinosaur, type),
                        "Followers lost the aimed zombie or the TNT dinosaur's self-destruct order");

                var request = ClFollowerPanelPacket.order(ids, type, OrderParam.entity(roster.aimed().id()));
                send(f, ClFollowerPanelPacket.order(ids, type, OrderParam.entity(other.getUUID())));
                assertRefused(h, lastReply(h, replies), CreatureOrders.REFUSED_NO_TARGET);
                var wall = BlockPos.containing(f.at(3, 0, 0));
                var lower = f.level.getBlockState(wall);
                var upper = f.level.getBlockState(wall.above());
                try {
                    f.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                    f.level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
                    h.assertTrue(!CreatureAim.isPanelTarget(f.owner, target), "The wall did not block the shared aim");
                    send(f, request);
                    assertRefused(h, lastReply(h, replies), CreatureOrders.REFUSED_NO_TARGET);
                    h.assertTrue(!CreatureOrders.has(dinosaur, type), "An unapproved target reached self-destruct");
                } finally {
                    f.level.setBlockAndUpdate(wall, lower);
                    f.level.setBlockAndUpdate(wall.above(), upper);
                }
                send(f, request);
                assertSelfDestruct(h, dinosaur, aim, lastReply(h, replies));
                send(f, ClFollowerPanelPacket.cancel(ids, type));
                h.assertTrue(!CreatureOrders.has(dinosaur, type), "The overall-panel order was not cancelled");

                send(f, ClFollowerPanelPacket.open(dinosaur.getUUID()));
                var page = lastReply(h, replies);
                h.assertTrue(!page.full() && !page.refused() && aim.equals(page.aimed())
                                && f.owner.containerMenu != f.owner.inventoryMenu
                                && FOLLOWER_MENU.equals(BuiltInRegistries.MENU.getKey(f.owner.containerMenu.getType())),
                        "The dinosaur page did not retain the roster's aimed entity");
                send(f, ClFollowerPanelPacket.order(ids, type, OrderParam.entity(page.aimed().id())));
                assertSelfDestruct(h, dinosaur, aim, lastReply(h, replies));
                f.owner.closeContainer();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_panel_names", timeoutTicks = TIMEOUT)
    public static void followersShowAndFindTheLocalizedDinosaurKind(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "PanelNames")) {
                var replies = observeRoster(f);
                var raptor = rosterDinosaur(f, "velociraptor", 2);
                var brachiosaurus = rosterDinosaur(f, "brachiosaurus", 5);
                var pteranodon = rosterDinosaur(f, "pteranodon", 8);
                var plesiosaur = rosterDinosaur(f, "plesiosaurus", 11);
                var custom = Component.literal("Longneck");
                brachiosaurus.setCustomName(custom);
                send(f, ClFollowerPanelPacket.list());
                var roster = roundTrip(f, TrFollowerRosterPacket.Handler.STREAM_CODEC, lastReply(h, replies));
                h.assertTrue(roster.full() && !roster.refused(), "The server declined the Followers list");
                List<FollowerRow> rows = new ArrayList<>();
                for (var dinosaur : List.of(raptor, brachiosaurus, pteranodon, plesiosaur)) {
                    rows.add(roster.rows().stream().filter(row -> row.id().equals(dinosaur.getUUID()))
                            .findFirst().orElseThrow(() -> new IllegalStateException("Missing roster row for " + dinosaur.getKindId())));
                }

                assertDinosaurSearch(h, rows, "en_us", " (", ")",
                        List.of("Velociraptor", "Brachiosaurus", "Pteranodon", "Plesiosaurus"));
                assertDinosaurSearch(h, rows, "zh_cn", "（", "）",
                        List.of("伶盗龙", "腕龙", "无齿翼龙", "蛇颈龙"));
                assertDinosaurSearch(h, rows, "zh_tw", "（", "）",
                        List.of("迅猛龍", "腕龍", "無齒翼龍", "蛇頸龍"));

                h.assertTrue(raptor.getCustomName() == null && custom.equals(brachiosaurus.getCustomName()),
                        "The Followers panel changed a dinosaur's custom name");
            }
            h.succeed();
        });
    }

    private static ScaryDinosaurEntity rosterDinosaur(Fixture f, String id, int x) {
        var kind = DinosaurKinds.get(false, DinosaurKinds.id(id));
        var dinosaur = f.mob(ScaryMonstersService.dinosaurType(kind.body()), f.at(x, 0, 0));
        dinosaur.initialize(ScaryDinosaurType.MEDIUM, kind, 1, 1);
        dinosaur.setOwnerUuid(f.owner.getUUID());
        return dinosaur;
    }

    private static void assertDinosaurSearch(GameTestHelper helper, List<FollowerRow> rows, String locale,
            String opening, String closing, List<String> kinds) {
        Language previous = Language.getInstance();
        Map<String, String> translations = new HashMap<>();
        String resource = "/assets/scary_monsters/lang/" + locale + ".json";
        try (var stream = ScaryMonstersAddon.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing language resource " + resource);
            Language.loadFromJson(stream, translations::put);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        Language.inject(new Language() {
            @Override public String getOrDefault(String key, String fallback) {
                return translations.getOrDefault(key, previous.getOrDefault(key, fallback));
            }
            @Override public boolean has(String key) { return translations.containsKey(key) || previous.has(key); }
            @Override public boolean isDefaultRightToLeft() { return false; }
            @Override public FormattedCharSequence getVisualOrder(FormattedText text) { return previous.getVisualOrder(text); }
        });
        try {
            for (int index = 0; index < rows.size(); index++) {
                var row = rows.get(index);
                var type = BuiltInRegistries.ENTITY_TYPE.get(row.type());
                String typeName = type.getDescription().getString();
                String base = index == 1 ? "Longneck" : typeName;
                String expected = base + opening + kinds.get(index) + closing;
                String actual = row.name() == null ? typeName : row.name().getString();
                helper.assertTrue(expected.equals(actual),
                        "G5-D12 " + locale + " expected " + expected + ", received " + actual);
                if (index != 1) {
                    helper.assertTrue(row.name().getContents() instanceof TranslatableContents contents
                                    && type.getDescriptionId().equals(contents.getKey()),
                            "The Followers title would repeat the generic entity type for " + actual);
                }
                for (int query = 0; query < kinds.size(); query++) {
                    helper.assertTrue(matchesRosterSearch(row, typeName, kinds.get(query)) == (query == index),
                            "G5-D12 " + locale + " search for " + kinds.get(query) + " incorrectly filtered " + actual);
                }
                LOGGER.info("SCARY_D12_FOLLOWER_KIND_PASS locale={} title={} search={}", locale, actual, kinds.get(index));
            }
        } finally {
            Language.inject(previous);
        }
    }

    // The core filter is package-private but requires no GUI. Exercise the same matcher a client calls.
    private static boolean matchesRosterSearch(FollowerRow row, String typeName, String query) {
        try {
            Class<?> filter = Class.forName("rotp.core.client.ui.screen.follower.FollowerRosterFilter");
            var matches = filter.getDeclaredMethod("matches", SearchQuery.class, FollowerRow.class, String.class, String.class);
            matches.setAccessible(true);
            return (boolean) matches.invoke(null, SearchQuery.parse(query), row, typeName, null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not invoke the core Followers search", exception);
        }
    }


    private static ScaryDinosaurEntity objectDinosaur(Fixture f, Vec3 at, BlockState state, String kind, SourceClass source) {
        BlockPos pos = BlockPos.containing(at);
        f.level.setBlockAndUpdate(pos, state);
        var snapshot = ObjectSources.captureBlock(f.level, pos, state);
        ObjectSources.removeBlock(f.level, pos, state);
        var dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
        dinosaur.initialize(ScaryDinosaurType.MEDIUM, DinosaurKinds.get(false, DinosaurKinds.id(kind)), 1, 1);
        dinosaur.setPos(at);
        dinosaur.setOwnerUuid(f.owner.getUUID());
        dinosaur.setObjectSource(ObjectSources.BLOCK, snapshot);
        dinosaur.setSourceClasses(Set.of(source));
        f.helper.assertTrue(f.level.addFreshEntity(dinosaur), "Could not spawn the Followers fixture");
        return dinosaur;
    }

    private static boolean offered(TrFollowerRosterPacket roster, ScaryDinosaurEntity dinosaur, ResourceLocation type) {
        return roster.rows().stream().anyMatch(row -> row.id().equals(dinosaur.getUUID())
                && row.page() && row.offered().contains(type));
    }

    private static List<TrFollowerRosterPacket> observeRoster(Fixture f) {
        List<TrFollowerRosterPacket> replies = new ArrayList<>();
        f.owner.observePackets(packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof TrFollowerRosterPacket roster) {
                replies.add(roster);
            }
        });
        return replies;
    }

    private static TrFollowerRosterPacket lastReply(GameTestHelper helper, List<TrFollowerRosterPacket> replies) {
        helper.assertTrue(!replies.isEmpty(), "The server sent no Followers roster");
        return replies.getLast();
    }

    private static void send(Fixture f, ClFollowerPanelPacket ask) {
        roundTrip(f, ClFollowerPanelPacket.Handler.STREAM_CODEC, ask).handle(f.owner);
    }

    private static <T> T roundTrip(Fixture f, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T value) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
        try {
            codec.encode(buffer, value);
            T decoded = codec.decode(buffer);
            f.helper.assertTrue(buffer.readableBytes() == 0, "The Followers payload left unread bytes");
            return decoded;
        } finally {
            buffer.release();
        }
    }

    private static void assertPoseMode(GameTestHelper helper, ScaryDinosaurEntity dinosaur, String mode) {
        var poses = CreatureOrders.active(dinosaur).stream()
                .filter(order -> order.id().equals(DinosaurOrders.POSE_AS_SOURCE.getId())).toList();
        helper.assertTrue(poses.size() == 1 && mode.equals(poses.getFirst().param().mode()),
                "Followers did not replace the active pose with " + mode + ": " + poses);
    }

    private static void assertRefused(GameTestHelper helper, TrFollowerRosterPacket reply, String key) {
        helper.assertTrue(reply.refused() && reply.notice() != null && reply.notice().getContents() instanceof TranslatableContents text
                        && (OrderResult.REFUSAL_PREFIX + key).equals(text.getKey()), "Expected Followers refusal " + key);
    }

    private static void assertSelfDestruct(GameTestHelper helper, ScaryDinosaurEntity dinosaur, TrFollowerRosterPacket.Aimed aim,
            TrFollowerRosterPacket reply) {
        helper.assertTrue(!reply.refused() && CreatureOrders.active(dinosaur).stream().anyMatch(
                        order -> order.id().equals(DinosaurOrders.SELF_DESTRUCT.getId()) && aim.id().equals(order.param().entityId())),
                "Followers did not issue self-destruct at the approved crosshair target: " + reply.notice());
    }
}
