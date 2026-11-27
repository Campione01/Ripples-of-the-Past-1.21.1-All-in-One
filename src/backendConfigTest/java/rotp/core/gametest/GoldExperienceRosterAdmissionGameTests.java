package rotp.core.gametest;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.ObjectEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceChooseLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.GoldExperienceToothLifeformAbility;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceRosterAdmissionGameTests {
    private static final String RABBIT = "minecraft:rabbit";
    private static final String WOLF = "minecraft:wolf";

    private GoldExperienceRosterAdmissionGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void geRosterUsesServerPolicyAtEveryEntryPoint(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var standType = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("gold_experience"));
        var user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GE-roster-test"));
        user.setGameMode(GameType.SURVIVAL);
        var connection = new RosterConnection(level, user);
        user.connection = connection;
        var context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] {IPayloadContext.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("player")) {
                        return user;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        var state = GoldExperienceLifeformState.get(user);
        var cow = EntityType.COW.create(level);
        var tooth = new ObjectEntity(level, ObjectEntity.Type.TOOTH);
        List<String> excluded = new ArrayList<>(List.of("budget_fixture:construct", "minecraft:zombie", "minecraft:warden",
                "jojo_ripples:character", "jojo_ripples:hamon_master"));
        excluded.add("jojo_ripples:rps_kid");
        excluded.add("jojo_ripples:coco_jumbo_turtle#stand");
        excluded.add("jojo_ripples:gold_experience_stand");
        excluded.add(GoldExperienceRosterFixtures.STAND_PART);
        try {
            var power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).status()
                    == StandPowerTransitions.Status.APPLIED, "Missing Gold Experience");
            power.setResolveLevel(3);
            power.getCurTypeData()._setSkillUnlocked("create_lifeform", true, false);
            helper.assertTrue(power.isAbilityUnlocked("create_lifeform"), "Missing Create Lifeform");
            var choose = (GoldExperienceChooseLifeformAbility) power.getAbility("choose_lifeform");
            var create = power.getAbility("create_lifeform");
            var chooseHandler = new ClGELifeformUiPacket.Handler(JojoMod.resLoc("cl_ge_lifeform_ui"));
            var selectHandler = new ClGELifeformButtonPacket.Handler(JojoMod.resLoc("cl_ge_lifeform"));

            for (String id : excluded) {
                var seen = GoldExperienceLifeforms.subtypeFromId(id).orElseThrow().create(level);
                try {
                    state.learnLifeformsForEntity(seen, level);
                    helper.assertTrue(state.hasMetLifeform(id) == id.equals("minecraft:zombie"),
                            "Encounter history did not match the observation policy for " + id);
                }
                finally {
                    seen.discard();
                }
            }

            List<String> beforeUnlock = state.metLifeformIdsForSync();
            user.getAbilities().instabuild = true;
            chooseHandler.handle(ClGELifeformUiPacket.unlockAll(), context);
            user.getAbilities().instabuild = false;
            helper.assertTrue(state.metLifeformIdsForSync().equals(beforeUnlock), "Legacy creative unlock wrote the survival list");
            state.deserializeNBT(level.registryAccess(), new CompoundTag());
            choose.onProgressionSkipped(power);
            helper.assertTrue(state.hasMetLifeform(RABBIT) && excluded.stream().noneMatch(state::hasMetLifeform),
                    "Progression skip did not apply the roster filter");

            for (String id : excluded) {
                CompoundTag legacy = new CompoundTag();
                legacy.putString("ChosenType", id);
                legacy.put("MetLifeforms", ids(id, WOLF, RABBIT));
                legacy.put("FavoritesMobs", ids(id));
                legacy.put("NewMobs", ids(id));
                state.deserializeNBT(level.registryAccess(), legacy);
                helper.assertTrue(RABBIT.equals(state.selectedOrFirstMetId(level)), "Old save did not fall back for " + id);
                state.openRoster(user);
                TrGELifeformStatePacket sent = connection.latest;
                helper.assertTrue(sent != null && sent.metLifeformIds().equals(List.of(RABBIT, WOLF))
                        && RABBIT.equals(sent.selectedLifeformId()) && sent.favoriteLifeformIds().isEmpty()
                        && sent.newUnseenLifeformIds().isEmpty(), "Server sent an excluded lifeform: " + id);
                selectHandler.handle(new ClGELifeformButtonPacket(id), context);
                helper.assertTrue(RABBIT.equals(state.selectedOrFirstMetId(level)), "Direct selection accepted " + id);

                user.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE));
                FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    input.writeBoolean(true).writeUtf(id).writeBoolean(false);
                    create.onClick(level, user, input);
                    helper.assertTrue(user.getOffhandItem().is(Items.COBBLESTONE), "Create consumed its source for " + id);
                }
                finally {
                    input.release();
                }
                helper.assertFalse(GoldExperienceToothLifeformAbility.tryTransformToothObject(level, power, user,
                        cow, tooth, id), "Tooth accepted " + id);
                helper.assertTrue(tooth.isAlive(), "Tooth was consumed for " + id);
            }
        }
        finally {
            tooth.discard();
            cow.discard();
            user.discard();
            connection.channel.finishAndReleaseAll();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void geRosterUsesClassifierAndHonorsConfigExceptions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        var rabbit = EntityType.RABBIT.create(level);
        var wolf = EntityType.WOLF.create(level);
        ModConfigSpec.ConfigValue<List<? extends String>> spec = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("goldExperienceLifeformExceptions"));
        var previous = spec.get();
        try {
            spec.set(List.of());
            var state = GoldExperienceLifeformState.get(user);
            wolf.setTame(true, true);
            helper.assertTrue(state.learnLifeformsForEntity(rabbit, level) && state.learnLifeformsForEntity(wolf, level),
                    "The rabbit or tame wolf was excluded");
            helper.assertTrue(GoldExperienceLifeforms.isValidLifeformId("jojo_ripples:coco_jumbo_turtle", level),
                    "Plain Coco Jumbo is missing");
            helper.assertTrue(GoldExperienceLifeforms.isValidLifeformId(GoldExperienceRosterFixtures.BIOME, level)
                    && GoldExperienceLifeforms.isValidLifeformId(GoldExperienceRosterFixtures.MARKED, level),
                    "A registered biome spawn or declared ordinary spawn was excluded");
            helper.assertTrue(GoldExperienceLifeforms.isValidLifeformId(GoldExperienceRosterFixtures.UNCLASSIFIED, level),
                    "An ordinary creature from a non-Stand namespace was excluded");
            helper.assertFalse(GoldExperienceLifeforms.isValidLifeformId(GoldExperienceRosterFixtures.MISC, level),
                    "An unclassified construct entered the roster");

            String helperId = GoldExperienceRosterFixtures.HELPERS.getFirst();
            spec.set(List.of("-" + GoldExperienceRosterFixtures.BIOME,
                    "+" + GoldExperienceRosterFixtures.BIOME, "+" + GoldExperienceRosterFixtures.MISC,
                    "+" + helperId, "+" + GoldExperienceRosterFixtures.STAND_PART));
            helper.assertTrue(GoldExperienceLifeforms.isValidLifeformId(GoldExperienceRosterFixtures.MISC, level),
                    "Config allow did not admit a construct that otherwise meets the rules");
            helper.assertTrue(GoldExperienceLifeforms.isValidLifeformId(helperId, level),
                    "The retired exclusion tag overrode the classifier");
            for (String denied : List.of(GoldExperienceRosterFixtures.BIOME, GoldExperienceRosterFixtures.STAND_PART)) {
                helper.assertFalse(GoldExperienceLifeforms.isValidLifeformId(denied, level),
                        "Config allow overrode the deny list or a mandatory filter for " + denied);
            }
        }
        finally {
            spec.set(previous);
            rabbit.discard();
            wolf.discard();
            user.discard();
        }
        helper.succeed();
    }

    private static ListTag ids(String... ids) {
        ListTag tag = new ListTag();
        for (String id : ids) {
            tag.add(StringTag.valueOf(id));
        }
        return tag;
    }

    private static final class RosterConnection extends ServerGamePacketListenerImpl {
        private final EmbeddedChannel channel;
        private TrGELifeformStatePacket latest;

        RosterConnection(ServerLevel level, FakePlayer player) {
            this(level, player, new Connection(PacketFlow.SERVERBOUND));
        }

        private RosterConnection(ServerLevel level, FakePlayer player, Connection connection) {
            super(level.getServer(), connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
            channel = new EmbeddedChannel(connection);
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof TrGELifeformStatePacket roster) {
                latest = roster;
            }
        }
    }
}
