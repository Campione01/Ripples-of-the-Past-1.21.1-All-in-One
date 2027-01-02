package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import rotp.addons.mandom.MandomAddon;
import rotp.core.api.entity.PlayerForms;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.impl.stands.goldexperience.GEStuckObjectsState;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.TrGEStuckObjectsPacket;
import rotp.core.network.s2c.TrSetStandEntityPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * What a rewind must not leave behind and must not leave out. A container placed and filled inside the six seconds is
 * taken away again: if its contents dropped, they would exist twice, once on the ground and once where the rewind put
 * them back (the inventory they came from). And the data mods attach to a living entity goes back with the entity,
 * or what it holds there (items, a power's state) would stay six seconds ahead of the rest.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomRewoundDataGameTests {
    private MandomRewoundDataGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_rewound_container", timeoutTicks = 360)
    public static void aContainerPlacedInsideTheSixSecondsIsTakenAwayWithoutDroppingWhatItHolds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos chest = helper.absolutePos(new BlockPos(1, 3, 1));
        BlockPos support = helper.absolutePos(new BlockPos(3, 3, 1));
        BlockPos torch = support.above();
        AABB around = new AABB(chest).inflate(8.0D);
        FakePlayer user = user(helper, "MandomContainer");
        Runnable close = () -> {
            user.discard();
            for (BlockPos pos : new BlockPos[] {torch, support, chest}) {
                if (level.getBlockEntity(pos) instanceof ChestBlockEntity left) {
                    left.clearContent();
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            level.getEntitiesOfClass(ItemEntity.class, around).forEach(Entity::discard);
        };
        afterBaseSample(helper, () -> guard(close, () -> {
            helper.assertTrue(MandomRewindService.blockRecordCount(level) >= 0,
                    "setup: no journal was opened at the base sample with a Mandom user in the level");
            helper.runAfterDelay(60, () -> guard(close, () -> {
                level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
                ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
                level.setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(torch, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
                helper.runAfterDelay(60, () -> guard(close, () -> {
                    int itemsBefore = level.getEntitiesOfClass(ItemEntity.class, around).size();
                    MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
                    helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                    helper.assertTrue(level.getBlockState(chest).isAir() && level.getBlockState(support).isAir()
                                    && level.getBlockState(torch).isAir(),
                            "The rewind did not take back the blocks placed 60 ticks ago");
                    var items = level.getEntitiesOfClass(ItemEntity.class, around);
                    helper.assertTrue(items.size() == itemsBefore,
                            "Taking the blocks back dropped items, which now exist twice: "
                                    + items.stream().map(item -> item.getItem().toString()).toList());
                    close.run();
                    helper.succeed();
                }));
            }));
        }));
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_rewound_attachments", timeoutTicks = 360)
    public static void theDataAttachedToALivingEntityGoesBackWithIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = user(helper, "MandomAttached");
        Cow cow = EntityType.COW.create(level);
        cow.setPos(helper.absoluteVec(new Vec3(3.5D, 2.0D, 1.5D)));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setInvulnerable(true);
        cow.setPersistenceRequired();
        // any saved attachment will do; on a cow these two have no behaviour of their own
        cow.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
        level.addFreshEntity(cow);
        Runnable close = () -> {
            user.discard();
            cow.discard();
        };
        afterBaseSample(helper, () -> guard(close, () -> helper.runAfterDelay(60, () -> guard(close, () -> {
            cow.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 9);
            cow.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, true);
            helper.runAfterDelay(60, () -> guard(close, () -> {
                MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                helper.assertTrue(level.getEntity(cow.getUUID()) == cow, "setup: the cow is restored in place");
                helper.assertTrue(cow.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW) == 3,
                        "An attachment changed inside the six seconds kept its later value: "
                                + cow.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW));
                helper.assertTrue(!cow.hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
                        "An attachment added inside the six seconds is still there");
                close.run();
                helper.succeed();
            }));
        }))));
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_experience_transfer", timeoutTicks = 220)
    public static void xpReturnsWithItsOrbOnlyWhenTheCollectorRewinds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        if (level.getGameTime() % 20L != 0L) {
            helper.runAfterDelay(1, () -> xpReturnsWithItsOrbOnlyWhenTheCollectorRewinds(helper));
            return;
        }
        FakePlayer caster = user(helper, "MandomXp");
        FakePlayer leaving = user(helper, "DepartingXp");
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 3, 4.5));
        ExperienceOrb local = new ExperienceOrb(level, at.x, at.y, at.z, 5);
        ExperienceOrb exported = new ExperienceOrb(level, at.x, at.y, at.z, 7);
        level.addFreshEntity(local);
        level.addFreshEntity(exported);
        Runnable close = () -> {
            caster.discard();
            leaving.discard();
            for (UUID id : new UUID[]{local.getUUID(), exported.getUUID()}) {
                if (level.getEntity(id) instanceof ExperienceOrb orb) orb.discard();
            }
        };
        afterBaseSample(helper, () -> guard(close, () -> {
            local.playerTouch(caster);
            exported.playerTouch(leaving);
            helper.assertTrue(local.isRemoved() && exported.isRemoved()
                    && caster.totalExperience == 5 && leaving.totalExperience == 7, "setup: XP pickups");
            level.removePlayerImmediately(leaving, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            helper.runAfterDelay(119, () -> guard(close, () -> {
                var result = MandomRewindService.rewind(level, caster, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                helper.assertTrue(caster.totalExperience == 0
                                && level.getEntity(local.getUUID()) instanceof ExperienceOrb orb && orb.getValue() == 5
                                && level.getEntity(exported.getUUID()) == null && leaving.totalExperience == 7,
                        "XP returned without its collector or was restored twice");
                close.run();
                helper.succeed();
            }));
        }));
    }

    // An ability that hangs on an effect, as King Crimson's Time Erase does, moves others as it ends.
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_rewound_effects", timeoutTicks = 360)
    public static void anEffectGotSinceEndsBeforeAnybodyIsPutBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer caster = user(helper, "MandomEffectCaster");
        FakePlayer other = user(helper, "MandomEffectOther");
        Vec3 later = helper.absoluteVec(new Vec3(4.5D, 2.0D, 1.5D));
        List<Vec3> endedAt = new ArrayList<>();
        Consumer<MobEffectEvent.Remove> listener = event -> {
            if (event.getEntity() == other && event.getEffect().is(MobEffects.GLOWING)) {
                endedAt.add(other.position());
            }
        };
        NeoForge.EVENT_BUS.addListener(MobEffectEvent.Remove.class, listener);
        Runnable close = () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            caster.discard();
            other.discard();
        };
        afterBaseSample(helper, () -> guard(close, () -> helper.runAfterDelay(60, () -> guard(close, () -> {
            other.setPos(later);
            other.addEffect(new MobEffectInstance(MobEffects.GLOWING, 400));
            helper.runAfterDelay(60, () -> guard(close, () -> {
                MandomRewindService.Result result = MandomRewindService.rewind(level, caster, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                helper.assertTrue(other.position().distanceToSqr(later) > 1.0D && !other.hasEffect(MobEffects.GLOWING),
                        "setup: the other player was not put back");
                helper.assertTrue(endedAt.equals(List.of(later)),
                        "What he got since must end once, where he was before the rewind: it ended at " + endedAt);
                close.run();
                helper.succeed();
            }));
        }))));
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_rewound_stand", timeoutTicks = 360)
    public static void theClientsLetGoOfAStandThatIsNotTheUsersAnyMore(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer caster = user(helper, "MandomStandCaster");
        FakePlayer other = user(helper, "MandomStandOther");
        RecordingConnection connection = new RecordingConnection(other);
        StandPower power = PowerClass.STAND.attachGet(other);
        power.setStand(ModStands.MR_PRESIDENT.get());
        Runnable close = () -> {
            caster.discard();
            other.discard();
        };
        afterBaseSample(helper, () -> guard(close, () -> helper.runAfterDelay(60, () -> guard(close, () -> {
            StandPower now = StandPower.get(other);
            now.setStand(ModStands.STAR_PLATINUM.get());
            helper.assertTrue(now.getPowerType().summon(other, now) && now.isSummoned(), "setup: no Star Platinum is out");
            helper.runAfterDelay(60, () -> guard(close, () -> {
                connection.sent.clear();
                MandomRewindService.Result result = MandomRewindService.rewind(level, caster, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                helper.assertTrue(StandPower.get(other).getPowerType() == ModStands.MR_PRESIDENT.get(),
                        "setup: the other player does not hold the Stand of the sample");
                helper.assertTrue(connection.sent.stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                                && custom.payload().equals(new TrSetStandEntityPacket(other.getId(), 0))),
                        "Nobody told his client that Star Platinum is gone: its bar would stay for a Stand that never comes out");
                close.run();
                helper.succeed();
            }));
        }))));
    }

    /** Most modules tell a body's state to whoever starts tracking it, and nobody tracks themselves: the knives are one of many. */
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_rewound_own_client", timeoutTicks = 360)
    public static void aPlayersOwnClientIsToldWhatCameBackOnTheirBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer caster = user(helper, "MandomTellsCaster");
        List<Packet<?>> sent = new ArrayList<>();
        ServerPlayer other = GameTestPlayers.addServerPlayer(helper, "MandomTold",
                helper.absoluteVec(new Vec3(3.5D, 2.0D, 1.5D)), sent::add);
        other.setNoGravity(true);
        other.setInvulnerable(true);
        List<Entity> ownBodies = new ArrayList<>();
        Consumer<PlayerEvent.StartTracking> listener = event -> {
            if (event.getEntity() == event.getTarget()) {
                ownBodies.add(event.getTarget());
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayerEvent.StartTracking.class, listener);
        Runnable close = () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            caster.discard();
            GameTestPlayers.discardAfterFailedSetup(other);
        };
        PlayerForms.Form cow = new PlayerForms.Form(MandomAddon.id("fixture_form"), EntityType.COW, true, false);
        guard(close, () -> {
            GEStuckObjectsState.get(other).setStuckKnives(3);
            helper.assertTrue(PlayerForms.set(other, cow), "setup: the player took no other form");
        });
        afterBaseSample(helper, () -> guard(close, () -> helper.runAfterDelay(60, () -> guard(close, () -> {
            GEStuckObjectsState.get(other).setStuckKnives(0);
            PlayerForms.clear(other, cow.source());
            helper.runAfterDelay(60, () -> guard(close, () -> {
                sent.clear();
                MandomRewindService.Result result = MandomRewindService.rewind(level, caster, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                helper.assertTrue(GEStuckObjectsState.get(other).getStuckKnives() == 3, "setup: the knives did not come back");
                helper.assertTrue(sent.stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                                && custom.payload().equals(new TrGEStuckObjectsPacket(other.getId(), 3))),
                        "Nobody told the player's own client of the knives that are in their body again");
                helper.assertTrue(PlayerForms.form(other).filter(cow::equals).isPresent(), "setup: the form did not come back");
                helper.assertTrue(sent.stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                                && custom.payload() instanceof SyncAttachmentsPayload told
                                && told.types().contains(ModDataAttachmentTypes.PLAYER_FORM.get())),
                        "Nobody told the player's own client that they have the form of then again");
                helper.assertTrue(ownBodies.equals(List.of(other)), "Asked for their own state: " + ownBodies);
                helper.assertTrue(sent.stream().noneMatch(packet -> packet instanceof ClientboundSetPassengersPacket
                                || packet instanceof ClientboundAddEntityPacket body && body.getId() == other.getId()),
                        "The player's own client was sent their body as somebody else's");
                close.run();
                helper.succeed();
            }));
        }))));
    }

    private static final class RecordingConnection extends ServerGamePacketListenerImpl {
        private final List<Packet<?>> sent = new ArrayList<>();

        private RecordingConnection(ServerPlayer player) {
            super(player.getServer(), player.connection.getConnection(), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
            sent.add(packet);
        }
    }

    private static FakePlayer user(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
        user.setNoGravity(true);
        user.setInvulnerable(true);
        user.setPos(helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)));
        level.addNewPlayer(user);
        PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
        return user;
    }

    /** Runs the action in the tick after the next base sample (game time 1 modulo 20; test code runs before Post). */
    private static void afterBaseSample(GameTestHelper helper, Runnable action) {
        helper.runAfterDelay(1, () -> {
            if (helper.getLevel().getGameTime() % 20L == 1L) {
                action.run();
            }
            else {
                afterBaseSample(helper, action);
            }
        });
    }

    private static void guard(Runnable close, Runnable action) {
        try {
            action.run();
        }
        catch (RuntimeException | Error exception) {
            close.run();
            throw exception;
        }
    }
}
