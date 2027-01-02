package rotp.addons.echoes.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.echoes.RotpEchoes;
import rotp.addons.echoes.block.EchoesOnomatopoeiaMarkBlockEntity;
import rotp.addons.echoes.block.EchoesSoundMarkBlock;
import rotp.addons.echoes.block.EchoesSoundMarkBlockEntity;
import rotp.addons.echoes.entity.EchoesOnomatopoeiaWordEntity;
import rotp.addons.echoes.entity.EchoesTailNeedleEntity;
import rotp.addons.echoes.init.EchoesAttachments;
import rotp.addons.echoes.init.EchoesBlocks;
import rotp.addons.echoes.init.EchoesEntities;
import rotp.addons.echoes.init.EchoesMobEffects;
import rotp.addons.echoes.network.EchoesSoundPayloads;
import rotp.addons.echoes.state.EchoesFreezeState;
import rotp.addons.echoes.state.EchoesGravityService;
import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.addons.echoes.state.EchoesOnomatopoeiaMark;
import rotp.addons.echoes.state.EchoesOnomatopoeiaService;
import rotp.addons.echoes.state.EchoesSoundService;
import rotp.addons.echoes.state.GravityMarkSavedData;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

/**
 * R773 EC1-EC5: what Gold Experience Requiem's Disabler ends of Echoes. Every fixture stands in a box of its own around
 * the template, the press has radius 2, and the caster is an un-added zombie, as Made in Heaven's tests have it.
 */
@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final ResourceLocation CONTACT = ResourceLocation.withDefaultNamespace("milk_bucket");
    private static final ResourceLocation FOREIGN_SOUND = ResourceLocation.withDefaultNamespace("entity.zombie.ambient");
    private static final ResourceLocation OWN_SOUND = ResourceLocation.withDefaultNamespace("entity.pig.ambient");
    private static final ResourceLocation GIVE_IMMUNITY = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "give_immunity_test");
    private static final ResourceLocation GIVE_ABILITY = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "echoes_act1/sound_give");
    private static final double RADIUS = 2.0D;

    private EchoesNullificationGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesSoundGiveField")
    public static void aDisablerStopsTheForeignAct1SoundLoop(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            soundGivesBody(h, false);
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesSoundGiveContact")
    public static void contactStopsOnlyForeignGivesOnContactedBodies(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            soundGivesBody(h, true);
            h.succeed();
        });
    }

    // Two casters' sounds on one player: what one of them takes back, or what runs out, ends its own loop alone.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesSharedLoop")
    public static void anEndingGrantLeavesTheOtherCastersLoop(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            sharedLoopBody(h);
            h.succeed();
        });
    }

    // Owner, 2026-12-31: a sound waits while a stop of time holds whoever it is on, or its user, and goes on with the time it had
    // left. Out of the server's tick it hurt a body frozen on a twentieth of its ticks every tick.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesStillSounds")
    public static void soundsWaitInStoppedTime(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            stillSoundsBody(h);
            h.succeed();
        });
    }

    private static void stillSoundsBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cell = helper.absolutePos(new BlockPos(1, 12, 1));
        ServerPlayer caster = connectedPlayer(level, "EchoesStill", Vec3.atBottomCenterOf(cell.offset(2, 0, 0)));
        Pig onMark = pig(helper, Vec3.atBottomCenterOf(cell));
        Pig listener = pig(helper, Vec3.atBottomCenterOf(cell.offset(0, 0, 2)));
        GameTestTimeStops.Held stop = null;
        try {
            level.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(cell, EchoesBlocks.SOUND_MARK.get().defaultBlockState()
                    .setValue(EchoesSoundMarkBlock.FACING, Direction.UP), 3);
            ((EchoesSoundMarkBlockEntity) level.getBlockEntity(cell)).set(caster.getUUID(), OWN_SOUND, level.getGameTime());
            EchoesSoundService.select(caster, OWN_SOUND);
            helper.assertTrue(EchoesSoundService.give(caster, listener), "Fixture: the sound was not given");
            onMark.tickCount = 20;
            listener.tickCount = 20;

            caster.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
            stop = GameTestTimeStops.hold(helper, caster.chunkPosition(), 3, 200);
            helper.assertTrue(StoppedTime.movesIn(caster) && StoppedTime.holds(onMark) && StoppedTime.holds(listener),
                    "Fixture: the stop holds the wrong ones");
            tickSounds(level, 700);
            helper.assertTrue(isUnhurt(onMark) && isUnhurt(listener) && EchoesSoundService.hasGiven(caster, listener),
                    "Sounds went on on the frozen: on the mark " + onMark.getHealth() + ", given " + listener.getHealth()
                            + ", still given " + EchoesSoundService.hasGiven(caster, listener));

            caster.removeEffect(ModStatusEffects.TIME_STOP);
            onMark.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
            helper.assertTrue(StoppedTime.holds(caster) && StoppedTime.movesIn(onMark), "Fixture: the stop did not turn about");
            tickSounds(level, 1);
            helper.assertTrue(isUnhurt(onMark), "A frozen user's mark hurt whoever moves: " + onMark.getHealth());

            stop.release();
            tickSounds(level, 1);
            helper.assertTrue(onMark.getHealth() == onMark.getMaxHealth() - 2.0F
                            && listener.getHealth() == listener.getMaxHealth() - 2.0F,
                    "Sounds did not go on as time resumed: on the mark " + onMark.getHealth() + ", given " + listener.getHealth());
        }
        finally {
            if (stop != null) {
                stop.release();
            }
            EchoesSoundService.cancelAllGives(caster);
            onMark.discard();
            listener.discard();
            level.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(cell.below(), Blocks.AIR.defaultBlockState(), 3);
            if (!caster.hasDisconnected()) {
                caster.connection.disconnect(Component.literal("Echoes stopped time GameTest complete"));
            }
        }
    }

    private static void tickSounds(ServerLevel level, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            EchoesSoundService.tick(level.getServer());
        }
    }

    private static boolean isUnhurt(LivingEntity body) {
        return body.getHealth() == body.getMaxHealth();
    }

    private static void sharedLoopBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        ServerPlayer first = connectedPlayer(level, "EchoesFirst", centre.add(-3.0D, 0.0D, 0.0D));
        ServerPlayer second = connectedPlayer(level, "EchoesSecond", centre.add(3.0D, 0.0D, 0.0D));
        ServerPlayer target = connectedPlayer(level, "EchoesBoth", centre);
        // the sound's harm over many ticks is not this test's
        target.setGameMode(GameType.CREATIVE);
        try {
            EchoesSoundService.select(first, OWN_SOUND);
            EchoesSoundService.select(second, FOREIGN_SOUND);
            giveAndTick(helper, first, target);
            giveAndTick(helper, second, target);
            helper.assertTrue(FOREIGN_SOUND.toString().equals(lastSoundLoop(target)),
                    "Fixture: the second caster's loop must be the one heard");

            EchoesSoundService.cancelAllGives(first);
            String after = lastSoundLoop(target);
            helper.assertTrue(after == null, "An ending grant without the loop must leave it alone, sent: " + after);

            EchoesSoundService.cancelAllGives(second);
            helper.assertTrue("".equals(lastSoundLoop(target)), "The last grant's end must stop the loop");
            giveAndTick(helper, second, target);
            giveAndTick(helper, first, target);
            EchoesSoundService.cancelGive(first, target);
            helper.assertTrue(FOREIGN_SOUND.toString().equals(lastSoundLoop(target)),
                    "The surviving grant's loop must come back");

            // the first one's 600 ticks run out while the second's, given again later, goes on
            EchoesSoundService.cancelAllGives(second);
            giveAndTick(helper, first, target);
            giveAndTick(helper, second, target);
            lastSoundLoop(target);
            for (int tick = 0; tick < 598; tick++) {
                EchoesSoundService.tick(level.getServer());
            }
            helper.assertTrue(!EchoesSoundService.hasGiven(first, target) && EchoesSoundService.hasGiven(second, target),
                    "Fixture: the first grant alone must have run out");
            String expired = lastSoundLoop(target);
            helper.assertTrue(expired == null, "A grant running out must leave the other's loop alone, sent: " + expired);
        }
        finally {
            EchoesSoundService.cancelAllGives(first);
            EchoesSoundService.cancelAllGives(second);
            for (ServerPlayer player : List.of(target, first, second)) {
                if (!player.hasDisconnected()) {
                    player.connection.disconnect(Component.literal("Echoes shared loop GameTest complete"));
                }
            }
        }
    }

    private static void giveAndTick(GameTestHelper helper, ServerPlayer caster, ServerPlayer target) {
        helper.assertTrue(EchoesSoundService.give(caster, target), "Fixture: the sound was not given");
        EchoesSoundService.tick(helper.getLevel().getServer());
    }

    // R773 UC-D39: a give asks the core's power immunity before it adds anything. An effect nobody asked the core about is
    // refused by its guard and logged, so a protected target must be refused by the answer and leave no grant behind.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesSoundGiveCoreImmunity")
    public static void aGiveToACoreProtectedTargetAsksTheCoreFirstAndLeavesNothing(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            coreProtectedGiveBody(h);
            h.succeed();
        });
    }

    private static void coreProtectedGiveBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        ServerPlayer caster = connectedPlayer(level, "EchoesGiveAsker", centre.add(-6.0D, 0.0D, 0.0D));
        Pig shielded = pig(helper, centre);
        Pig open = pig(helper, centre.add(3.0D, 0.0D, 0.0D));
        int[] commits = {0};
        boolean[] openIsProof = {false};
        try (var registration = PowerEffectImmunity.register(GIVE_IMMUNITY, 100, new PowerEffectImmunity.Provider() {
            @Override
            public PowerEffectImmunity.Mode mode() {
                return PowerEffectImmunity.Mode.VOID;
            }

            @Override
            public boolean protects(Entity entity) {
                return entity == shielded || entity == open && openIsProof[0];
            }

            @Override
            public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return query.kind() == PowerEffectImmunity.Kind.RESTORE
                        ? PowerEffectImmunity.Verdict.PASS : PowerEffectImmunity.Verdict.VOID;
            }

            @Override
            public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                commits[0]++;
                return PowerEffectImmunity.Verdict.VOID;
            }
        })) {
            PowerEffectImmunity.protect(GIVE_IMMUNITY, shielded);
            EchoesSoundService.select(caster, OWN_SOUND);
            long unaskedBefore = PowerAbilityGuards.unasked();
            boolean[] given = new boolean[2];
            PowerAbilityScope.run(caster, PowerClass.STAND, GIVE_ABILITY, () -> {
                given[0] = EchoesSoundService.give(caster, shielded);
                given[1] = EchoesSoundService.give(caster, open);
            });

            long unasked = PowerAbilityGuards.unasked() - unaskedBefore;
            boolean granted = EchoesSoundService.hasGiven(caster, shielded);
            boolean haunted = shielded.hasEffect(EchoesMobEffects.SOUND_HAUNT);
            helper.assertTrue(!given[0] && !granted && !haunted && unasked == 0 && commits[0] == 1,
                    "A give to a core-protected target must ask the core and be refused by its answer: give " + given[0]
                            + ", grant " + granted + ", haunt " + haunted + ", effects the core refused unasked " + unasked
                            + ", times the core was asked " + commits[0]);
            helper.assertTrue(given[1] && EchoesSoundService.hasGiven(caster, open)
                            && open.hasEffect(EchoesMobEffects.SOUND_HAUNT),
                    "Control: a target the core does not protect still takes the sound");

            // R778: a sound that is on somebody already does nothing while they are proof, and nobody pays for that.
            open.tickCount = 20;
            EchoesSoundService.tick(level.getServer());
            float wounded = open.getHealth();
            helper.assertTrue(wounded < open.getMaxHealth(), "Control: the running sound does no harm");
            openIsProof[0] = true;
            PowerEffectImmunity.protect(GIVE_IMMUNITY, open);
            EchoesSoundService.tick(level.getServer());
            helper.assertTrue(open.getHealth() == wounded && commits[0] == 1,
                    "The running sound still hurts whoever has become proof: " + open.getHealth() + ", asked " + commits[0]);
        }
        finally {
            PowerEffectImmunity.unprotect(GIVE_IMMUNITY, open);
            PowerEffectImmunity.unprotect(GIVE_IMMUNITY, shielded);
            EchoesSoundService.cancelAllGives(caster);
            shielded.discard();
            open.discard();
            if (!caster.hasDisconnected()) {
                caster.connection.disconnect(Component.literal("Echoes core immunity GameTest complete"));
            }
        }
    }

    private static void soundGivesBody(GameTestHelper helper, boolean contact) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        ServerPlayer caster = connectedPlayer(level, "EchoesNegator", centre.add(-6.0D, 0.0D, 0.0D));
        ServerPlayer owner = connectedPlayer(level, "EchoesSoundOwner", centre.add(6.0D, 0.0D, 0.0D));
        ServerPlayer target = connectedPlayer(level, "EchoesSoundTest", centre);
        Pig overlapping = pig(helper, centre.add(0.0D, 0.0D, 0.2D));
        Pig between = pig(helper, centre.add(-3.0D, 0.0D, 0.0D));
        LivingEntity protectedTarget = contact ? target : overlapping;
        try {
            EchoesSoundService.select(caster, OWN_SOUND);
            EchoesSoundService.select(owner, FOREIGN_SOUND);
            helper.assertTrue(EchoesSoundService.give(caster, protectedTarget),
                    "Fixture: the nullifier's own grant must start");
            if (contact) {
                EchoesSoundService.tick(level.getServer());
                helper.assertTrue(OWN_SOUND.toString().equals(lastSoundLoop(target)),
                        "Fixture: the owner's competing loop must start before the foreign grant");
                helper.assertTrue(EchoesSoundService.give(owner, overlapping) &&
                                target.getBoundingBox().intersects(overlapping.getBoundingBox()),
                        "Fixture: a nearby omitted body must carry a grant and overlap the contacted body");
            }
            overlapping.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200));
            helper.assertTrue(EchoesSoundService.give(owner, target) && EchoesSoundService.give(owner, between),
                    "Fixture: the foreign grants must start on the target and on the omitted body");
            EchoesSoundService.tick(level.getServer());
            helper.assertTrue(FOREIGN_SOUND.toString().equals(lastSoundLoop(target)),
                    "Fixture: the target must receive the active foreign sound loop");

            if (contact) {
                StandNullificationEvent.postContact(caster, List.of(target), CONTACT);
            }
            else {
                StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);
            }

            helper.assertTrue(!EchoesSoundService.hasGiven(owner, target),
                    "Nullification left the foreign ACT1 sound grant on the target");
            helper.assertTrue((contact ? OWN_SOUND.toString() : "").equals(lastSoundLoop(target)),
                    "Nullification must tear down the active foreign loop and preserve any surviving own loop");
            helper.assertTrue(EchoesSoundService.hasGiven(caster, protectedTarget) &&
                            EchoesSoundService.hasGiven(owner, between) && overlapping.hasEffect(MobEffects.WEAKNESS),
                    "Nullification must preserve the nullifier's grants, an omitted grant and unrelated effects");
            if (contact) {
                helper.assertTrue(EchoesSoundService.hasGiven(owner, overlapping),
                        "Contact must preserve an overlapping body that was never contacted");
            }
        }
        finally {
            EchoesSoundService.cancelAllGives(owner);
            EchoesSoundService.cancelAllGives(caster);
            overlapping.discard();
            between.discard();
            for (ServerPlayer player : List.of(target, owner, caster)) {
                if (!player.hasDisconnected()) {
                    player.connection.disconnect(Component.literal("Echoes sound nullification GameTest complete"));
                }
            }
        }
    }

    private static String lastSoundLoop(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.flushOutbound();
        String last = null;
        for (Object sent = channel.readOutbound(); sent != null; sent = channel.readOutbound()) {
            if (sent instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof EchoesSoundPayloads.Loop loop) {
                last = loop.sound();
            }
        }
        return last;
    }

    // R773 EC1: another user's freeze ends by its own release (gravity, flight and the 255 effects back, a soft landing);
    // one out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesNullificationFreeze")
    public static void aDisablerEndsAnotherUsersFreezeAndLetsItsTargetLand(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            freezeBody(h);
            h.succeed();
        });
    }

    private static void freezeBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        Zombie caster = caster(level, centre);
        UUID other = UUID.randomUUID();
        Pig frozen = pig(helper, centre.add(0.5D, 0.0D, 0.0D));
        Pig far = pig(helper, centre.add(4.0D, 0.0D, 0.0D));
        Pig casters = pig(helper, centre.add(0.0D, 0.0D, 0.5D));
        ServerPlayer player = fakePlayer(level, "EchoesFrozenPlayer", centre.add(-0.5D, 0.0D, 0.0D));
        try {
            player.getAbilities().mayfly = true;
            freeze(frozen, other, level.getGameTime());
            freeze(far, other, level.getGameTime());
            freeze(casters, caster.getUUID(), level.getGameTime());
            freeze(player, other, level.getGameTime());
            helper.assertTrue(!player.getAbilities().mayfly && frozen.isNoGravity()
                            && level.noCollision(frozen, frozen.getBoundingBox().expandTowards(0.0D, -3.0D, 0.0D)),
                    "Setup: the frozen player has no flight and the frozen pig hangs in open air");

            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);

            helper.assertTrue(!RotpEchoes.freezeState(frozen).active() && !frozen.isNoGravity()
                            && !frozen.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && !frozen.hasEffect(MobEffects.DIG_SLOWDOWN)
                            && !frozen.hasEffect(MobEffects.WEAKNESS),
                    "Another user's freeze must end by its own release: state, gravity and the three effects");
            helper.assertTrue(frozen.hasEffect(MobEffects.SLOW_FALLING),
                    "The creature a freeze let go of in the air must be asked to land softly");
            helper.assertTrue(!RotpEchoes.freezeState(player).active() && player.getAbilities().mayfly,
                    "A frozen player gets back the flight he had before the freeze");
            helper.assertTrue(RotpEchoes.freezeState(far).active() && far.isNoGravity()
                            && far.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A freeze out of the box stays");
            helper.assertTrue(RotpEchoes.freezeState(casters).active() && casters.isNoGravity()
                            && casters.hasEffect(MobEffects.WEAKNESS),
                    "The caster's own freeze stays");
        }
        finally {
            frozen.discard();
            far.discard();
            casters.discard();
            removePlayer(level, player);
        }
    }

    // R773 EC2 and EC4: a word of another user comes off by its own removal, with what it gave; every state a word gives goes
    // from the creatures in range, and nothing else; a word out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesNullificationWords")
    public static void aDisablerTakesAnotherUsersWordsAndTheirStatesOffCreatures(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            wordsBody(h);
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesStandHarmWords")
    public static void clearingStandHarmKeepsTheWordsForSlowFallingAndSpeed(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Vec3 centre = h.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
            Zombie caster = caster(h.getLevel(), centre);
            Pig target = pig(h, centre);
            UUID owner = UUID.randomUUID();
            try {
                for (var word : List.of(EchoesOnomatopoeia.RUANMIANMIAN, EchoesOnomatopoeia.NUANNUAN)) {
                    var attached = new EchoesOnomatopoeiaMark();
                    attached.set(owner, word, 0);
                    target.setData(EchoesAttachments.ONOMATOPOEIA_MARK, attached);
                    StandNullificationEvent.postStandHarm(caster, target, DISABLER);
                    h.assertTrue(EchoesOnomatopoeiaService.markOf(target) == attached, "Lost the attached word " + word);
                }
                mark(target, owner);
                StandNullificationEvent.postStandHarm(caster, target, DISABLER);
                h.assertTrue(EchoesOnomatopoeiaService.markOf(target) == null
                        && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Mengmeng or its slowness survived");
            } finally {
                target.discard();
            }
            h.succeed();
        });
    }

    private static void wordsBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        Zombie caster = caster(level, centre);
        UUID other = UUID.randomUUID();
        Pig marked = pig(helper, centre.add(0.5D, 0.0D, 0.0D));
        Pig casters = pig(helper, centre.add(0.0D, 0.0D, 0.5D));
        Pig far = pig(helper, centre.add(4.0D, 0.0D, 0.0D));
        Pig effects = pig(helper, centre.add(-0.5D, 0.0D, 0.0D));
        try {
            for (Pig pig : new Pig[] {marked, far}) {
                mark(pig, other);
            }
            mark(casters, caster.getUUID());
            effects.addEffect(new MobEffectInstance(EchoesMobEffects.COLD, 200, 0));
            effects.addEffect(new MobEffectInstance(EchoesMobEffects.PANIC, 200, 0));
            effects.addEffect(new MobEffectInstance(EchoesMobEffects.SINK, 200, 0));
            effects.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 0));
            far.addEffect(new MobEffectInstance(EchoesMobEffects.COLD, 200, 0));

            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);

            helper.assertTrue(EchoesOnomatopoeiaService.markOf(marked) == null
                            && !marked.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "Another user's word must come off by its own removal, taking the slowness it gave");
            helper.assertTrue(!effects.hasEffect(EchoesMobEffects.COLD) && !effects.hasEffect(EchoesMobEffects.PANIC)
                            && !effects.hasEffect(EchoesMobEffects.SINK),
                    "Every state a word gives must go from a creature in range");
            helper.assertTrue(effects.hasEffect(MobEffects.DAMAGE_RESISTANCE),
                    "Only the states of words go, not the other effects of the creature");
            helper.assertTrue(EchoesOnomatopoeiaService.markOf(far) != null && far.hasEffect(EchoesMobEffects.COLD)
                            && far.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A word and its states out of the box stay");
            helper.assertTrue(EchoesOnomatopoeiaService.markOf(casters) != null
                            && casters.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The caster's own word stays");
        }
        finally {
            for (Pig pig : new Pig[] {marked, casters, far, effects}) {
                pig.discard();
            }
        }
    }

    // R773 EC3: word marks and sound marks of another user on blocks in range come off their blocks; those out of range and the
    // caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesNullificationBlockMarks")
    public static void aDisablerTakesAnotherUsersWordAndSoundMarksOffBlocks(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            blockMarksBody(h);
            h.succeed();
        });
    }

    private static void blockMarksBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 12, 1));
        Zombie caster = caster(level, Vec3.atCenterOf(base));
        UUID other = UUID.randomUUID();
        BlockPos[] cells = {
                base.offset(-1, 0, 0), base.offset(1, 0, 0), base.offset(5, 0, 0),
                base.offset(-1, 0, 1), base.offset(1, 0, 1), base.offset(5, 0, 1)};
        try {
            for (BlockPos cell : cells) {
                level.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), 3);
            }
            UUID[] owners = {other, caster.getUUID(), other};
            for (int i = 0; i < 3; i++) {
                helper.assertTrue(EchoesOnomatopoeiaService.markBlock(level, owners[i], cells[i].below(), Direction.UP,
                                EchoesOnomatopoeia.YINGBANGBANG, 0, false),
                        "Setup: the word mark " + i + " did not go on its block");
                level.setBlock(cells[3 + i], EchoesBlocks.SOUND_MARK.get().defaultBlockState()
                        .setValue(EchoesSoundMarkBlock.FACING, Direction.UP), 3);
                helper.assertTrue(level.getBlockEntity(cells[3 + i]) instanceof EchoesSoundMarkBlockEntity,
                        "Setup: the sound mark " + i + " has no block entity");
                ((EchoesSoundMarkBlockEntity) level.getBlockEntity(cells[3 + i])).set(owners[i],
                        ResourceLocation.withDefaultNamespace("entity.zombie.ambient"), level.getGameTime());
            }

            StandNullificationEvent.post(caster, Vec3.atCenterOf(base), RADIUS, DISABLER);

            helper.assertTrue(level.getBlockState(cells[0]).isAir() && level.getBlockState(cells[3]).isAir(),
                    "Another user's word mark and sound mark in range must come off their blocks");
            helper.assertTrue(EchoesOnomatopoeiaMarkBlockEntity.wordAt(level, cells[1]) != null
                            && EchoesSoundMarkBlockEntity.at(level, cells[4]) != null,
                    "The caster's own marks stay");
            helper.assertTrue(EchoesOnomatopoeiaMarkBlockEntity.wordAt(level, cells[2]) != null
                            && EchoesSoundMarkBlockEntity.at(level, cells[5]) != null,
                    "Marks out of the box stay");
        }
        finally {
            for (BlockPos cell : cells) {
                level.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(cell.below(), Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    // R773 EC3: the word things and the tail needles in flight of another user are discarded (a needle gives its owner's tail
    // back); those out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesNullificationThings")
    public static void aDisablerDiscardsAnotherUsersWordThingsAndTailNeedles(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            thingsBody(h);
            h.succeed();
        });
    }

    private static void thingsBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        Zombie caster = caster(level, centre);
        UUID other = UUID.randomUUID();
        ServerPlayer user = connectedPlayer(level, "EchoesNeedleOwner", centre.add(0.0D, 0.0D, 6.0D));
        EchoesOnomatopoeiaWordEntity near = thing(level, other, centre.add(0.5D, 0.0D, 0.0D));
        EchoesOnomatopoeiaWordEntity casters = thing(level, caster.getUUID(), centre.add(0.0D, 0.0D, 0.5D));
        EchoesOnomatopoeiaWordEntity far = thing(level, other, centre.add(4.0D, 0.0D, 0.0D));
        EchoesTailNeedleEntity nearNeedle = needle(level, user, centre.add(-0.5D, 0.0D, 0.0D));
        EchoesTailNeedleEntity casterNeedle = needle(level, caster, centre.add(0.0D, 0.0D, -0.5D));
        EchoesTailNeedleEntity farNeedle = needle(level, user, centre.add(-4.0D, 0.0D, 0.0D));
        try {
            RotpEchoes.userState(user).setTailOut(true);

            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);

            helper.assertTrue(near.isRemoved() && !casters.isRemoved() && !far.isRemoved(),
                    "Another user's word thing in range goes; the caster's own and one out of range stay");
            helper.assertTrue(nearNeedle.isRemoved() && !RotpEchoes.userState(user).tailOut(),
                    "Another user's needle in flight goes by its own release and gives its owner's tail back");
            helper.assertTrue(!casterNeedle.isRemoved() && !farNeedle.isRemoved(),
                    "The caster's own needle and one out of the box stay");
        }
        finally {
            for (Entity entity : new Entity[] {near, casters, far, nearNeedle, casterNeedle, farNeedle}) {
                entity.discard();
            }
            if (!user.hasDisconnected()) {
                user.connection.disconnect(Component.literal("Echoes nullification GameTest complete"));
            }
        }
    }

    // R773 EC5: the block marks of Gravity Infuse of another user in range, and the gravity on items on the ground and in the
    // hands, pockets and gear of creatures in range, are taken off; those out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS, batch = "rotpEchoesNullificationGravity")
    public static void aDisablerTakesAnotherUsersGravityOffMarksAndItems(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            gravityBody(h);
            h.succeed();
        });
    }

    private static void gravityBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        BlockPos base = BlockPos.containing(centre);
        Zombie caster = caster(level, centre);
        UUID other = UUID.randomUUID();
        UUID farOwner = UUID.randomUUID();
        GravityMarkSavedData marks = GravityMarkSavedData.get(level);
        BlockPos[] cells = {base.offset(-1, 0, 0), base.offset(1, 0, 0), base.offset(5, 0, 0)};
        ItemEntity near = item(level, other, centre.add(0.5D, 0.0D, 0.0D));
        ItemEntity casters = item(level, caster.getUUID(), centre.add(0.0D, 0.0D, 0.5D));
        ItemEntity far = item(level, other, centre.add(4.0D, 0.0D, 0.0D));
        Zombie holder = holder(level, centre.add(-0.5D, 0.0D, 0.5D), other);
        Zombie farHolder = holder(level, centre.add(-4.0D, 0.0D, 0.0D), other);
        ServerPlayer carrier = fakePlayer(level, "EchoesCarrierInBox", centre.add(0.5D, 0.0D, -0.5D));
        try {
            long expires = level.getGameTime() + 600L;
            marks.mark(cells[0], other, expires);
            marks.mark(cells[1], caster.getUUID(), expires);
            marks.mark(cells[2], farOwner, expires);
            carrier.getInventory().setItem(0, infused(other));
            carrier.getInventory().setItem(1, infused(caster.getUUID()));

            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);

            long now = level.getGameTime();
            helper.assertTrue(marks.mark(cells[0], now) == null,
                    "Another user's Gravity Infuse block mark in range must be dropped");
            helper.assertTrue(marks.mark(cells[1], now) != null && marks.mark(cells[2], now) != null,
                    "The caster's own block mark and one out of the box stay");
            helper.assertTrue(!EchoesGravityService.isInfused(near.getItem()) && !EchoesGravityService.isInfused(holder.getItemBySlot(EquipmentSlot.MAINHAND))
                            && !EchoesGravityService.isInfused(carrier.getInventory().getItem(0)),
                    "The gravity of another user comes off items on the ground, in a mob's hand and in a player's inventory");
            helper.assertTrue(EchoesGravityService.isInfused(casters.getItem())
                            && EchoesGravityService.isInfused(carrier.getInventory().getItem(1)),
                    "The caster's own infused items stay");
            helper.assertTrue(EchoesGravityService.isInfused(far.getItem())
                            && EchoesGravityService.isInfused(farHolder.getItemBySlot(EquipmentSlot.MAINHAND)),
                    "Items out of the box keep their gravity");
        }
        finally {
            marks.removeOwner(other);
            marks.removeOwner(caster.getUUID());
            marks.removeOwner(farOwner);
            for (Entity entity : new Entity[] {near, casters, far, holder, farHolder}) {
                entity.discard();
            }
            removePlayer(level, carrier);
        }
    }

    private static Zombie caster(ServerLevel level, Vec3 centre) {
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        return caster;
    }

    private static Pig pig(GameTestHelper helper, Vec3 at) {
        Pig pig = EntityType.PIG.create(helper.getLevel());
        pig.setNoAi(true);
        pig.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Setup: the pig was not added");
        return pig;
    }

    private static ServerPlayer fakePlayer(ServerLevel level, String name, Vec3 at) {
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
        player.setPos(at);
        level.addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    // in the player list, as the needle looks its owner up there
    private static ServerPlayer connectedPlayer(ServerLevel level, String name, Vec3 at) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(at);
        return player;
    }

    private static void removePlayer(ServerLevel level, ServerPlayer player) {
        level.removePlayerImmediately(player, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
    }

    // what a target freeze leaves on its target: the state, no gravity, and Slowness, Mining Fatigue and Weakness at 255
    private static void freeze(LivingEntity target, UUID owner, long now) {
        RotpEchoes.freezeState(target).activate(target, owner, 6, EchoesFreezeState.Kind.TARGET, now + 600L);
        target.setNoGravity(true);
        if (target instanceof ServerPlayer player) {
            player.getAbilities().mayfly = false;
        }
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600, 255, false, false, false));
        target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 600, 255, false, false, false));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 255, false, false, false));
    }

    // a word with the slowness the word Mengmeng gives
    private static void mark(LivingEntity target, UUID owner) {
        EchoesOnomatopoeiaMark mark = new EchoesOnomatopoeiaMark();
        mark.set(owner, EchoesOnomatopoeia.MENGMENG, 0);
        target.setData(EchoesAttachments.ONOMATOPOEIA_MARK, mark);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 4, false, false));
    }

    private static EchoesOnomatopoeiaWordEntity thing(ServerLevel level, UUID owner, Vec3 at) {
        EchoesOnomatopoeiaWordEntity thing =
                new EchoesOnomatopoeiaWordEntity(EchoesEntities.ONOMATOPOEIA_BLOCK.get(), level);
        thing.set(owner, EchoesOnomatopoeia.YINGBANGBANG, 0);
        thing.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.addFreshEntity(thing);
        return thing;
    }

    private static EchoesTailNeedleEntity needle(ServerLevel level, LivingEntity owner, Vec3 at) {
        EchoesTailNeedleEntity needle = new EchoesTailNeedleEntity(EchoesEntities.TAIL_NEEDLE.get(), level);
        needle.setOwner(owner);
        needle.setNoGravity(true);
        needle.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.addFreshEntity(needle);
        return needle;
    }

    private static ItemStack infused(UUID owner) {
        ItemStack stack = new ItemStack(Items.COBBLESTONE);
        EchoesGravityService.infuse(stack, owner);
        return stack;
    }

    private static ItemEntity item(ServerLevel level, UUID owner, Vec3 at) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, infused(owner));
        item.setNoGravity(true);
        item.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(item);
        return item;
    }

    private static Zombie holder(ServerLevel level, Vec3 at, UUID owner) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        zombie.setItemSlot(EquipmentSlot.MAINHAND, infused(owner));
        level.addFreshEntity(zombie);
        return zombie;
    }
}
