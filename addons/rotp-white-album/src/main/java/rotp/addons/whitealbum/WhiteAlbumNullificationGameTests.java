package rotp.addons.whitealbum;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.whitealbum.entity.WhiteAlbumControllerEntity;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(WhiteAlbumAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhiteAlbumNullificationGameTests {
    private static final ResourceLocation SOURCE = WhiteAlbumAddon.id("gametest_nullification");

    private WhiteAlbumNullificationGameTests() {}

    @GameTestHolder(WhiteAlbumAddon.MOD_ID)
    @PrefixGameTestTemplate(false)
    public static final class ChillStrokes {
        @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "chill_strokes", timeoutTicks = 500)
        public static void theSuitChillsBothStrokes(GameTestHelper helper) {
            rotp.addons.anubis.gametest.BladeComparison.infusion(helper, WhiteAlbumAddon.WHITE_ALBUM.get(),
                    rotp.addons.anubis.api.BladeCoat.Kind.FROST, WhiteAlbumAddon.PUNCH_NAME);
        }
    }

    @GameTestHolder(WhiteAlbumAddon.MOD_ID)
    @PrefixGameTestTemplate(false)
    public static final class AlbumBladeComparison {
        @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "album_blows", timeoutTicks = 260)
        public static void compareSuitedBlows(GameTestHelper helper) {
            rotp.addons.anubis.gametest.BladeComparison.compare(helper, "Album",
                    WhiteAlbumAddon.WHITE_ALBUM.get(), player -> {}, WhiteAlbumAddon.PUNCH_NAME, false);
        }
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_anubis")
    public static void onlyTheSuitAddsColdToAnAwakeSword(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "WABlade");
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer user = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        try (Scene scene = new Scene(helper)) {
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, user, cookie);
            user.setGameMode(GameType.SURVIVAL);
            user.setPos(helper.absoluteVec(new Vec3(3.5, 4.0, 1.5)));
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(WhiteAlbumAddon.WHITE_ALBUM.get());
            power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            ItemStack sword = Dwellings.unseen(new ItemStack(Items.IRON_SWORD));
            helper.assertTrue(Dwellings.settle(user, sword), "Fixture: the spirit already has another sword");
            try {
                helper.assertTrue(Grips.takeUp(user, InteractionHand.MAIN_HAND, sword, true).done()
                                && Grips.holdsBare(user, sword),
                        "Fixture: the sword did not wake in the player's hand");
                // Equal swings in one tick, before the suit's aura or the sword's momentum can act.
                Mob bare = scene.cow(5.0);
                user.resetAttackStrengthTicker();
                user.attack(bare);
                helper.assertTrue(bare.getHealth() < bare.getMaxHealth() && !bare.hasEffect(ModStatusEffects.FREEZE),
                        "Without the suit the sword must land an ordinary hit");

                helper.assertTrue(WhiteAlbumAddon.WHITE_ALBUM.get().summon(user, power), "Fixture: summon failed");
                WhiteAlbumControllerEntity suit = WhiteAlbumAddon.controller(user);
                helper.assertTrue(suit != null, "Fixture: the suit is absent");
                float cold = Math.min(4.0F, (float) suit.getAttackDamage() / 2.0F);
                float stamina = power.getStamina();
                Mob victim = scene.cow(2.0);
                user.resetAttackStrengthTicker();
                user.attack(victim);
                MobEffectInstance freeze = victim.getEffect(ModStatusEffects.FREEZE);
                helper.assertTrue(cold > 0 && Math.abs(bare.getHealth() - victim.getHealth() - cold) < 0.001F
                                && freeze != null && freeze.getDuration() == 20 && freeze.getAmplifier() == 0
                                && power.getStamina() == stamina,
                        "The suited blow must add one cold hit and one second of Freeze I at no extra cost");
            }
            finally {
                Dwellings.goBack(level.getServer());
                user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                if (power.isSummoned()) {
                    power.getPowerType().forceUnsummon(user, power);
                }
            }
        }
        finally {
            try {
                if (user.connection != null) {
                    user.connection.disconnect(Component.empty());
                }
            }
            finally {
                channel.finishAndReleaseAll();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_nullification_range",
            timeoutTicks = 80)
    public static void rangeEndsTheSuitAndOnlyItsProvenFreeze(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            FakePlayer caster = scene.summon("WANullCaster", 3.5);
            FakePlayer wearer = scene.summon("WANullWearer", 15.5);
            WhiteAlbumControllerEntity casterStand = WhiteAlbumAddon.controller(caster);
            WhiteAlbumControllerEntity wearerStand = WhiteAlbumAddon.controller(wearer);
            helper.runAfterDelay(Math.max(casterStand.summonLockTicks, wearerStand.summonLockTicks) + 2, () -> {
                try (scene) {
                    verifyRange(scene, caster, casterStand, wearer, wearerStand);
                }
                LogUtils.getLogger().info("R773_WA_NULLIFICATION_PASS range");
                helper.succeed();
            });
        }
        catch (RuntimeException | Error failure) {
            scene.close();
            throw failure;
        }
    }

    private static void verifyRange(Scene scene, FakePlayer caster, WhiteAlbumControllerEntity casterStand,
            FakePlayer wearer, WhiteAlbumControllerEntity wearerStand) {
        GameTestHelper helper = scene.helper;
        var proven = scene.cow(14.5);
        var mixed = scene.cow(16.5);
        var unknown = scene.cow(17.5);
        var outside = scene.cow(20.5);
        var castersOwnVictim = scene.cow(4.5);
        MobEffectInstance untracked = new MobEffectInstance(ModStatusEffects.FREEZE, 200);
        helper.assertTrue(unknown.addEffect(untracked), "Fixture: shared Freeze was not already present");

        scene.setBlock(wearer.blockPosition().below(), Blocks.ICE.defaultBlockState());
        BlockPos layer = wearer.blockPosition().offset(2, 0, 2);
        scene.setBlock(layer.below(), Blocks.STONE.defaultBlockState());
        scene.setBlock(layer, Blocks.AIR.defaultBlockState());
        enableToggles(casterStand);
        enableToggles(wearerStand);
        StandPower power = StandPower.get(wearer);
        BufferingState input = BufferingState.clickOnly();
        power.getAbility(WhiteAlbumAddon.GUARD_NAME).onKeyPress(scene.level, wearer, null, InputMethod.HOLD, 0.0F, input);
        helper.assertTrue(input.isActionSuccess && wearerStand.isStandBlocking(), "Fixture: the native guard did not start");
        EventHooks.firePlayerTickPost(caster);
        EventHooks.firePlayerTickPost(wearer);

        MobEffectInstance merged = mixed.getEffect(ModStatusEffects.FREEZE);
        MobEffectInstance castersFreeze = castersOwnVictim.getEffect(ModStatusEffects.FREEZE);
        MobEffectInstance outsideFreeze = outside.getEffect(ModStatusEffects.FREEZE);
        helper.assertTrue(proven.hasEffect(ModStatusEffects.FREEZE) && merged != null
                        && castersFreeze != null && outsideFreeze != null,
                "Fixture: the native White Album aura did not apply Freeze");
        helper.assertTrue(mixed.addEffect(new MobEffectInstance(ModStatusEffects.FREEZE, 240, 5))
                        && mixed.getEffect(ModStatusEffects.FREEZE) == merged,
                "Fixture: foreign Freeze did not merge into the active White Album instance");
        helper.assertTrue(wearer.getArmorValue() > 0 && DamageUtil.hasIntegratedStand(wearer)
                        && NativeGifts.level(wearer, NativeGift.SPEED) == 3 && wearer.getActiveEffects().isEmpty()
                        && scene.level.getBlockState(layer).is(WhiteAlbumAddon.ICE_LAYER.get()),
                "Fixture: the active suit did not give its passives or place ice");

        StandNullificationEvent.post(caster, helper.absoluteVec(new Vec3(10.5, 4.0, 1.5)), 8.0, SOURCE);

        helper.assertTrue(WhiteAlbumAddon.controller(wearer) == null
                        && WhiteAlbumControllerEntity.recalled(wearer) == null
                        && wearerStand.isRemoved() && wearerStand.getCurStandAction() == null
                        && !wearerStand.isGentlyWeepsActive() && !wearerStand.isFreezeFloorActive()
                        && wearer.getArmorValue() == 0 && !DamageUtil.hasIntegratedStand(wearer)
                        && NativeGifts.level(wearer, NativeGift.SPEED) == 0,
                "Range must stop the suit, guard and both toggles through recall");
        helper.assertTrue(!proven.hasEffect(ModStatusEffects.FREEZE), "Range must clear proven White Album Freeze");
        helper.assertTrue(mixed.getEffect(ModStatusEffects.FREEZE) == merged && merged.getDuration() == 240,
                "Range must preserve foreign Freeze merged into White Album Freeze");
        helper.assertTrue(unknown.getEffect(ModStatusEffects.FREEZE) == untracked,
                "Range must preserve Freeze that predated White Album's application");
        helper.assertTrue(WhiteAlbumAddon.controller(caster) == casterStand
                        && casterStand.isGentlyWeepsActive() && casterStand.isFreezeFloorActive()
                        && castersOwnVictim.getEffect(ModStatusEffects.FREEZE) == castersFreeze
                        && outside.getEffect(ModStatusEffects.FREEZE) == outsideFreeze,
                "Range must preserve the caster's mode and Freeze, and Freeze outside the range");
        helper.assertTrue(scene.level.getBlockState(layer).is(WhiteAlbumAddon.ICE_LAYER.get()),
                "Range must leave White Album's ownerless melting ice in place");
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_nullification_contact")
    public static void contactEndsRecalledTogglesAndUsesOnlyBodyBoxes(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            var holder = scene.cow(2.5);
            var between = scene.cow(7.5);
            var victim = scene.cow(15.5);
            FakePlayer user = scene.summon("WANullRecalled", 14.5);
            StandPower power = StandPower.get(user);
            WhiteAlbumControllerEntity recalled = WhiteAlbumAddon.controller(user);
            scene.setBlock(user.blockPosition().below(), Blocks.ICE.defaultBlockState());
            enableToggles(recalled);
            EventHooks.firePlayerTickPost(user);
            WhiteAlbumAddon.WHITE_ALBUM.get().forceUnsummon(user, power);
            helper.assertTrue(WhiteAlbumAddon.controller(user) == null && WhiteAlbumControllerEntity.recalled(user) == recalled
                            && recalled.isGentlyWeepsActive() && recalled.isFreezeFloorActive()
                            && NativeGifts.level(user, NativeGift.SPEED) == 3,
                    "Fixture: native recall did not leave the two toggles and remaining ice speed");
            MobEffectInstance gapFreeze = between.getEffect(ModStatusEffects.FREEZE);
            helper.assertTrue(gapFreeze != null && victim.hasEffect(ModStatusEffects.FREEZE),
                    "Fixture: White Album's aura did not freeze both cows");
            // FakePlayers reject Freeze through their damage immunity. A third contact body carries the unknown instance.
            var untrackedTarget = scene.cow(17.5);
            MobEffectInstance unknown = new MobEffectInstance(ModStatusEffects.FREEZE, 200);
            helper.assertTrue(untrackedTarget.addEffect(unknown), "Fixture: could not install the unknown Freeze");

            StandNullificationEvent.postContact(holder, List.of(user, victim, untrackedTarget), SOURCE);

            helper.assertTrue(WhiteAlbumControllerEntity.recalled(user) == null
                            && !recalled.isGentlyWeepsActive() && !recalled.isFreezeFloorActive()
                            && NativeGifts.level(user, NativeGift.SPEED) == 0,
                    "Contact must end the recalled toggles and the suit's remaining ice speed");
            helper.assertTrue(!victim.hasEffect(ModStatusEffects.FREEZE)
                            && between.getEffect(ModStatusEffects.FREEZE) == gapFreeze
                            && untrackedTarget.getEffect(ModStatusEffects.FREEZE) == unknown,
                    "Contact must clear proven Freeze on a supplied body and preserve the gap and unknown Freeze");
            helper.assertTrue(WhiteAlbumAddon.WHITE_ALBUM.get().summon(user, power), "Fixture: resummon failed");
            WhiteAlbumControllerEntity next = WhiteAlbumAddon.controller(user);
            helper.assertTrue(next != null && next != recalled && !next.isGentlyWeepsActive() && !next.isFreezeFloorActive(),
                    "A later summon must leave the nullified toggles off");
        }
        LogUtils.getLogger().info("R773_WA_NULLIFICATION_PASS contact");
        helper.succeed();
    }

    private static void enableToggles(WhiteAlbumControllerEntity controller) {
        controller.setGentlyWeepsActive(true);
        controller.setFreezeFloorActive(true);
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final List<FakePlayer> players = new ArrayList<>();
        private final List<Mob> spawnedMobs = new ArrayList<>();
        private final Map<BlockPos, BlockState> originalBlocks = new LinkedHashMap<>();

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
        }

        private FakePlayer summon(String name, double x) {
            FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            Vec3 position = helper.absoluteVec(new Vec3(x, 4.0, 1.5));
            user.setPos(position.x, position.y, position.z);
            user.setNoGravity(true);
            players.add(user);
            level.addNewPlayer(user);
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(WhiteAlbumAddon.WHITE_ALBUM.get());
            power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(WhiteAlbumAddon.WHITE_ALBUM.get().summon(user, power)
                            && WhiteAlbumAddon.controller(user) != null,
                    "Fixture: White Album did not summon");
            return user;
        }

        private Mob cow(double x) {
            Mob cow = helper.spawn(EntityType.COW, new Vec3(x, 4.0, 1.5));
            cow.setNoAi(true);
            cow.setNoGravity(true);
            spawnedMobs.add(cow);
            return cow;
        }

        private void setBlock(BlockPos pos, BlockState state) {
            originalBlocks.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, state);
        }

        @Override
        public void close() {
            for (FakePlayer user : players) {
                StandPower power = StandPower.get(user);
                if (power != null && power.hasPower() && power.isSummoned()) {
                    power.getPowerType().forceUnsummon(user, power);
                }
                WhiteAlbumControllerEntity.forgetRecalled(user);
                if (!user.isRemoved()) {
                    level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
                }
            }
            spawnedMobs.forEach(Entity::discard);
            originalBlocks.forEach(level::setBlockAndUpdate);
        }
    }
}
