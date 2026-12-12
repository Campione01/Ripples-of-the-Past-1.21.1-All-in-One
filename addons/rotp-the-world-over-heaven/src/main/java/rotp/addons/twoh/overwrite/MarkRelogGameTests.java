package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** US2-D08 (TW-LST-1): living marks follow the player data through a logout and the next login. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MarkRelogGameTests {
    private static final String SAVED_MARKS = "rotp_twoh:living_marks";

    private MarkRelogGameTests() {}

    @GameTest(template = "empty", batch = "twoh_us_d08_relog", timeoutTicks = 200)
    public static void usD08LivingMarksComeBackAfterRelog(GameTestHelper helper) {
        var fixture = new Fixture(helper, "TwohRelogMarks", TwohConfig.UNLIMITED);
        FakePlayer first = fixture.join(null);
        List<LivingEntity> cows = fixture.markCows(first, 6);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(first));
        helper.assertTrue(OverwriteMarks.marks(first).isEmpty(), "US2-D08 fixture: logout left the marks in memory");

        CompoundTag data = first.saveWithoutId(new CompoundTag());
        ListTag saved = savedMarks(data);
        helper.assertTrue(saved.size() == cows.size(),
                "US2-D08: logout did not save the living marks into the player data, saved=" + saved.size());
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (int i = 0; i < cows.size(); i++) {
            LivingEntity cow = cows.get(i);
            CompoundTag row = saved.getCompound(i);
            UUID target = UUIDUtil.CODEC.parse(NbtOps.INSTANCE, row.get("target")).result().orElse(null);
            Component name = ComponentSerialization.CODEC.parse(ops, row.get("name")).result().orElse(null);
            Vec3 position = Vec3.CODEC.parse(NbtOps.INSTANCE, row.get("position")).result().orElse(null);
            helper.assertTrue(cow.getUUID().equals(target) && cow.getName().equals(name)
                            && "minecraft:cow".equals(row.getString("type"))
                            && helper.getLevel().dimension().location().toString().equals(row.getString("dimension"))
                            && position != null && position.distanceTo(cow.position()) < 1e-6,
                    "US2-D08: saved mark " + i + " lacks its identity, last name, kind, dimension or position: " + row);
        }

        cows.get(4).discard();
        LivingEntity late = cows.get(5);
        CompoundTag lateData = late.saveWithoutId(new CompoundTag());
        late.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        first.discard();
        FakePlayer second = fixture.join(data);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(second));
        helper.assertTrue(ids(OverwriteMarks.marks(second)).equals(uuids(cows.subList(0, 4))),
                "US2-D08: relogging lost the loaded living marks, got " + ids(OverwriteMarks.marks(second)));
        // The creature whose chunk loads after the login.
        LivingEntity reloaded = EntityType.COW.create(helper.getLevel());
        reloaded.load(lateData);
        fixture.add(reloaded);

        helper.runAfterDelay(30, () -> {
            var expected = new ArrayList<>(uuids(cows.subList(0, 4)));
            expected.add(late.getUUID());
            helper.assertTrue(ids(OverwriteMarks.marks(second)).equals(expected),
                    "US2-D08: a creature loading after the login did not get its mark back, or a gone one kept it: "
                            + ids(OverwriteMarks.marks(second)));
            var records = ReviveRecords.get(helper.getLevel().getServer());
            helper.assertTrue(records.live(second.getUUID(), cows.getFirst().getUUID()) != null,
                    "US2-D08: a restored mark has no revival snapshot, so its death would leave no record");
            LivingEntity dying = cows.get(1);
            dying.kill();
            helper.assertTrue(!OverwriteMarks.hasMark(second, dying) && records.deadFor(second.getUUID()).stream()
                            .anyMatch(row -> row.identity().equals(dying.getUUID())),
                    "US2-D08: the death of a restored mark did not become a death record");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(second));
            var again = new ArrayList<UUID>();
            ListTag resaved = savedMarks(second.saveWithoutId(new CompoundTag()));
            for (int i = 0; i < resaved.size(); i++) {
                again.add(UUIDUtil.CODEC.parse(NbtOps.INSTANCE, resaved.getCompound(i).get("target")).result().orElse(null));
            }
            helper.assertTrue(again.equals(List.of(cows.get(0).getUUID(), cows.get(2).getUUID(), cows.get(3).getUUID(),
                            late.getUUID())),
                    "US2-D08: the next logout must save the living marks and leave out the dead and the gone, got " + again);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_us_d08_limit", timeoutTicks = 200)
    public static void usD08RestoredMarksMeetTheServerLimit(GameTestHelper helper) {
        var fixture = new Fixture(helper, "TwohRelogLimit", TwohConfig.UNLIMITED);
        FakePlayer first = fixture.join(null);
        List<LivingEntity> cows = fixture.markCows(first, 5);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(first));
        CompoundTag data = first.saveWithoutId(new CompoundTag());
        first.discard();
        TwohConfig.MAX_ENTITY_MARKS.set(3);
        FakePlayer second = fixture.join(data);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(second));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(ids(OverwriteMarks.marks(second)).equals(uuids(cows.subList(2, 5))),
                    "US2-D08: the restored marks must keep the three newest under a server limit of 3, got "
                            + ids(OverwriteMarks.marks(second)));
            helper.succeed();
        });
    }

    private static ListTag savedMarks(CompoundTag player) {
        return player.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getList(SAVED_MARKS, Tag.TAG_COMPOUND);
    }

    private static List<UUID> ids(List<OverwriteMarks.Mark> marks) {
        return marks.stream().map(OverwriteMarks.Mark::targetId).toList();
    }

    private static List<UUID> uuids(List<LivingEntity> entities) {
        return entities.stream().map(Entity::getUUID).toList();
    }

    private static final class Fixture {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final GameProfile profile;
        private final List<Entity> entities = new ArrayList<>();
        @Nullable private FakePlayer author;

        private Fixture(GameTestHelper helper, String name, int limit) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.profile = new GameProfile(UUID.randomUUID(), name);
            int previous = TwohConfig.maxEntityMarks();
            TwohConfig.MAX_ENTITY_MARKS.set(limit);
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(previous); }
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(previous); }
                @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
            });
        }

        private FakePlayer join(@Nullable CompoundTag data) {
            var player = new FakePlayer(level, profile);
            TwohMockPlayer.connect(helper, player);
            if (data != null) {
                player.load(data);
            }
            if (!TheWorldOverHeavenAddon.isTwoh(player)) {
                PowerClass.STAND.attachGet(player).setStandInstance(
                        Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            }
            player.setPos(helper.absolutePos(new BlockPos(1, 1, 1)).getCenter());
            add(player);
            author = player;
            return player;
        }

        private List<LivingEntity> markCows(FakePlayer by, int count) {
            List<LivingEntity> cows = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                LivingEntity cow = EntityType.COW.create(level);
                cow.setCustomName(Component.literal(profile.getName() + " " + i));
                cow.setPos(helper.absolutePos(new BlockPos(1 + i, 1, 3)).getCenter());
                add(cow);
                cows.add(cow);
                helper.assertTrue(OverwriteMarks.contact(by, cow), "US2-D08 fixture: touch " + (i + 1) + " was refused");
            }
            helper.assertTrue(ids(OverwriteMarks.marks(by)).equals(uuids(cows)), "US2-D08 fixture: the marks were not set");
            return cows;
        }

        private void add(Entity entity) {
            helper.assertTrue(level.addFreshEntity(entity), "US2-D08 fixture: could not add " + entity.getType());
            entities.add(entity);
        }

        private void close(int previousLimit) {
            TwohConfig.MAX_ENTITY_MARKS.set(previousLimit);
            if (author != null) {
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(author));
            }
            for (Entity entity : entities.reversed()) {
                entity.discard();
            }
        }
    }
}
