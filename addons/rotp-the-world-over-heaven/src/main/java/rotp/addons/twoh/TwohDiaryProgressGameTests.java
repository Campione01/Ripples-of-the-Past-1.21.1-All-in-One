package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.DiaryPaths.Path;
import rotp.addons.twoh.item.DioDiaryItem.DiaryStar;
import rotp.addons.twoh.net.DiaryCuePayload;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulCreditedEvent;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.SummonedStand.BlankSummonedStand;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDiaryProgressGameTests {
    private static final String BATCH = "twoh_diary_progress";
    private static final ResourceLocation WORLD = ResourceLocation.parse("jojo_ripples:the_world");
    private static final ResourceLocation TWOH = ResourceLocation.parse("rotp_twoh:the_world_over_heaven");
    private static final ResourceLocation SHADOW = ResourceLocation.parse("rotp_shadowtheworld:shadowtheworld");
    private static final ResourceLocation WHITESNAKE = ResourceLocation.parse("rotp_whitesnake:whitesnake");
    private static final ResourceLocation C_MOON = ResourceLocation.parse("rotp_cm:cmoon");
    private static final ResourceLocation MADE_IN_HEAVEN = ResourceLocation.parse("rotp_mih:made_in_heaven");
    private static final ResourceLocation REIMAGINED = ResourceLocation.parse("cmoon_rm:cmoon");
    private static final ResourceLocation OTHER_RITE = ResourceLocation.parse("rotp_twoh:cmoon_heaven");
    private static final ResourceLocation HEAVEN_RITE = ResourceLocation.parse("rotp_waytoheaven:cmoon_heaven");
    private static final ResourceLocation ONE_LEFT = ResourceLocation.parse("rotp_twoh:twoh.voice.diary_one_left");

    private TwohDiaryProgressGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void b26DiaryPathsFollowConfiguredIds(GameTestHelper helper) {
        var previous = TwohConfig.WHITESNAKE_PATH_STANDS.get();
        try (var holder = new RecordingPlayer(helper)) {
            TwohConfig.WHITESNAKE_PATH_STANDS.set(TwohConfig.WHITESNAKE_PATH_STANDS.getDefault());
            helper.assertTrue(DiaryPaths.pathOf(WORLD) == Path.OVER_HEAVEN
                    && DiaryPaths.pathOf(TWOH) == Path.OVER_HEAVEN, "The World and TWOH must read Over Heaven");
            helper.assertTrue(TwohConfig.whitesnakePathStands().equals(Set.of(WHITESNAKE, C_MOON, MADE_IN_HEAVEN))
                    && DiaryPaths.pathOf(WHITESNAKE) == Path.WHITESNAKE
                    && DiaryPaths.pathOf(C_MOON) == Path.WHITESNAKE
                    && DiaryPaths.pathOf(MADE_IN_HEAVEN) == Path.WHITESNAKE,
                    "The default Whitesnake path must only include the three original Stand ids");
            helper.assertTrue(DiaryPaths.pathOf(REIMAGINED) == Path.NONE
                    && DiaryPaths.pathOf(SHADOW) == Path.NONE
                    && DiaryPaths.pathOf(ModStands.STAR_PLATINUM.get().getId()) == Path.NONE
                    && DiaryPaths.pathOf(null) == Path.NONE, "These Stand ids must not read a diary by default");

            ItemStack diary = holder.carryDiary();
            holder.give(WHITESNAKE);
            killSinner(helper, holder);
            helper.assertTrue(SinnerSoulLedger.effective(diary) == 0, "Whitesnake recorded a soul in a diary");
            StandType shadow = StandType.fromId(SHADOW);
            if (shadow != null) {
                helper.assertTrue(TwohAwakening.playerRoll(holder, ModStands.STAR_PLATINUM.get()) == shadow,
                        "The carried diary must still choose Shadow The World");
            }
            else {
                StandType fixtureShadow = testStand(SHADOW);
                helper.assertTrue(TwohAwakening.choose(TwohAwakening.carriesDiary(holder),
                        ModStands.STAR_PLATINUM.get(), fixtureShadow, false) == fixtureShadow,
                        "The carried diary must choose a supplied Shadow The World");
            }

            TwohConfig.WHITESNAKE_PATH_STANDS.set(List.of(REIMAGINED.toString(), "Invalid Stand Id"));
            helper.assertTrue(TwohConfig.whitesnakePathStands().equals(Set.of(REIMAGINED))
                    && DiaryPaths.pathOf(REIMAGINED) == Path.WHITESNAKE
                    && DiaryPaths.pathOf(C_MOON) == Path.NONE && DiaryPaths.pathOf(WORLD) == Path.OVER_HEAVEN,
                    "The configured list must replace Whitesnake readers and skip invalid ids");
        }
        finally {
            TwohConfig.WHITESNAKE_PATH_STANDS.set(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b27OverHeavenCreditCuesReachOnlyHolder(GameTestHelper helper) {
        boolean previousVoice = TwohConfig.DIARY_PROGRESS_VOICE.get();
        try (var holder = new RecordingPlayer(helper); var tracker = new RecordingPlayer(helper)) {
            TwohConfig.DIARY_PROGRESS_VOICE.set(true);
            var level = helper.getLevel();
            level.addNewPlayer(holder);
            TwohTestIsolation.of(helper).guard(holder, tracker);
            var tracked = level.getChunkSource().chunkMap.entityMap.get(holder.getId());
            helper.assertTrue(tracked != null, "Fixture must have a real tracking entry for the holder");
            tracked.seenBy.add(tracker.connection);
            try {
                ItemStack diary = holder.carryDiary();
                TwohDiaryProgress.observe(holder, 0);
                holder.give(WORLD);
                TwohDiaryProgress.observe(holder, 20);
                assertCues(helper, holder, new DiaryCuePayload(0, List.of(1)));

                SinnerSoulLedger.addWildcard(diary, 34);
                killSinner(helper, holder);
                helper.assertTrue(SinnerSoulLedger.effective(diary) == 35 && holder.voice.equals(List.of(ONE_LEFT)),
                        "The 35th real credit must still send the single legacy one-left voice");
                assertCues(helper, holder);
                killSinner(helper, holder);
                helper.assertTrue(SinnerSoulLedger.effective(diary) == 36 && holder.voice.equals(List.of(ONE_LEFT)),
                        "Diary completion must not also send the legacy complete voice");
                assertCues(helper, holder, new DiaryCuePayload(0, List.of(3, 5, 6)));
                helper.assertTrue(tracker.cues.isEmpty() && tracker.voice.isEmpty(),
                        "The tracked holder's packets reached a tracker");
            }
            finally {
                tracked.seenBy.remove(tracker.connection);
            }
        }
        finally {
            TwohConfig.DIARY_PROGRESS_VOICE.set(previousVoice);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b27OverHeavenPlaceMoonAndReadiness(GameTestHelper helper) {
        var level = helper.getLevel();
        long previousTime = level.getDayTime();
        int previousX = TwohConfig.HEAVEN_PLACE_X.get();
        int previousZ = TwohConfig.HEAVEN_PLACE_Z.get();
        int previousRadius = TwohConfig.HEAVEN_PLACE_RADIUS.get();
        String previousDimension = TwohConfig.HEAVEN_PLACE_DIMENSION.get();
        boolean previousPlace = TwohConfig.ASCENSION_NEEDS_PLACE.get();
        boolean previousMoon = TwohConfig.ASCENSION_NEEDS_NEW_MOON.get();
        boolean previousVoice = TwohConfig.DIARY_PROGRESS_VOICE.get();
        boolean previousEnabled = TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.get();
        var friend = EntityType.WOLF.create(level);
        try (var holder = new RecordingPlayer(helper)) {
            BlockPos center = helper.absolutePos(BlockPos.ZERO);
            TwohConfig.HEAVEN_PLACE_X.set(center.getX());
            TwohConfig.HEAVEN_PLACE_Z.set(center.getZ());
            TwohConfig.HEAVEN_PLACE_RADIUS.set(4);
            TwohConfig.HEAVEN_PLACE_DIMENSION.set(level.dimension().location().toString());
            TwohConfig.ASCENSION_NEEDS_PLACE.set(true);
            TwohConfig.ASCENSION_NEEDS_NEW_MOON.set(true);
            TwohConfig.DIARY_PROGRESS_VOICE.set(true);
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            level.setDayTime(4 * 24_000L + 6_000L);
            Vec3 inside = new Vec3(center.getX() + 0.5, level.getMaxBuildHeight() - 3, center.getZ() + 0.5);
            Vec3 outside = inside.add(5, 0, 0);
            holder.setPos(outside);
            holder.give(WORLD).setSummonedStand(new BlankSummonedStand());
            ItemStack diary = holder.carryDiary();
            TwohDiaryProgress.observe(holder, 0);
            assertCues(helper, holder);

            holder.setPos(inside);
            TwohDiaryProgress.observe(holder, 20);
            assertCues(helper, holder);
            SinnerSoulLedger.addWildcard(diary, SinnerQuotas.current().total());
            TwohDiaryProgress.observe(holder, 40);
            assertCues(helper, holder);

            holder.setPos(outside);
            TwohDiaryProgress.observe(holder, 60);
            holder.setPos(inside);
            TwohDiaryProgress.observe(holder, 80);
            var placeCue = new DiaryCuePayload(0, List.of(7, 8));
            assertCues(helper, holder, placeCue);

            level.setDayTime(4 * 24_000L + 18_000L);
            TwohDiaryProgress.observe(holder, 100);
            assertCues(helper, holder, new DiaryCuePayload(0, List.of(9)));

            ItemStack ready = diary.copy();
            ready.set(TwohItems.DIARY_STAR.get(), new DiaryStar(new ItemStack(Items.NETHER_STAR)));
            holder.setItemInHand(InteractionHand.OFF_HAND, ready);
            friend.tame(holder);
            friend.setPos(inside.add(0, 0, 1));
            level.addFreshEntity(friend);
            for (var id : TwohAscensionRequirements.settings().advancements()) {
                var advancement = level.getServer().getAdvancements().get(id);
                var progress = holder.getAdvancements().getOrStartProgress(advancement);
                advancement.value().criteria().keySet().forEach(progress::grantProgress);
            }
            TwohDiaryProgress.observe(holder, 120);
            assertCues(helper, holder, new DiaryCuePayload(0, List.of(10)));

            level.setDayTime(4 * 24_000L + 6_000L);
            holder.setPos(outside);
            TwohDiaryProgress.observe(holder, 140);
            holder.setPos(inside);
            TwohDiaryProgress.observe(holder, 160);
            assertCues(helper, holder);

            holder.setPos(outside);
            TwohDiaryProgress.observe(holder, 6060);
            holder.setPos(inside);
            TwohDiaryProgress.observe(holder, 6080);
            assertCues(helper, holder, placeCue);
        }
        finally {
            friend.discard();
            level.setDayTime(previousTime);
            TwohConfig.HEAVEN_PLACE_X.set(previousX);
            TwohConfig.HEAVEN_PLACE_Z.set(previousZ);
            TwohConfig.HEAVEN_PLACE_RADIUS.set(previousRadius);
            TwohConfig.HEAVEN_PLACE_DIMENSION.set(previousDimension);
            TwohConfig.ASCENSION_NEEDS_PLACE.set(previousPlace);
            TwohConfig.ASCENSION_NEEDS_NEW_MOON.set(previousMoon);
            TwohConfig.DIARY_PROGRESS_VOICE.set(previousVoice);
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(previousEnabled);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b27WhitesnakeCuesFollowRealRiteAction(GameTestHelper helper) {
        var priorPaths = TwohConfig.WHITESNAKE_PATH_STANDS.get();
        boolean priorVoice = TwohConfig.DIARY_PROGRESS_VOICE.get();
        try (var holder = new RecordingPlayer(helper); var withoutRite = new RecordingPlayer(helper)) {
            TwohConfig.WHITESNAKE_PATH_STANDS.set(TwohConfig.WHITESNAKE_PATH_STANDS.getDefault());
            TwohConfig.DIARY_PROGRESS_VOICE.set(true);
            holder.carryDiary();
            TwohDiaryProgress.observe(holder, 0);
            holder.give(WHITESNAKE);
            TwohDiaryProgress.observe(holder, 20);
            assertCues(helper, holder, new DiaryCuePayload(1, List.of(2)));

            ItemStack bone = new ItemStack(Items.BONE);
            holder.getInventory().setItem(1, bone);
            SinnerSoulLedger.addWildcard(bone, SinnerQuotas.current().total() - 2);
            creditTestBone(helper, holder, bone);
            assertCues(helper, holder);
            creditTestBone(helper, holder, bone);
            helper.assertTrue(SinnerSoulLedger.isComplete(bone), "The test bone received no final credit");
            assertCues(helper, holder, new DiaryCuePayload(1, List.of(3)));

            StandPower power = holder.give(C_MOON);
            TwohDiaryProgress.observe(holder, 40);
            assertCues(helper, holder, new DiaryCuePayload(1, List.of(4, 5, 6)));

            StandEntity stand = ModEntityTypes.THE_WORLD_STAND.get().create(helper.getLevel());
            helper.assertTrue(stand != null, "Fixture must create a Stand action slot");
            power.setSummonedStand(stand);
            try {
                setRite(holder, stand, OTHER_RITE);
                TwohDiaryProgress.observe(holder, 60);
                assertCues(helper, holder);

                setRite(holder, stand, HEAVEN_RITE);
                TwohDiaryProgress.observe(holder, 80);
                TwohDiaryProgress.observe(holder, 100);
                assertCues(helper, holder, new DiaryCuePayload(1, List.of(7, 8, 9)));
                LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
                TwohDiaryProgress.observe(holder, 120);
                setRite(holder, stand, HEAVEN_RITE);
                TwohDiaryProgress.observe(holder, 140);
                assertCues(helper, holder);
            }
            finally {
                power.setSummonedStand(null);
                stand.discard();
            }
            holder.give(MADE_IN_HEAVEN);
            TwohDiaryProgress.observe(holder, 160);
            assertCues(helper, holder, new DiaryCuePayload(1, List.of(10)));

            withoutRite.carryDiary();
            withoutRite.give(C_MOON);
            TwohDiaryProgress.observe(withoutRite, 0);
            withoutRite.give(MADE_IN_HEAVEN);
            TwohDiaryProgress.observe(withoutRite, 20);
            assertCues(helper, withoutRite, new DiaryCuePayload(1, List.of(7, 8, 9, 10)));
        }
        finally {
            TwohConfig.WHITESNAKE_PATH_STANDS.set(priorPaths);
            TwohConfig.DIARY_PROGRESS_VOICE.set(priorVoice);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b27NoDiaryNoVoiceAndReimaginedSuppressCues(GameTestHelper helper) {
        var priorPaths = TwohConfig.WHITESNAKE_PATH_STANDS.get();
        boolean priorVoice = TwohConfig.DIARY_PROGRESS_VOICE.get();
        try (var holder = new RecordingPlayer(helper)) {
            TwohConfig.WHITESNAKE_PATH_STANDS.set(TwohConfig.WHITESNAKE_PATH_STANDS.getDefault());
            TwohConfig.DIARY_PROGRESS_VOICE.set(true);
            TwohDiaryProgress.observe(holder, 0);
            holder.give(WORLD);
            TwohDiaryProgress.observe(holder, 20);
            assertCues(helper, holder);
            holder.carryDiary();
            TwohDiaryProgress.observe(holder, 40);
            assertCues(helper, holder);

            holder.give(REIMAGINED);
            TwohDiaryProgress.observe(holder, 60);
            ItemStack bone = new ItemStack(Items.BONE);
            SinnerSoulLedger.addWildcard(bone, SinnerQuotas.current().total() - 1);
            creditTestBone(helper, holder, bone);
            assertCues(helper, holder);

            TwohConfig.DIARY_PROGRESS_VOICE.set(false);
            holder.give(WORLD);
            TwohDiaryProgress.observe(holder, 80);
            TwohConfig.DIARY_PROGRESS_VOICE.set(true);
            TwohDiaryProgress.observe(holder, 100);
            assertCues(helper, holder);
        }
        finally {
            TwohConfig.WHITESNAKE_PATH_STANDS.set(priorPaths);
            TwohConfig.DIARY_PROGRESS_VOICE.set(priorVoice);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b28OffPathSkipsInventoryAndLogoutDropsState(GameTestHelper helper) {
        boolean previousVoice = TwohConfig.DIARY_PROGRESS_VOICE.get();
        try (var holder = new RecordingPlayer(helper)) {
            TwohConfig.DIARY_PROGRESS_VOICE.set(true);
            holder.inventoryReads = 0;
            TwohDiaryProgress.observe(holder, 0);
            TwohDiaryProgress.observe(holder, 20);
            helper.assertTrue(holder.inventoryReads == 0, "Off-path passes must skip the inventory");

            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(holder));
            holder.carryDiary();
            holder.give(WORLD);
            holder.inventoryReads = 0;
            TwohDiaryProgress.observe(holder, 40);
            helper.assertTrue(holder.inventoryReads == 1, "An eligible pass must scan the inventory once");
            assertCues(helper, holder);
        }
        finally {
            TwohConfig.DIARY_PROGRESS_VOICE.set(previousVoice);
        }
        helper.succeed();
    }

    private static void killSinner(GameTestHelper helper, ServerPlayer killer) {
        var victim = EntityType.PILLAGER.create(helper.getLevel());
        SinnerVessels.onLivingDeath(new LivingDeathEvent(victim, killer.damageSources().playerAttack(killer)));
    }

    private static void creditTestBone(GameTestHelper helper, ServerPlayer killer, ItemStack bone) {
        var victim = EntityType.PILLAGER.create(helper.getLevel());
        var kind = SinnerQuotas.kindOf(victim.getType()).orElseThrow();
        var result = SinnerSoulLedger.credit(bone, victim);
        NeoForge.EVENT_BUS.post(new SinnerSoulCreditedEvent(killer, victim, bone, kind, result));
    }

    private static void setRite(ServerPlayer holder, StandEntity stand, ResourceLocation typeId) {
        var type = new AbilityType<>(typeId, RiteAction::new);
        var ability = type.createInstance(new AbilityId(PowerClass.STAND, C_MOON, "cmoon_heaven"));
        var action = ability.initActionOnAbilityUse(holder.level(), holder, stand, null);
        LivingComponentAction.getComponent(stand).setAction(action, holder, SyncType.NO_SYNC);
    }

    private static StandType testStand(ResourceLocation id) {
        return new StandType(null, new MovesetBuilder(), id);
    }

    private static void assertCues(GameTestHelper helper, RecordingPlayer holder, DiaryCuePayload... expected) {
        helper.assertTrue(holder.cues.equals(List.of(expected)),
                "Expected diary cue packets " + List.of(expected) + ", got " + holder.cues);
        holder.cues.clear();
    }

    private static final class RiteAction extends EntityActionAbility {
        RiteAction(AbilityType<?> type, AbilityId id) {
            super(type, id, EntityActionInstance::new);
            setDefaultPhaseLength(ActionPhase.PERFORM, 200);
        }
    }

    private static final class RecordingPlayer extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;
        private final List<DiaryCuePayload> cues = new ArrayList<>();
        private final List<ResourceLocation> voice = new ArrayList<>();
        private int inventoryReads;

        RecordingPlayer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), "a43" + UUID.randomUUID().toString().substring(0, 8)),
                    ClientInformation.createDefault());
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom) {
                        if (custom.payload() instanceof DiaryCuePayload cue) {
                            cues.add(cue);
                        }
                        if (custom.payload() instanceof PlayVoiceLinePacket line) {
                            voice.add(line.sound().value().getLocation());
                        }
                    }
                }
            };
            setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }

        ItemStack carryDiary() {
            ItemStack diary = TwohItems.DIO_DIARY.toStack();
            getInventory().setItem(9, diary);
            return diary;
        }

        StandPower give(ResourceLocation id) {
            var type = StandType.fromId(id);
            StandPower power = PowerClass.STAND.attachGet(this);
            power.setStand(type != null ? type : testStand(id));
            return power;
        }

        @Override
        public Inventory getInventory() {
            inventoryReads++;
            return super.getInventory();
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(this));
            var power = StandPower.get(this);
            if (power != null) {
                power.setSummonedStand(null);
                power.setStand(null);
            }
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
