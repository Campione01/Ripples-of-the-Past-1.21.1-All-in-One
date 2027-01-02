package rotp.addons.ultimate_lifeform;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformCombat;
import rotp.addons.ultimate_lifeform.network.UltimateSparkBurstPayload;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

/**
 * 1.16 rules of the Ultimate Hamon Overdrive, the one Hamon move the Ultimate Lifeform keeps beside the core's Hamon:
 * its target, sounds, sparks and price; and of the plain barrage's strike. UltimateHamonFormGameTests has the rest.
 */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateHamonRulesGameTests {
    private UltimateHamonRulesGameTests() {}

    // 100 on the living; on the undead 100 for each full sixth of the Hamon bar, 600 from a full one, which it empties
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateOverdriveStrikesByTheHamonBarAndEmptiesIt(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonRulesBar", "b2d1e3f4-0b1d-4c2e-8f3a-5b6c7d8e9f01");
        HamonData hamon = PlayerPower.getPowerData(holder.player, ModPlayerPowers.HAMON).orElseThrow();
        Zombie zombie = mob(helper, EntityType.ZOMBIE, new Vec3(2.5D, 2.0D, 4.5D));
        holder.lookAt(zombie);
        for (float[] row : new float[][] { { 7000.0F, 600.0F }, { 3500.0F, 300.0F } }) {
            hamon.setEnergy(row[0]);
            zombie.setHealth(zombie.getMaxHealth());
            zombie.invulnerableTime = 0;
            UltimateLifeformCombat.tickHeld(holder.player, holder.data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, 5);
            // the zombie's 2 armor points take a little of a physical hit
            float lost = zombie.getMaxHealth() - zombie.getHealth();
            helper.assertTrue(lost > row[1] * 0.9F && lost <= row[1] && hamon.getEnergy() == 0.0F,
                    "At " + row[0] + " of 7000 Hamon the strike must deal " + row[1] + " to an undead and empty the bar;"
                            + " it dealt " + lost + " and left " + hamon.getEnergy());
        }
        helper.assertTrue(zombie.getEffect(UltimateLifeformAddon.HAMON_SPREAD).getAmplifier() == 4,
                "1.16's strike burned at level V: " + zombie.getEffect(UltimateLifeformAddon.HAMON_SPREAD));
        zombie.discard();
        holder.close();
        helper.succeed();
    }

    /*
     * 1.16 UltimateLifeformHamonUltimateOverdrive.Instance: ticks 1 and 3 PILLAR_MAN_SWING (1.0, 1.25) and a main hand
     * swing; tick 5 the first entity on the 5-block look ray (not the aim), punchPerform (PILLAR_MAN_PUNCH 1.2/0.8,
     * knockback, impact) and no HAMON_SYO_PUNCH (its client call passed a null player: silent); a block and the cube
     * around it broken by the dig rule.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateOverdriveStrikesTheRayLikeAPunchAndBreaksTheCube(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonRulesStrike", "b2d1e3f4-0b1d-4c2e-8f3a-5b6c7d8e9f04");
        ServerPlayer player = holder.player;
        try (Sounds sounds = new Sounds(helper)) {
            player.swinging = false;
            UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, 1);
            helper.assertTrue(player.swinging
                            && sounds.atEntity(ModSoundEvents.PILLAR_MAN_SWING.get(), player, 1.0F, 1.25F),
                    "1.16 swung and played PILLAR_MAN_SWING (1.0, 1.25) on the strike's tick 1; swinging="
                            + player.swinging + " heard " + sounds.heard);
            Cow aside = mob(helper, EntityType.COW, new Vec3(5.5D, 2.0D, 3.5D));
            Cow ahead = mob(helper, EntityType.COW, new Vec3(2.5D, 2.0D, 5.5D));
            ahead.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0D);
            holder.lookAt(ahead);
            holder.aimAt(aside);
            UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, 5);
            helper.assertTrue(aside.getHealth() == aside.getMaxHealth(),
                    "1.16 struck the first entity on the look ray, not the aimed one aside; it took "
                            + (aside.getMaxHealth() - aside.getHealth()));
            KnockbackCollisionImpact impact = KnockbackCollisionImpact.getExistingHandler(ahead);
            helper.assertTrue(ahead.getMaxHealth() - ahead.getHealth() >= 100.0F
                            && impact != null && impact.isActive(),
                    "1.16 struck the mob on the ray for 100 and armed its knockback impact (punchPerform); lost "
                            + (ahead.getMaxHealth() - ahead.getHealth()) + " impact="
                            + (impact != null && impact.isActive()));
            helper.assertTrue(sounds.atEntity(ModSoundEvents.PILLAR_MAN_PUNCH.get(), ahead, 1.2F, 0.8F),
                    "1.16 played PILLAR_MAN_PUNCH (1.2, 0.8) at the struck mob; heard " + sounds.heard);
            helper.assertTrue(!sounds.anyOf(ModSoundEvents.HAMON_SYO_PUNCH.get()),
                    "1.16 played no HAMON_SYO_PUNCH at the struck mob (its client call passed a null player); heard "
                            + sounds.heard);
            aside.discard();
            ahead.discard();
        }
        BlockPos center = helper.absolutePos(new BlockPos(2, 3, 5));
        BlockPos above = center.above();
        BlockPos hard = center.east();
        helper.getLevel().setBlockAndUpdate(center, Blocks.DIRT.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(above, Blocks.DIRT.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(hard, Blocks.OBSIDIAN.defaultBlockState());
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(center));
        UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, 5);
        helper.assertTrue(helper.getLevel().getBlockState(center).isAir()
                        && helper.getLevel().getBlockState(above).isAir()
                        && helper.getLevel().getBlockState(hard).is(Blocks.OBSIDIAN),
                "1.16 broke the block on the ray and the soft blocks of the cube around it, not obsidian; center="
                        + helper.getLevel().getBlockState(center) + " above="
                        + helper.getLevel().getBlockState(above));
        holder.close();
        helper.succeed();
    }

    /*
     * 1.16 UltimateLifeformHamonUltimateOverdrive.Instance tick 5 drew its 32 rainbow sparks on the client with
     * CustomParticles.createUltimateHamonSparkParticles(struckEntity, getX(1.0), getY(random), getZ(1.0), 32): particles
     * that moved with the struck entity from that one point, on the user's client and on each client tracking the user.
     * CustomParticlesHelper.createParticlesEmitter(struckEntity, RAINBOW_HAMON_SPARK, 30) let more fly from its body.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateOverdriveSparksFollowTheStruckMobOnTheUserAndItsTrackers(GameTestHelper helper) {
        List<Packet<?>> userSent = new ArrayList<>();
        ServerPlayer user = recordingPlayer(helper, "UltimateHamonRulesSparks", "b2d1e3f4-0b1d-4c2e-8f3a-5b6c7d8e9f12",
                userSent);
        PlayerPower power = PlayerPower.get(user);
        UltimateLifeformData data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        SoundWatcher watcher = new SoundWatcher(helper.getLevel(), "UltimateSparksWatcher");
        SoundWatcher stranger = new SoundWatcher(helper.getLevel(), "UltimateSparksStranger");
        ChunkMap.TrackedEntity tracked = helper.getLevel().getChunkSource().chunkMap.entityMap.get(user.getId());
        helper.assertTrue(tracked != null, "Premise: the user is not tracked");
        tracked.seenBy.add(watcher.connection);
        Cow ahead = mob(helper, EntityType.COW, new Vec3(2.5D, 2.0D, 5.5D));
        try {
            user.lookAt(EntityAnchorArgument.Anchor.EYES, ahead.getBoundingBox().getCenter());
            userSent.clear();
            UltimateLifeformCombat.tickHeld(user, data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, 5);
            helper.assertTrue(ahead.getMaxHealth() - ahead.getHealth() >= 100.0F,
                    "Premise: the strike did not land on the cow ahead");
            List<UltimateSparkBurstPayload> toUser = sparkBursts(userSent);
            List<UltimateSparkBurstPayload> toWatcher = sparkBursts(watcher.sent);
            helper.assertTrue(toUser.size() == 1 && toWatcher.size() == 1 && sparkBursts(stranger.sent).isEmpty(),
                    "1.16 drew the strike's sparks on the user's client and on each client tracking the user, on no"
                            + " other; the user got " + toUser.size() + " bursts, a tracker " + toWatcher.size()
                            + ", a player not tracking the user " + sparkBursts(stranger.sent).size());
            long spawned = parts(userSent).stream().filter(packet -> packet instanceof ClientboundLevelParticlesPacket particles
                    && particles.getParticle() == UltimateLifeformAddon.RAINBOW_SPARK.get()).count();
            helper.assertTrue(spawned == 0L, "1.16 let sparks fly from the struck mob's body for 30 ticks"
                    + " (createParticlesEmitter), not all at once from one point; the user got " + spawned + " such bursts");
            for (UltimateSparkBurstPayload burst : List.of(toUser.get(0), toWatcher.get(0))) {
                helper.assertTrue(burst.entityId() == ahead.getId() && burst.count() == 32
                                && Math.abs(burst.x() - ahead.getX(1.0D)) < 1.0E-6D
                                && Math.abs(burst.z() - ahead.getZ(1.0D)) < 1.0E-6D
                                && burst.y() >= ahead.getY() && burst.y() <= ahead.getY(1.0D),
                        "1.16 made the 32 sparks follow the struck mob from (getX(1.0), getY(random), getZ(1.0)); got "
                                + burst + " for the mob " + ahead.getId() + " at " + ahead.position());
                helper.assertTrue(burst.emitterTicks() == 30 && burst.fxScale() == 1.0F,
                        "1.16 let sparks of the natural size fly from the struck mob for 30 ticks; got " + burst);
            }
            user.getAttribute(Attributes.SCALE).setBaseValue(2.0D);
            user.refreshDimensions();
            ahead.setHealth(ahead.getMaxHealth());
            user.lookAt(EntityAnchorArgument.Anchor.EYES, ahead.getBoundingBox().getCenter());
            userSent.clear();
            UltimateLifeformCombat.tickHeld(user, data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, 5);
            List<UltimateSparkBurstPayload> large = sparkBursts(userSent);
            helper.assertTrue(large.size() == 1 && large.get(0).emitterTicks() == 30 && large.get(0).fxScale() == 2.0F,
                    "the sparks of a user twice as large are twice as large; got " + large);
        }
        finally {
            tracked.seenBy.remove(watcher.connection);
            ahead.discard();
            power.setPowerType(null);
            user.discard();
        }
        helper.succeed();
    }

    private static List<Packet<?>> parts(List<Packet<?>> sent) {
        List<Packet<?>> parts = new ArrayList<>();
        for (Packet<?> packet : sent) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(parts::add);
            }
            else {
                parts.add(packet);
            }
        }
        return parts;
    }

    private static List<UltimateSparkBurstPayload> sparkBursts(List<Packet<?>> sent) {
        List<UltimateSparkBurstPayload> found = new ArrayList<>();
        for (Packet<?> part : parts(sent)) {
            if (part instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof UltimateSparkBurstPayload burst) {
                found.add(burst);
            }
        }
        return found;
    }

    /*
     * 1.16 UltimateLifeformHamonUltimateOverdrive.Instance tick 1 (:151-153) sent KARS_OVERDRIVE to the client of the
     * user and of each player tracking the user, and to no other. 1.16 played it on each client's own player, at full
     * volume wherever it stood; ours binds it to the user, so it comes from the user and fades with distance.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateOverdriveStrikeSoundComesFromTheUser(GameTestHelper helper) {
        List<Packet<?>> userSent = new ArrayList<>();
        ServerPlayer user = recordingPlayer(helper, "UltimateHamonRulesKars", "b2d1e3f4-0b1d-4c2e-8f3a-5b6c7d8e9f11",
                userSent);
        PlayerPower power = PlayerPower.get(user);
        UltimateLifeformData data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        SoundWatcher watcher = new SoundWatcher(helper.getLevel(), "UltimateKarsWatcher");
        SoundWatcher stranger = new SoundWatcher(helper.getLevel(), "UltimateKarsStranger");
        // far beyond a level sound's 16 blocks
        watcher.setPos(user.position().add(0.0D, 0.0D, 48.0D));
        stranger.setPos(user.position().add(0.0D, 0.0D, 2.0D));
        ChunkMap.TrackedEntity tracked = helper.getLevel().getChunkSource().chunkMap.entityMap.get(user.getId());
        helper.assertTrue(tracked != null, "Premise: the user is not tracked");
        tracked.seenBy.add(watcher.connection);
        SoundEvent kars = UltimateLifeformAddon.SOUNDS.get("kars_hamon_overdrive").get();
        try (Sounds sounds = new Sounds(helper)) {
            userSent.clear();
            UltimateLifeformCombat.started(user, data, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE);
            List<ClientboundSoundEntityPacket> toUser = karsSounds(userSent, kars);
            List<ClientboundSoundEntityPacket> toWatcher = karsSounds(watcher.sent, kars);
            helper.assertTrue(toUser.size() == 1 && boundTo(toUser.get(0), user)
                            && toWatcher.size() == 1 && boundTo(toWatcher.get(0), user)
                            && karsSounds(stranger.sent, kars).isEmpty(),
                    "KARS_OVERDRIVE must go to the user's client and each tracking client, from the user (volume 1,"
                            + " pitch 1, the player's sound source), and to no other client; the user got "
                            + describe(toUser) + ", a tracker 48 blocks away " + describe(toWatcher)
                            + ", a player not tracking the user " + describe(karsSounds(stranger.sent, kars)));
            helper.assertTrue(!sounds.anyOf(kars),
                    "KARS_OVERDRIVE must reach the trackers alone, not be played into the level; heard "
                            + sounds.heard);
        }
        finally {
            tracked.seenBy.remove(watcher.connection);
            power.setPowerType(null);
            user.discard();
        }
        helper.succeed();
    }

    private static List<ClientboundSoundEntityPacket> karsSounds(List<Packet<?>> sent, SoundEvent kars) {
        List<ClientboundSoundEntityPacket> found = new ArrayList<>();
        for (Packet<?> part : parts(sent)) {
            if (part instanceof ClientboundSoundEntityPacket sound && sound.getSound().value() == kars) {
                found.add(sound);
            }
        }
        return found;
    }

    private static boolean boundTo(ClientboundSoundEntityPacket sound, ServerPlayer listener) {
        return sound.getId() == listener.getId() && sound.getSource() == SoundSource.VOICE
                && sound.getVolume() == 1.0F && sound.getPitch() == 1.0F;
    }

    private static String describe(List<ClientboundSoundEntityPacket> sounds) {
        List<String> lines = new ArrayList<>();
        for (ClientboundSoundEntityPacket sound : sounds) {
            lines.add("entity " + sound.getId() + " " + sound.getSource().getName() + " " + sound.getVolume() + " "
                    + sound.getPitch());
        }
        return lines.toString();
    }

    // 1.16 the strike's ContinuousActionInstance walked at 0.5; 0.1 only while the key charged it
    @GameTest(template = "empty", timeoutTicks = 50)
    public static void ultimateOverdriveStrikeWalksAtHalfSpeed(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonRulesStrikeWalk", "b2d1e3f4-0b1d-4c2e-8f3a-5b6c7d8e9f05");
        holder.data.setCommandEnergy(holder.player, UltimateLifeformData.MAX_ENERGY);
        short key = (short) 32_300;
        float[] charging = new float[1];
        helper.runAfterDelay(1, () -> holder.press(helper, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, key));
        helper.runAfterDelay(14, () -> {
            EntityActionInstance action = LivingComponentAction.getCurEntityAction(holder.player);
            charging[0] = action != null ? action.userWalkSpeed : -1.0F;
            AbilityInput.keyRelease(key, holder.player);
        });
        helper.runAfterDelay(17, () -> {
            EntityActionInstance action = LivingComponentAction.getCurEntityAction(holder.player);
            helper.assertTrue(action != null && action.getPhase() == ActionPhase.PERFORM,
                    "Premise: the released Ultimate Hamon Overdrive is not striking");
            helper.assertTrue(charging[0] == 0.1F && action.userWalkSpeed == 0.5F,
                    "1.16 walked at 0.1 while charging and 0.5 during the strike; got " + charging[0] + " / "
                            + action.userWalkSpeed);
            holder.close(key);
            helper.succeed();
        });
    }

    // The 1.16 holdTick attacked the raw crosshair entity. Only a living entity took the extra hit.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateBarrageAttacksTheDecodedDragonHead(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonRulesDragon", "b2d1e3f4-0b1d-4c2e-8f3a-5b6c7d8e9f31");
        ServerPlayer player = holder.player;
        ServerLevel level = helper.getLevel();
        BarrageDragon dragon = new BarrageDragon(level);
        List<Entity> blows = new ArrayList<>();
        Consumer<AttackEntityEvent> record = event -> {
            if (event.getEntity() == player) {
                blows.add(event.getTarget());
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, AttackEntityEvent.class, record);
        try {
            // Only the head is in reach. Put the body above the user to stay in the test's loaded chunk.
            dragon.setPos(player.position().add(0, 12, 0));
            helper.assertTrue(level.addFreshEntity(dragon), "Could not add the barrage target");
            for (EnderDragonPart part : dragon.getSubEntities()) {
                part.setPos(dragon.position());
            }
            dragon.head.setPos(player.getEyePosition().add(2, -0.5, 0));
            helper.assertTrue(player.canInteractWithEntity(dragon.head, 1.0D)
                            && !player.canInteractWithEntity(dragon, 1.0D),
                    "Only the dragon head should be in reach");
            var aim = LivingComponentAction.getComponent(player).entityAim;
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buf, new ActionTarget(dragon.head));
                ActionTarget wire = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.decode(buf);
                aim.setTargetFromClient(wire, level);
                helper.assertTrue(wire.getEntity() == null && aim.isClientEntityMissing()
                                && level.getPartEntities().contains(dragon.head),
                        "Expected an unresolved client ID for a live dragon head");
            }
            finally {
                buf.release();
            }
            UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.BLADE_BARRAGE, 1);
            helper.assertTrue(blows.isEmpty() && dragon.partCalls == 0 && dragon.ownerCalls == 0,
                    "Blade Barrage must not opt into part targeting");
            float health = dragon.getHealth();
            UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.ULTIMATE_BARRAGE, 1);
            helper.assertTrue(blows.size() == 1 && blows.getFirst() == dragon.head,
                    "The barrage must attack the decoded dragon head exactly once, got " + blows);
            helper.assertTrue(dragon.partCalls == 1 && dragon.lastPart == dragon.head && dragon.ownerCalls == 0
                            && dragon.getHealth() < health,
                    "Expected only a damaging head hit, got " + dragon.partCalls + " part and "
                            + dragon.ownerCalls + " direct owner calls");
            helper.assertTrue(aim.isClientEntityMissing() && UltimateLifeformCombat.crosshairTarget(player).isEmpty(level),
                    "The barrage leaked the part into ordinary power targeting");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(record);
            dragon.discard();
            holder.close();
        }
        helper.succeed();
    }

    // A second hit can be hidden by the hurt cooldown. Count both entry points before vanilla checks it.
    private static final class BarrageDragon extends EnderDragon {
        private int ownerCalls;
        private int partCalls;
        private EnderDragonPart lastPart;

        BarrageDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
            partCalls++;
            lastPart = part;
            return super.hurt(part, source, damage);
        }

        @Override
        public boolean hurt(DamageSource source, float damage) {
            ownerCalls++;
            return super.hurt(source, damage);
        }
    }

    // 1.16 InitEffects marked the burn, both armors and the health boost as tracked effects
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theEffectsOthersSeeAreTracked(GameTestHelper helper) {
        helper.assertTrue(ModStatusEffects.TRACKED_EFFECTS.contains(UltimateLifeformAddon.HAMON_SPREAD)
                        && ModStatusEffects.TRACKED_EFFECTS.contains(UltimateLifeformAddon.ULTIMATE_ARMOR)
                        && ModStatusEffects.TRACKED_EFFECTS.contains(UltimateLifeformAddon.ULTIMATE_FIRE_ARMOR)
                        && ModStatusEffects.TRACKED_EFFECTS.contains(UltimateLifeformAddon.ULTIMATE_HEALTH_BOOST),
                "1.16 InitEffects marked the burn, both armors and the health boost as tracked effects");
        helper.succeed();
    }

    private static <T extends LivingEntity> T mob(GameTestHelper helper, EntityType<T> type, Vec3 relative) {
        T mob = type.create(helper.getLevel());
        if (mob == null) {
            throw new IllegalStateException("Mob fixture failed: " + type);
        }
        mob.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)).add(relative.x - 0.5D, relative.y,
                relative.z - 0.5D));
        if (mob instanceof net.minecraft.world.entity.Mob ai) {
            ai.setNoAi(true);
            ai.setPersistenceRequired();
        }
        mob.setNoGravity(true);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1_000.0D);
        mob.setHealth(1_000.0F);
        helper.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static ServerPlayer recordingPlayer(GameTestHelper helper, String name, String uuid,
            List<Packet<?>> sent) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        GameProfile profile = new GameProfile(UUID.fromString(uuid), name);
        ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(server, connection, player, CommonListenerCookie.createInitial(profile,
                false)) {
            @Override
            public void send(Packet<?> packet) {
                sent.add(packet);
            }

            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                sent.add(packet);
            }
        };
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        player.setGameMode(GameType.SURVIVAL);
        UltimateLifeformFixtures.claim(helper, player);
        level.addNewPlayer(player);
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
        if (!power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get())) {
            throw new IllegalStateException("Sync test power grant failed: " + name);
        }
        power.updateAvailableMoves();
        return player;
    }

    private static Holder holder(GameTestHelper helper, String name, String uuid) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.fromString(uuid), name)) {
            @Override
            public void displayClientMessage(Component message, boolean overlay) {
                if (overlay) {
                    messages.add(message);
                }
            }
        };
        UltimateLifeformFixtures.claim(helper, player);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        player.setGameMode(GameType.SURVIVAL);
        if (!helper.getLevel().addFreshEntity(player)) {
            throw new IllegalStateException("Hamon rules test player could not be added: " + name);
        }
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
        if (!power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get())) {
            throw new IllegalStateException("Hamon rules test power grant failed: " + name);
        }
        power.updateAvailableMoves();
        UltimateLifeformData data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        return new Holder(player, power, data, messages);
    }

    private record Holder(ServerPlayer player, PlayerPower power, UltimateLifeformData data,
            List<Component> messages) {
        void press(GameTestHelper helper, UltimateLifeformSpec spec, short key) {
            Ability ability = power.getAbility(spec.id);
            BufferingState buffering = BufferingState.clickCanBuffer();
            FriendlyByteBuf extra = new FriendlyByteBuf(Unpooled.buffer());
            try {
                Object held = AbilityInput.keyPress(key, ability, player, extra, InputMethod.HOLD, 0.0F, buffering,
                        ability.getAbilityId());
                helper.assertTrue(held != null || buffering.isActionSuccess,
                        "Premise: the " + spec.id + " press was refused: " + messages);
            }
            finally {
                extra.release();
            }
        }

        void aimAt(Entity target) {
            LivingComponentAction.getComponent(player).entityAim.setTarget(new ActionTarget(target));
        }

        void lookAt(Entity target) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
            player.yRotO = player.getYRot();
            player.xRotO = player.getXRot();
            player.setYBodyRot(player.getYRot());
            player.yBodyRotO = player.getYRot();
        }

        void close(short key) {
            AbilityInput.keyRelease(key, player);
            close();
        }

        void close() {
            power.setPowerType(null);
            player.discard();
        }
    }

    // a player outside the level that records what the server sends it; it tracks what is added to a seenBy
    private static final class SoundWatcher extends FakePlayer {
        private final List<Packet<?>> sent = new ArrayList<>();

        SoundWatcher(ServerLevel level, String name) {
            super(level, new GameProfile(UUID.randomUUID(), name));
            Connection channel = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(channel);
            this.connection = new ServerGamePacketListenerImpl(level.getServer(), channel, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet) {
                    sent.add(packet);
                }

                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    sent.add(packet);
                }
            };
        }
    }

    // sounds played into the world (not those sent to one player) in this test's own box
    private static final class Sounds implements AutoCloseable {
        private final List<Heard> heard = new ArrayList<>();
        private final Consumer<PlayLevelSoundEvent.AtEntity> atEntity;
        private final Consumer<PlayLevelSoundEvent.AtPosition> atPosition;

        private record Heard(ResourceLocation sound, Entity entity, Vec3 position, float volume, float pitch) {}

        Sounds(GameTestHelper helper) {
            Vec3 origin = Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(4, 4, 4)));
            atEntity = event -> {
                if (event.getLevel() == helper.getLevel() && event.getSound() != null
                        && event.getEntity().position().distanceToSqr(origin) < 49.0D) {
                    heard.add(new Heard(event.getSound().value().getLocation(), event.getEntity(),
                            event.getEntity().position(), event.getOriginalVolume(), event.getOriginalPitch()));
                }
            };
            atPosition = event -> {
                if (event.getLevel() == helper.getLevel() && event.getSound() != null
                        && event.getPosition().distanceToSqr(origin) < 49.0D) {
                    heard.add(new Heard(event.getSound().value().getLocation(), null, event.getPosition(),
                            event.getOriginalVolume(), event.getOriginalPitch()));
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayLevelSoundEvent.AtEntity.class, atEntity);
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayLevelSoundEvent.AtPosition.class,
                    atPosition);
        }

        boolean atEntity(SoundEvent sound, Entity entity, float volume, float pitch) {
            return heard.stream().anyMatch(h -> h.sound.equals(sound.getLocation()) && h.entity == entity
                    && h.volume == volume && h.pitch == pitch);
        }

        boolean anyOf(SoundEvent sound) {
            return heard.stream().anyMatch(h -> h.sound.equals(sound.getLocation()));
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(atEntity);
            NeoForge.EVENT_BUS.unregister(atPosition);
        }
    }
}
