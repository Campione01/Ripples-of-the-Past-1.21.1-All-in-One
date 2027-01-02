package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.ANCHOR;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.DEFENSE;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.MOD_ID;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.STAND;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.anchored;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.defending;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.releaseTicks;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.worn;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class DefenseGameTests {
    private static final short KEY = 76;

    private DefenseGameTests() {}

    @GameTest(template = "empty", batch = "twenty_quick_brace", timeoutTicks = 100)
    public static void quickBraceAndRecovery(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        s.at(0, () -> {
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
            s.check(!s.available(DEFENSE), "An ordinary item must keep its right click");
            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            s.press(DEFENSE, InputMethod.CLICK);
            s.check(worn(user) && !defending(user) && s.power.getSummonedStandEntity() == null,
                    "Right click must put on the suit without a separate fighter or instant immunity");
        });
        s.at(1, () -> {
            s.check(!defending(user), "Defense began before the two-tick brace completed");
            s.exposedHit();
        });
        s.at(2, () -> {
            s.check(defending(user), "The suit was still unprotected on tick two");
            s.blockedHit(user.damageSources().generic(), 6);
            user.setDeltaMovement(Vec3.ZERO);
            user.knockback(0.9, 1, 0);
            s.check(user.getDeltaMovement().lengthSqr() == 0, "A strike pushed the wearer out of stasis");
            s.check(LivingHandUseBlockers.isBlocked(user, InteractionHand.MAIN_HAND)
                    && LivingHandUseBlockers.isBlocked(user, InteractionHand.OFF_HAND), "A hand remained free");
            Cow target = s.cow(2, 0);
            user.attack(target);
            s.check(target.getHealth() == target.getMaxHealth(), "The wearer attacked in stasis");
            s.press(DEFENSE, InputMethod.CLICK);
            s.check(!worn(user) && !defending(user) && !s.power.isSummoned() && releaseTicks(user) == 5,
                    "Dismissal did not immediately expose the wearer for five ticks");
            s.exposedHit();
        });
        s.at(6, () -> {
            s.check(releaseTicks(user) == 1 && !s.available(DEFENSE), "Recovery ended a tick early");
            STAND.get().onUserSummonCommand(user, s.power);
            s.check(!worn(user) && !s.power.isSummoned(), "Summon bypassed recovery");
        });
        s.at(7, () -> {
            s.check(releaseTicks(user) == 0 && !LivingHandUseBlockers.isBlocked(user, InteractionHand.MAIN_HAND),
                    "The wearer's hand stayed locked after recovery");
            s.summon();
        });
        s.at(9, () -> {
            s.check(defending(user), "Ordinary summon did not automatically brace again");
            user.setRemainingFireTicks(100);
            user.setTicksFrozen(100);
        });
        s.at(11, () -> {
            s.check(!user.isOnFire() && user.getTicksFrozen() == 0, "Fire or freezing persisted in stasis");
            helper.succeed();
        });
    }

    // Owner #856: nothing takes hold of the body while the suit defends; out of the suit the same grab takes.
    @GameTest(template = "empty", batch = "twenty_grab", timeoutTicks = 100)
    public static void aGrabDoesNotGetThroughTheSuit(GameTestHelper helper) {
        Scene s = new Scene(helper);
        s.at(0, s::summon);
        s.at(4, () -> {
            s.check(defending(s.user), "Fixture: the suit does not defend");
            Cow grabber = s.cow(2, 0);
            var grab = grabber.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
            grab.setGrabTarget(s.user);
            s.check(LivingComponentGrab.getEntityGrabbing(s.user) == null, "The grab took hold through the suit");
            s.press(DEFENSE, InputMethod.CLICK);
            grab.setGrabTarget(s.user);
            s.check(LivingComponentGrab.getEntityGrabbing(s.user) == grabber, "Out of the suit the grab was refused");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_stasis", timeoutTicks = 120)
    public static void underwaterStasis(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        s.at(0, () -> {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                s.place(s.feet.relative(side), Blocks.OBSIDIAN);
                s.place(s.feet.relative(side).above(), Blocks.OBSIDIAN);
            }
            s.place(s.feet, Blocks.WATER);
            s.place(s.feet.above(), Blocks.WATER);
            user.setPos(Vec3.atBottomCenterOf(s.feet).add(0, 0.75, 0));
            user.setOnGround(false);
            s.summon();
        });
        s.at(2, () -> {
            s.check(defending(user) && user.isInWater() && user.getDeltaMovement().y <= -0.09,
                    "The water did not protect the sinking wearer");
            // The embedded connection has no local travel loop. Apply the same downward steps against the bed.
            for (int i = 0; i < 8; i++) {
                user.move(MoverType.SELF, new Vec3(0, -0.12, 0));
            }
            s.check(Math.abs(user.getY() - s.feet.getY()) < 0.001, "The riverbed did not stop descent");
        });
        s.at(4, () -> {
            s.check(defending(user) && user.isUnderWater(), "The braced user must really be submerged");
            user.setAirSupply(80);
            user.getFoodData().setFoodLevel(17);
            user.getFoodData().setSaturation(3);
            s.power.setStamina(0);
            s.blockedHit(user.damageSources().drown(), 2);
            s.blockedHit(user.damageSources().generic(), 50);
            s.check(s.bubbles > 0 && s.debris == 0, "Submerged energy must vent into water, including on the bed");
            user.addEffect(new MobEffectInstance(MobEffects.POISON, 80));
            s.check(!user.hasEffect(MobEffects.POISON), "Poison passed through the suit");
            s.check(user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80)),
                    "Stasis blocked a beneficial effect");
            user.getFoodData().addExhaustion(6);
        });
        s.at(27, () -> {
            s.check(user.isUnderWater() && user.getAirSupply() == 80,
                    "The wearer lost air underwater");
            s.check(user.getFoodData().getFoodLevel() == 17 && user.getFoodData().getSaturationLevel() == 3,
                    "Hunger or saturation drained while immobile");
            s.check(defending(user) && s.power.getStamina() == 0 && user.getHealth() == user.getMaxHealth(),
                    "An empty stamina bar broke the defense");
            s.check(user.hurt(user.damageSources().fellOutOfWorld(), 2) && user.getHealth() < user.getMaxHealth(),
                    "Stasis prevented void damage");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_ground", timeoutTicks = 100)
    public static void groundConduction(GameTestHelper helper) {
        Scene s = new Scene(helper);
        s.at(0, s::summon);
        s.at(3, () -> {
            ServerPlayer user = s.user;
            user.setOnGround(true);
            Cow bystander = s.cow(2, 0);
            s.blockedHit(user.damageSources().generic(), 12);
            int first = s.debris;
            s.blockedHit(user.damageSources().explosion(null, null), 4);
            s.check(first > 0 && s.debris > first && s.bubbles == 0,
                    "Both the blow and the blast must eject particles from the supporting block");
            s.check(bystander.getHealth() == bystander.getMaxHealth() && bystander.getDeltaMovement().lengthSqr() == 0,
                    "The redirected energy struck or pushed a bystander");
            s.check(s.level.getBlockState(s.feet.below()).is(Blocks.OBSIDIAN), "Venting broke the floor");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_lava", timeoutTicks = 140)
    public static void lavaSoundsOnceInTenTicks(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        int[] before = new int[1];
        s.listen();
        s.at(0, () -> {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                s.place(s.feet.relative(side), Blocks.OBSIDIAN);
            }
            s.summon();
        });
        s.at(3, () -> {
            s.check(defending(user) && s.redirects == 0, "The stance did not engage in silence");
            s.place(s.feet, Blocks.LAVA);
        });
        s.at(34, () -> {
            s.check(user.isInLava() && user.getHealth() == user.getMaxHealth(), "The lava burned the wearer");
            s.check(s.redirects >= 3 && s.redirects <= 4,
                    "Thirty ticks in lava must sound three or four times, not " + s.redirects);
            before[0] = s.redirects;
            s.blockedHit(user.damageSources().generic(), 12);
            s.check(s.redirects == before[0] + 1, "The lava silenced a heavy blow");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_projectile", timeoutTicks = 100)
    public static void airborneBraceAndDeflection(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        s.at(0, () -> {
            user.setPos(user.position().add(0, 4, 0));
            user.setOnGround(false);
            s.summon();
        });
        s.at(2, () -> {
            s.check(worn(user) && !defending(user) && !user.onGround(), "The airborne pose granted immunity");
            s.exposedHit();
            user.setPos(Vec3.atBottomCenterOf(s.feet));
            user.setOnGround(true);
            s.check(defending(user), "The folded suit failed to ground on landing");
            s.blockedHit(user.damageSources().fall(), 12);
            s.check(s.debris > 0 && s.bubbles == 0, "The landing did not conduct through the floor");
            Arrow arrow = new Arrow(EntityType.ARROW, s.level);
            Vec3 surface = user.position().add(0.3, 1, 0);
            arrow.setPos(surface);
            arrow.setDeltaMovement(-2, 0, 0);
            s.spawn(arrow);
            float stamina = s.power.getStamina();
            s.check(EventHooks.onProjectileImpact(arrow, new EntityHitResult(user, surface)),
                    "The ordinary projectile impact was not cancelled");
            Vec3 outgoing = arrow.getDeltaMovement();
            s.check(arrow.isAlive() && outgoing.x > 0 && outgoing.y < 0 && Math.abs(outgoing.length() - 1.2) < 1E-5,
                    "The deflection must be outward and downward at 60% speed: " + outgoing);
            s.check(s.power.getStamina() == stamina, "Deflection charged stamina");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_drag", timeoutTicks = 140)
    public static void dragUntilAnchorLatches(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        Vec3 start = Vec3.atBottomCenterOf(s.feet);
        Vec3 pull = new Vec3(0.125, 0, 0);
        s.at(0, s::summon);
        s.at(3, () -> {
            s.check(defending(user) && !anchored(user), "The ordinary stance did not engage");
            Explosion blast = new Explosion(s.level, null, start.x - 1, start.y, start.z, 2, false,
                    Explosion.BlockInteraction.KEEP);
            s.check(EventHooks.getExplosionKnockback(s.level, blast, user, pull).lengthSqr() == 0,
                    "The ordinary stance let a blast push the wearer");
            user.move(MoverType.PISTON, pull);
            s.check(user.position().distanceToSqr(start.add(pull)) < 1.0E-8, "A piston could not push the wearer");
            user.move(MoverType.SELF, pull.reverse());
            s.check(user.position().distanceToSqr(start) < 1.0E-8, "A direct pull could not drag the wearer");
            user.setDeltaMovement(pull);
            s.check(user.getDeltaMovement().equals(pull), "The ordinary stance discarded a cable's velocity");
        });
        s.at(4, () -> {
            s.check(user.getX() > start.x + 0.1, "Stasis erased the pull before the next travel step");
            Vec3 before = user.position();
            user.setDeltaMovement(pull);
            // Run a real network tick as well: vanilla rewinds this step until the client's report.
            user.connection.tick();
            user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                    before.x + pull.x, before.y, before.z, true));
            s.check(user.position().distanceToSqr(before.add(pull)) < 1.0E-8,
                    "The server rejected a movement report matching its own pull");
            user.setDeltaMovement(Vec3.ZERO);
            s.correction = -1;
            user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                    before.x + 2 * pull.x, before.y, before.z, true));
            s.check(s.correction >= 0 && user.position().distanceToSqr(before.add(pull)) < 1.0E-8,
                    "The wearer walked by reporting the same pull twice");
            user.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(s.correction));
            s.press(ANCHOR, InputMethod.HOLD);
        });
        s.at(43, () -> {
            s.check(!anchored(user), "The anchor blocked a current before forty ticks");
            // A short eastward slope. Both assertions run before water's first scheduled spread.
            s.place(s.feet, Blocks.WATER);
            s.place(s.feet.east(), Blocks.WATER);
            s.check(s.level.setBlockAndUpdate(s.feet.east(), Blocks.WATER.defaultBlockState()
                    .setValue(LiquidBlock.LEVEL, 1)), "Could not set the water gradient");
            user.setDeltaMovement(Vec3.ZERO);
            user.updateFluidHeightAndDoFluidPushing();
            s.check(user.getDeltaMovement().x > 0, "The current did not carry an unanchored wearer");
        });
        s.at(44, () -> {
            s.check(anchored(user), "The uninterrupted hold did not latch");
            Vec3 fixed = user.position();
            user.updateFluidHeightAndDoFluidPushing();
            s.check(user.getDeltaMovement().horizontalDistanceSqr() == 0, "The anchor yielded to the current");
            user.move(MoverType.PISTON, pull);
            user.move(MoverType.SELF, pull);
            user.move(MoverType.PLAYER, pull);
            user.push(pull);
            s.check(user.position().equals(fixed) && user.getDeltaMovement().horizontalDistanceSqr() == 0,
                    "The anchor yielded to a piston, a direct pull or a velocity impulse");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_drag_reports", timeoutTicks = 100)
    public static void lateReportsOfAPull(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        Vec3 pull = new Vec3(0.125, 0, 0);
        s.at(0, s::summon);
        s.at(3, () -> {
            s.check(defending(user) && !anchored(user), "The ordinary stance did not engage");
            Vec3 before = user.position();
            drag(user, pull);
            drag(user, Vec3.ZERO);
            report(s, before.add(pull), true, "A report that arrived after the pull stopped was refused");
            before = user.position();
            drag(user, pull);
            drag(user, pull.scale(0.04));
            report(s, before.add(pull), true, "A fading pull lost the distance it had already covered");
            before = user.position();
            drag(user, pull);
            for (int i = 0; i < 21; i++) {
                drag(user, Vec3.ZERO);
            }
            report(s, before.add(pull), false, "A pull stayed claimable a second after the user stopped");
            STAND.get().onUserSummonCommand(user, s.power);
            s.check(!worn(user) && releaseTicks(user) == 5, "Dismissal did not start the recovery");
            before = user.position();
            drag(user, pull);
            report(s, before.add(pull), true, "A pull during the exposed recovery was refused");
            report(s, user.position().add(pull), false, "The recovering user walked");
            helper.succeed();
        });
    }

    // One network tick: vanilla measures the server's own step, then rewinds it until the client reports.
    private static void drag(ServerPlayer user, Vec3 motion) {
        user.setDeltaMovement(motion);
        user.connection.tick();
    }

    private static void report(Scene s, Vec3 to, boolean accepted, String reason) {
        ServerPlayer user = s.user;
        Vec3 from = user.position();
        s.correction = -1;
        user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, true));
        s.check((s.correction < 0) == accepted && user.position().distanceToSqr(accepted ? to : from) < 1.0E-8,
                reason);
        if (!accepted) {
            user.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(s.correction));
        }
    }

    @GameTest(template = "empty", batch = "twenty_anchor", timeoutTicks = 180)
    public static void anchorNeedsUninterruptedHold(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ServerPlayer user = s.user;
        s.at(0, () -> {
            s.check(!s.available(ANCHOR), "The anchor was available without the suit");
            s.summon();
        });
        s.at(3, () -> s.press(ANCHOR, InputMethod.HOLD));
        s.at(42, () -> {
            s.check(!anchored(user), "The anchor latched before forty ticks");
            AbilityInput.keyRelease(KEY, user);
        });
        s.at(44, () -> {
            s.check(!anchored(user), "A cancelled hold still latched");
            s.press(ANCHOR, InputMethod.HOLD);
        });
        s.at(83, () -> s.check(!anchored(user), "A retry inherited progress from the cancelled hold"));
        s.at(84, () -> {
            s.check(anchored(user), "A continuous forty-tick hold did not latch");
            AbilityInput.keyRelease(KEY, user);
            user.setDeltaMovement(new Vec3(0.7, 0.3, -0.5));
            s.check(user.getDeltaMovement().lengthSqr() == 0, "The anchor accepted a pull");
            user.move(MoverType.PISTON, new Vec3(0.35, 0, 0));
        });
        s.at(86, () -> {
            s.check(anchored(user) && !s.available(ANCHOR)
                    && user.position().distanceToSqr(Vec3.atBottomCenterOf(s.feet)) < 0.01,
                    "The anchor slipped after key release or an external pull");
            STAND.get().onUserSummonCommand(user, s.power);
            s.check(!anchored(user) && !worn(user) && releaseTicks(user) == 5,
                    "Dismissal did not release the anchor into recovery");
            helper.succeed();
        });
    }

    // The empty template occupies one block. Separate batches use only its own chunk, above the structure.
    public static final class Scene implements GameTestListener {
        private static final int SPAWN_WAIT = 65;
        final GameTestHelper helper;
        public final ServerLevel level;
        public final ServerPlayer user;
        final StandPower power;
        public final BlockPos feet;
        final List<BlockPos> placed = new ArrayList<>();
        final List<Entity> spawned = new ArrayList<>();
        private final List<Runnable> afterwards = new ArrayList<>();
        final EmbeddedChannel channel;
        int debris;
        int bubbles;
        int redirects;
        // The user is in no player list, so a sound never reaches their connection.
        private final Consumer<PlayLevelSoundEvent.AtPosition> ear = event -> {
            if (event.getSound() != null && event.getSound().value() == TwentiethCenturyBoyAddon.REDIRECT.get()
                    && event.getPosition().distanceToSqr(user().position()) < 1) {
                redirects++;
            }
        };
        int correction = -1;
        DisconnectionDetails kicked;
        boolean closed;

        Scene(GameTestHelper helper) {
            this(helper, true);
        }

        public Scene(GameTestHelper helper, boolean playerStand) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos base = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(base);
            feet = new BlockPos(chunk.getMiddleBlockX(), base.getY() + 12, chunk.getMiddleBlockZ());
            GameProfile profile = new GameProfile(UUID.randomUUID(), "TwentyTest");
            user = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
                @Override
                public void tick() {
                    super.tick();
                    // The embedded connection has no network tick to run the player's own lifecycle.
                    doTick();
                }
            };
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            helper.testInfo.addListener(this);
            new ServerGamePacketListenerImpl(level.getServer(), transport, user,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundPlayerPositionPacket position) {
                        correction = position.getId();
                    } else if (packet instanceof ClientboundLevelParticlesPacket particles) {
                        if (particles.getParticle() instanceof BlockParticleOption block
                                && block.getState().is(Blocks.OBSIDIAN)) {
                            debris += particles.getCount();
                        } else if (particles.getParticle() == ParticleTypes.BUBBLE) {
                            bubbles += particles.getCount();
                        }
                    }
                }
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
                @Override public void disconnect(DisconnectionDetails details) {
                    kicked = details;
                }
            };
            place(feet.below(), Blocks.OBSIDIAN);
            user.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            user.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0, 0);
            user.setOnGround(true);
            level.addNewPlayer(user);
            power = PowerClass.STAND.attachGet(user);
            if (!playerStand) {
                return;
            }
            check(StandPowerTransitions.insert(power, new StandInstance(STAND.get())).applied(),
                    "Could not grant the registered Stand");
            power.setStamina(power.getMaxStamina());
            check(!power.isStaminaInfinite(), "The test needs finite survival stamina");
        }

        private ServerPlayer user() {
            return user;
        }

        void listen() {
            NeoForge.EVENT_BUS.addListener(ear);
        }

        /** Runs when the test has ended, however it ended. */
        void afterwards(Runnable step) {
            afterwards.add(step);
        }

        public void at(int offset, Runnable action) {
            // Allow vanilla spawn protection to expire without patching the server player's damage checks.
            helper.runAfterDelay(SPAWN_WAIT + offset, () -> {
                check(user.tickCount >= 60, "The survival player has not completed its spawn ticks");
                action.run();
            });
        }

        public void check(boolean condition, String reason) {
            helper.assertTrue(condition, reason);
        }

        public void place(BlockPos pos, Block block) {
            check(level.isEmptyBlock(pos), "The fixture needs empty space at " + pos);
            placed.add(pos);
            check(level.setBlockAndUpdate(pos, block.defaultBlockState()), "Cannot place " + block + " at " + pos);
        }

        void summon() {
            STAND.get().onUserSummonCommand(user, power);
            check(power.isSummoned() && worn(user) && !defending(user), "Summon must begin a two-tick brace");
        }

        boolean available(String name) {
            Ability ability = power.getAbility(name);
            check(ability != null, "Missing ability " + name);
            var entry = power.recomputeAvailableMoves().getContextVariationContainer(ability);
            return entry != null && entry.ability == ability && entry.conditionCheck.isPositive();
        }

        void press(String name, InputMethod method) {
            check(available(name), "The server refused " + name);
            Ability ability = power.getAbility(name);
            BufferingState result = BufferingState.clickOnly();
            var held = AbilityInput.keyPress(KEY, ability, user, null, method, 0, result, ability.getAbilityId());
            if (method == InputMethod.CLICK) {
                AbilityInput.keyRelease(KEY, user);
            }
            check(result.isActionSuccess && (method != InputMethod.HOLD || held != null),
                    "The input did not start " + name);
        }

        void exposedHit() {
            user.invulnerableTime = 0;
            check(user.hurt(user.damageSources().generic(), 2) && user.getHealth() < user.getMaxHealth(),
                    "The exposed user was invulnerable");
            user.setHealth(user.getMaxHealth());
            user.invulnerableTime = 0;
        }

        void blockedHit(DamageSource source, float amount) {
            float health = user.getHealth();
            float stamina = power.getStamina();
            user.invulnerableTime = 0;
            user.hurt(source, amount);
            check(defending(user) && user.getHealth() == health && power.getStamina() == stamina
                            && TwentiethCenturyBoyAddon.impactTicks(user) > 0,
                    "Defense failed or consumed stamina against " + source + " for " + amount);
        }

        public void spawn(Entity entity) {
            spawned.add(entity);
            check(level.addFreshEntity(entity), "Could not spawn " + entity.getType());
        }

        Cow cow(double dx, double dz) {
            Cow cow = EntityType.COW.create(level);
            check(cow != null, "Could not create a witness");
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            cow.setHealth(100);
            cow.setPos(user.position().add(dx, 0, dz));
            spawn(cow);
            return cow;
        }

        void close() {
            if (closed) {
                return;
            }
            closed = true;
            NeoForge.EVENT_BUS.unregister(ear);
            try {
                afterwards.forEach(Runnable::run);
                AbilityInput.keyRelease(KEY, user);
                if (power != null && power.isSummoned()) {
                    STAND.get().forceUnsummon(user, power);
                }
            } finally {
                spawned.forEach(Entity::discard);
                if (level.getEntity(user.getId()) == user) {
                    level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
                }
                for (BlockPos pos : placed.reversed()) {
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
