package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.MobCreatureAIGameTests;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlyStandSupport.Kind;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.gametest.MobStandPoolGameTests;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportPatrolGameTests {
    private static final String BATCH = "mwp_friendly_support_patrol";
    private static final ResourceLocation POLICY = MobsWithPowersAddon.id(BATCH);
    private static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final Kind CREAM = Kind.CREAM_STARTER;
    private static final Kind PEARL = Kind.PEARL_JAM;
    private static final Kind DIAMOND = Kind.CRAZY_DIAMOND;
    private static final Kind GOLD = Kind.GOLD_EXPERIENCE;

    private static final String STAMINA_FIXTURE = "rotp_mwp:patrol_stamina_fixture";
    private static final String RECOVERY_PROBE = "rotp_mwp:patrol_recovery_probe";
    private static final String RECOVERY = "rotp_mwp:support_recovery";
    private static final int SWITCH_TICKS = 60;
    private static final int PICK_TICKS = 20;
    private static final int CHURN_TICKS = 200;
    // At most one cast per kind in 200 ticks. Two casts budget two recalls and two
    // summons each, including a combat return. Four additional two-slot transitions
    // cover the fixture's threat/quiet boundaries, DENIED/reset, and forced exhaustion.
    private static final int CHURN_LIMIT = 16;
    private static final int RELOAD_TICK = 1080;
    private static final int FINAL_HIT = 2201;
    private static final int PATROL_TICKS = 2700;
    private static final int TIMEOUT_TICKS = PATROL_TICKS + 40;
    private static boolean registered;

    private FriendlySupportPatrolGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_star_cream", timeoutTicks = TIMEOUT_TICKS)
    public static void patrolStarPlatinumAndCreamStarter(GameTestHelper helper) {
        patrol(helper, 0x53504353L, STAR, CREAM.id);
    }

    @GameTest(template = "empty", batch = BATCH + "_diamond_pearl", timeoutTicks = TIMEOUT_TICKS)
    public static void patrolCrazyDiamondAndPearlJam(GameTestHelper helper) {
        patrol(helper, 0x4344504AL, DIAMOND.id, PEARL.id);
    }

    @GameTest(template = "empty", batch = BATCH + "_gold_cream", timeoutTicks = TIMEOUT_TICKS)
    public static void patrolGoldExperienceAndCreamStarter(GameTestHelper helper) {
        patrol(helper, 0x47454353L, GOLD.id, CREAM.id);
    }

    @GameTest(template = "empty", batch = BATCH + "_pearl_cream", timeoutTicks = TIMEOUT_TICKS)
    public static void patrolPearlJamAndCreamStarter(GameTestHelper helper) {
        patrol(helper, 0x504A4353L, PEARL.id, CREAM.id);
    }

    @GameTest(template = "empty", batch = BATCH + "_diamond_gold", timeoutTicks = TIMEOUT_TICKS)
    public static void patrolCrazyDiamondAndGoldExperience(GameTestHelper helper) {
        patrol(helper, 0x43444745L, DIAMOND.id, GOLD.id);
    }

    @GameTest(template = "empty", batch = BATCH + "_cream", timeoutTicks = TIMEOUT_TICKS)
    public static void patrolSingleCreamStarter(GameTestHelper helper) {
        patrol(helper, 0x4353L, CREAM.id);
    }

    private static void patrol(GameTestHelper helper, long seed, ResourceLocation... types) {
        if (!registered) {
            // Pure-support stamina is a scripted input. Fighters recover naturally outside the
            // controlled recovery probe, where they must leave the ordinary wound available.
            StandStaminaModifiers.registerTickGain(POLICY, power -> power.getUser() != null
                    && power.getUser().getPersistentData().getBoolean(STAMINA_FIXTURE)
                    && (FriendlyStandSupport.supportOnly(power)
                            || power.getUser().getPersistentData().getBoolean(RECOVERY_PROBE)) ? 0.0F : 1.0F);
            NeoForge.EVENT_BUS.addListener(FriendlySupportPatrolGameTests::standJoined);
            registered = true;
        }
        Scene scene = new Scene(helper, seed, types);
        helper.onEachTick(scene::afterWorldTick);
        helper.runAfterDelay(PATROL_TICKS + 20, () -> scene.require(scene.finished, "FIXTURE",
                "The ticking wolf did not complete the patrol"));
    }

    private static void standJoined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof StandEntity stand && stand.getUser() instanceof PatrolWolf wolf
                && wolf.scene != null) {
            wolf.scene.joined.add(stand);
        }
    }

    private record Slot(StandEntity stand, EntityActionInstance action, EntityActionInstance nativeAction, boolean visible,
            boolean returning, boolean recovering, float stamina, long caster, long owner, long ally, long self) {}

    private record Frame(Slot[] slots, int visible, int live, boolean holdsInput,
            float ownerHealth, float allyHealth, float selfHealth) {}

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final long seed;
        final Random stimulus;
        final ResourceLocation[] types;
        final String pair;
        final Vec3 center;
        final Vec3 allyPosition;
        final ServerPlayer owner;
        final Wolf ally;
        final Kind[] kinds;
        final boolean[] fighters;
        final List<StandEntity> joined = new ArrayList<>(2);
        final int[] churn = new int[CHURN_TICKS];
        final int[] wounds;
        final int[] arrivals;
        final int[] departures;
        final int[] heldStarts;
        final int[] denyStarts;
        final Vec3 ownerPosition;
        Vec3 enemyPosition;
        PatrolWolf wolf;
        WrappedGoal goal;
        Husk enemy;
        StandEntity displayStand;
        Frame previous;
        long lastWorldTick = Long.MIN_VALUE;
        int lastHandoff = -SWITCH_TICKS;
        int displayUntil;
        int lastThreatTick = -240;
        int nativeCombatTicks;
        int nativeAcrossBouts;
        int boutsWithNativeCombat;
        boolean nativeThisBout;
        int fighterMask;
        int tick;
        int currentChurn;
        int peakChurn;
        int handoffs;
        int supportCasts;
        int finishTick;
        float finishHealth;
        int openRecoveryPolls;
        boolean reloaded;
        boolean finished;
        boolean inEntityTick;
        boolean nativeReadTarget;
        GameTestAssertException pendingFailure;

        Scene(GameTestHelper helper, long seed, ResourceLocation[] types) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.seed = seed;
            this.stimulus = new Random(seed);
            this.types = types;
            pair = String.join(" / ", Arrays.stream(types).map(ResourceLocation::getPath).toList());
            kinds = new Kind[types.length];
            fighters = new boolean[types.length];
            wounds = jitter(15, 45, 152, 272, 414, 563, 1245, 1364, 1490, 1671, 1987, 2108);
            arrivals = jitter(8, 1, 1220, 1960);
            departures = jitter(8, 501, 1730);
            heldStarts = jitter(8, 90, 360, 1320, 1620);
            denyStarts = jitter(8, 235, 1450);

            center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 12, 0.5, 6);
            ownerPosition = center.add(2, 0, 2.35);
            allyPosition = center.add(1.2, 0, 1.1);
            owner = createOwner();
            ally = new Wolf(EntityType.WOLF, level);
            bond(ally);
            ally.setHealth(ally.getMaxHealth());
            add(ally, allyPosition, true);

            wolf = new PatrolWolf(level);
            bond(wolf);
            wolf.setHealth(wolf.getMaxHealth());
            addWolf(wolf);
            require(CreatureBonds.isBondedTo(ally, owner.getUUID()), "FIXTURE", "Ally does not share the owner's bond");
            require(MobStandPoolGameTests.grantForTest(wolf, JojoRegistries.DEFAULT_STANDS_REG.get(types[0])),
                    "FIXTURE", "Primary Stand grant failed");
            if (types.length == 2) {
                require(StandSlots.enable(wolf, POLICY, 1), "FIXTURE", "Extra Stand slot could not be enabled");
                require(StandPowerTransitions.insert(power(1), new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(types[1])))
                                .applied(),
                        "FIXTURE", "Secondary Stand grant failed");
            }
            for (int i = 0; i < kinds.length; i++) {
                kinds[i] = Kind.of(power(i));
                fighters[i] = kinds[i] == null || !kinds[i].supportOnly();
                fighterMask |= fighters[i] ? 1 << i : 0;
                setStamina(i, 1);
            }
        }

        private int[] jitter(int width, int... times) {
            for (int i = 0; i < times.length; i++) {
                times[i] += stimulus.nextInt(width);
            }
            return times;
        }

        private ServerPlayer createOwner() {
            // A server-side player makes Pearl Jam's no-ingredients routine treatment eligible.
            UUID uuid = new UUID(stimulus.nextLong(), stimulus.nextLong());
            GameProfile profile = new GameProfile(uuid, "patrol-" + uuid.toString().substring(0, 8));
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setInvulnerable(true);
            player.setPos(ownerPosition);
            player.getFoodData().setFoodLevel(17);
            player.getFoodData().setSaturation(0);
            return player;
        }

        private void bond(Wolf bonded) {
            bonded.setOwnerUUID(owner.getUUID());
            bonded.setTame(true, false);
        }

        private void addWolf(PatrolWolf actor) {
            actor.getPersistentData().putBoolean(STAMINA_FIXTURE, true);
            add(actor, center, true);
            require(CreatureBonds.isBondedTo(actor, owner.getUUID()) && !actor.isNoAi(),
                    "FIXTURE", "Healer needs a live bond and native AI");
            goal = actor.goalSelector.getAvailableGoals().stream()
                    .filter(wrapped -> wrapped.getGoal() instanceof StandPowerMobGoal)
                    .findFirst().orElse(null);
            require(goal != null, "FIXTURE", "Healer has no installed Stand goal");
            nativeCombatTicks = 0;
            MobStandAI.setTargetOverride(actor, POLICY, ignored -> {
                nativeReadTarget = true;
                return enemy;
            });
            MobStandAI.setCombat(actor, POLICY, MobStandAI.Combat.STAND_ONLY);
            actor.scene = this;
        }

        private void add(Mob actor, Vec3 position, boolean invulnerable) {
            actor.getRandom().setSeed(stimulus.nextLong());
            actor.setNoGravity(true);
            actor.setInvulnerable(invulnerable);
            actor.setPersistenceRequired();
            actor.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            actor.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            actor.setPos(position);
            require(level.addFreshEntity(actor) && level.isPositionEntityTicking(actor.blockPosition()),
                    "FIXTURE", "Actor is outside the ticking template chunk: " + actor.getType());
        }

        Frame beforeWolfTick() {
            long now = level.getGameTime();
            tick++;
            require(tick == 1 || now == lastWorldTick + 1, "FIXTURE", "Patrol missed a real entity tick");
            lastWorldTick = now;
            joined.clear();
            stimulus();
            pin(wolf, center);
            pin(owner, ownerPosition);
            pin(ally, allyPosition);
            if (enemy != null) {
                lastThreatTick = tick;
                pin(enemy, enemyPosition);
                if (enemy.getTarget() != owner) {
                    enemy.setTarget(owner);
                }
                require(MobStandAI.target(wolf) == enemy && enemy.distanceToSqr(wolf) < 16,
                        "FIXTURE", "The supplied threat is outside the native fight path");
            }
            return frame();
        }

        private void stimulus() {
            if (contains(arrivals, tick)) {
                enter();
            }
            if (contains(departures, tick)) {
                leave();
            }
            if (contains(heldStarts, tick)) {
                MobCreatureAIGameTests.refuseSummons(wolf, true, false);
            }
            if (contains(heldStarts, tick - 20)) {
                MobCreatureAIGameTests.refuseSummons(wolf, false, false);
            }
            if (contains(denyStarts, tick)) {
                MobStandAI.setUse(wolf, POLICY, MobStandAI.Use.DENY);
            }
            if (contains(denyStarts, tick - 16)) {
                MobStandAI.setUse(wolf, POLICY, MobStandAI.Use.PASS);
            }
            // 17 holds the owner outside both Pearl Jam's hunger trigger and vanilla regeneration.
            owner.getFoodData().setFoodLevel(17);
            switch (tick) {
                case 625 -> fullHealth();
                case 935 -> {
                    wolf.getPersistentData().putBoolean(RECOVERY_PROBE, true);
                    recoveryInput(0.04F);
                }
                case 970 -> {
                    recoveryInput(0.345F);
                    owner.setHealth(11 + stimulus.nextInt(4));
                }
                case 1150 -> {
                    fullHealth();
                    wolf.getPersistentData().remove(RECOVERY_PROBE);
                    fillStamina();
                }
                case 1750 -> fullHealth();
                case FINAL_HIT -> {
                    fullHealth();
                    fillStamina();
                    owner.setHealth(18);
                    owner.setInvulnerable(false);
                    boolean hit = owner.hurt(owner.damageSources().mobAttack(enemy), 1);
                    owner.setInvulnerable(true);
                    require(hit && owner.getHealth() == 17, "FIXTURE", "The terminal hit did not leave the 85% finish wound");
                    leave();
                }
                default -> {}
            }
            for (int woundTick : wounds) {
                if (tick == woundTick) {
                    owner.setHealth(stimulus.nextBoolean() ? 5 : 10 + stimulus.nextInt(5));
                    ally.setHealth(ally.getMaxHealth() * (0.29F + 0.35F * stimulus.nextFloat()));
                    wolf.setHealth(wolf.getMaxHealth() * (0.44F + 0.15F * stimulus.nextFloat()));
                    for (int i = 0; i < kinds.length; i++) {
                        setStamina(i, (fighters[i] ? 0.31F : 0.44F) + 0.55F * stimulus.nextFloat());
                    }
                }
            }
            if (finishTick != 0 && tick == finishTick + 1) {
                // Offer finish-only demand again without refreshing the real damage clock.
                owner.removeEffect(MobEffects.REGENERATION);
                owner.setHealth(17);
            }
        }

        private void fullHealth() {
            for (LivingEntity patient : new LivingEntity[] {owner, ally, wolf}) {
                // Star Platinum moves its wolf through its own time stop by the uncurable TIME_STOP effect;
                // without it the wolf would freeze in its own stop, which nothing in play does.
                patient.getActiveEffectsMap().keySet().stream().filter(effect -> !effect.is(ModStatusEffects.TIME_STOP))
                        .toList().forEach(patient::removeEffect);
                patient.setHealth(patient.getMaxHealth());
            }
        }

        private void fillStamina() {
            for (int i = 0; i < kinds.length; i++) {
                setStamina(i, 1);
            }
        }

        private void recoveryInput(float ratio) {
            for (int i = 0; i < kinds.length; i++) {
                setStamina(i, fighters[i] ? 0.04F : ratio);
            }
        }

        private void enter() {
            enemy = new Husk(EntityType.HUSK, level);
            enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
            enemy.setHealth(enemy.getMaxHealth());
            enemyPosition = center.add(2.7 + 0.25 * stimulus.nextDouble(), 0, -0.8);
            add(enemy, enemyPosition, false);
            enemy.setTarget(owner);
            nativeThisBout = false;
        }

        private void leave() {
            if (nativeThisBout) {
                boutsWithNativeCombat++;
            }
            enemy.discard();
            enemy = null;
        }

        private Frame frame() {
            Slot[] slots = new Slot[types.length];
            int visible = 0;
            int live = 0;
            for (int i = 0; i < slots.length; i++) {
                StandPower power = power(i);
                StandEntity stand = power.getSummonedStandEntity();
                boolean summoned = power.isSummoned() && stand != null && stand.isAlive();
                EntityActionInstance action = summoned ? stand.getCurStandAction() : null;
                // Returning to the user after a native move leaves the Stand available to fight.
                boolean out = summoned && !isUnsummoning(action);
                EntityActionInstance nativeAction = out && action != null && !action.isOver()
                        && action.ability instanceof StandEntityAbility ? action : null;
                Kind kind = kinds[i];
                int phase = kind == null ? 0 : wolf.getPersistentData().getCompound(RECOVERY)
                        .getCompound(Integer.toString(i)).getCompound(kind.id.toString()).getByte("phase");
                slots[i] = new Slot(stand, action, nativeAction, out, summoned && stand.isBeingRetracted(), phase != 0,
                        power.getStaminaRatio(),
                        kind == null ? 0 : clock(wolf, kind.casterKey), kind == null ? 0 : clock(owner, kind.recipientKey),
                        kind == null ? 0 : clock(ally, kind.recipientKey), kind == null ? 0 : clock(wolf, kind.recipientKey));
                visible |= out ? 1 << i : 0;
                live |= summoned ? 1 << i : 0;
            }
            return new Frame(slots, visible, live, wolf.getPersistentData().contains(MobPowerUtil.STAND_HELD_KEY_TAG),
                    owner.getHealth(), ally.getHealth(), wolf.getHealth());
        }

        void afterWolfTick(Frame before, MobStandAI.Think mode) {
            Frame after = frame();
            int cast = observeCasts(before, after, mode);
            // A running Stand goal ticks every native AI tick. Count only its live-target,
            // PRESS ticks, which are the ticks on which its 20-tick press clock advances.
            boolean fightTick = enemy != null && mode == MobStandAI.Think.PRESS && goal.isRunning();
            if (fightTick) {
                require(nativeReadTarget, "FIXTURE", "The installed goal skipped the supplied enemy");
                nativeCombatTicks++;
            }
            if (finishTick != 0) {
                finishHealth = Math.max(finishHealth, after.ownerHealth());
            }
            if (mode == MobStandAI.Think.DENIED) {
                require(after.live() == 0, "DENIED", "A Stand remained summoned");
            }
            observeHandoffs(before, after, cast, fightTick, mode);
            observeCombat(before, after, cast, fightTick);
            observeChurn(after);
            previous = after;
        }

        private int observeCasts(Frame before, Frame after, MobStandAI.Think mode) {
            int cast = -1;
            for (int i = 0; i < kinds.length; i++) {
                Kind kind = kinds[i];
                if (kind == null) {
                    continue;
                }
                Slot old = before.slots()[i];
                Slot current = after.slots()[i];
                boolean ownerCast = current.owner() != old.owner();
                boolean allyCast = current.ally() != old.ally();
                boolean selfCast = current.self() != old.self();
                boolean casterAdvanced = current.caster() != old.caster();
                require(casterAdvanced == (ownerCast || allyCast || selfCast), "CAST_OWNERSHIP",
                        kind + " changed only one side of its caster/recipient clocks");
                require(kind != DIAMOND || !selfCast, "CD_SELF_HEAL", "Crazy Diamond treated its own user");
                if (!casterAdvanced) {
                    continue;
                }
                require(cast == -1 && mode == MobStandAI.Think.PRESS
                                && (ownerCast ? 1 : 0) + (allyCast ? 1 : 0) + (selfCast ? 1 : 0) == 1,
                        "CAST_OWNERSHIP", "Expected one recipient for one permitted cast");
                cast = i;
                supportCasts++;
                boolean wasRecovering = kind.supportOnly() && (old.recovering()
                        && (current.recovering() || old.stamina() <= 0.35F) || tick >= 970 && tick < 1150);
                if (wasRecovering) {
                    require(ownerCast && before.ownerHealth() <= owner.getMaxHealth() * 0.35F
                                    || allyCast && before.allyHealth() <= ally.getMaxHealth() * 0.25F,
                            "I4", kind + " cast routine support while recovering");
                }
                observeDisplay(kind, old, current, before.ownerHealth());
                if (tick > FINAL_HIT) {
                    int elapsed = tick - FINAL_HIT;
                    require(ownerCast && !allyCast && !selfCast && elapsed >= 280 && elapsed <= 320 && finishTick == 0,
                            "FINISH_OWNERSHIP", kind + " cast outside its one owner finish (hit+" + elapsed + ")");
                    require(before.ownerHealth() == 17 && current.caster() > lastWorldTick
                                    && current.owner() > lastWorldTick,
                            "FINISH_OWNERSHIP", "The finish did not commit both clocks for the 85% owner wound");
                    finishTick = tick;
                }
            }
            if (tick >= 990 && tick < 1150 && tick % PICK_TICKS == 0) {
                for (int i = 0; i < kinds.length; i++) {
                    Kind kind = kinds[i];
                    if (kind != null && kind.supportOnly()) {
                        Slot current = after.slots()[i];
                        require(current.recovering() && current.stamina() >= 0.344F && current.stamina() <= 0.346F
                                        && current.caster() <= lastWorldTick && current.owner() <= lastWorldTick
                                        && after.ownerHealth() > 7 && after.ownerHealth() < 16,
                                "I4", kind + " did not present a naturally ready routine wound in the recovery band");
                        openRecoveryPolls++;
                    }
                }
            }
            return cast;
        }

        private void observeDisplay(Kind kind, Slot old, Slot current, float preCastOwnerHealth) {
            // Pearl uses the same cooldown for both modes. With no ingredients in this
            // fixture, its nonemergency owner treatment is only legal in calm.
            long cooldown = current.caster() - lastWorldTick;
            boolean calm = kind == PEARL ? preCastOwnerHealth > owner.getMaxHealth() * 0.35F
                    || tick - lastThreatTick > 240 : cooldown == kind.cooldown(false, false);
            if (calm || kind.supportOnly() && old.recovering()) {
                displayStand = current.stand();
                displayUntil = tick + (calm ? 50 : 20);
            }
        }

        private void observeHandoffs(Frame before, Frame after, int cast, boolean fightTick, MobStandAI.Think mode) {
            if (mode == MobStandAI.Think.DENIED || Integer.bitCount(after.visible()) != 1) {
                return;
            }
            int outgoing = before.visible() & ~after.visible();
            if (cast >= 0) {
                // A native Stand still physically retracting can be recalled by a support handoff.
                outgoing |= before.live() & ~after.live();
                for (StandEntity stand : joined) {
                    StandPower joinedPower = stand.getUserPower();
                    if (stand.isRemoved() && joinedPower != null && joinedPower.getSlot() != cast) {
                        outgoing |= 1 << joinedPower.getSlot();
                    }
                }
            }
            if (outgoing != 0 && (cast >= 0 || fightTick && Integer.bitCount(before.visible()) == 1)) {
                require(tick - lastHandoff >= SWITCH_TICKS, "I1", "Cross-slot handoffs only "
                        + (tick - lastHandoff) + " ticks apart (previous " + lastHandoff + ")");
                lastHandoff = tick;
                handoffs++;
            }
        }

        private void observeCombat(Frame before, Frame after, int cast, boolean fightTick) {
            if (!fightTick || fighterMask == 0) {
                return;
            }
            boolean aimed = LivingComponentAction.getAimTarget(wolf).getMainEntity() == enemy;
            boolean supportAction = false;
            for (int i = 0; i < kinds.length; i++) {
                Slot current = after.slots()[i];
                supportAction |= CrazyDiamondSupportBarrage.isActive(current.stand());
                if (fighters[i] && aimed && current.nativeAction() != null) {
                    nativeAcrossBouts |= 1 << i;
                    nativeThisBout = true;
                }
            }
            if (cast >= 0 || supportAction || hasLiveDisplay() || tick - lastHandoff < SWITCH_TICKS) {
                return;
            }
            int manifestedFighters = after.visible() & fighterMask;
            if (manifestedFighters == 0) {
                require(false, "I5", "No fighter on an unlocked tick of the native combat goal"
                        + " (before " + describe(before) + "; after " + describe(after)
                        + "; native tick " + nativeCombatTicks + ", handoff " + lastHandoff + ", joined " + joined.size() + ")");
            }
            if (Integer.bitCount(fighterMask) == 2 && nativeCombatTicks % PICK_TICKS == 0 && !before.holdsInput()) {
                require(manifestedFighters == fighterMask, "A2", "A hybrid slot missed the unlocked native pick "
                        + nativeCombatTicks + " (out=" + after.visible() + ")");
            }
        }

        private boolean hasLiveDisplay() {
            return tick < displayUntil && displayStand != null && displayStand.isAlive()
                    && !isUnsummoning(displayStand.getCurStandAction());
        }

        private static boolean isUnsummoning(EntityActionInstance action) {
            return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
        }

        private String describe(Frame frame) {
            return "out=" + frame.visible() + ", live=" + frame.live() + ", slots="
                    + Arrays.stream(frame.slots()).map(slot -> {
                        int entityId = slot.stand() == null ? 0 : slot.stand().getId();
                        String action = slot.action() == null ? "idle" : slot.action().ability.getClass().getSimpleName();
                        return entityId + "/" + action + "/returning=" + slot.returning()
                                + "/recovery=" + slot.recovering() + "/stamina=" + slot.stamina();
                    }).toList();
        }

        private void observeChurn(Frame after) {
            int edges = previous == null ? Integer.bitCount(after.visible())
                    : Integer.bitCount(previous.visible() ^ after.visible());
            if (previous != null) {
                for (int i = 0; i < kinds.length; i++) {
                    Slot old = previous.slots()[i];
                    Slot current = after.slots()[i];
                    if (old.visible() && current.visible() && old.stand() != current.stand()) {
                        edges += 2;
                    }
                }
            }
            for (StandEntity stand : joined) {
                if (stand.isRemoved()) {
                    // This native body summoned and recalled within a single goal tick.
                    edges += 2;
                }
            }
            int index = tick % CHURN_TICKS;
            currentChurn += edges - churn[index];
            churn[index] = edges;
            peakChurn = Math.max(peakChurn, currentChurn);
            require(currentChurn <= CHURN_LIMIT, "CHURN", currentChurn
                    + " summon/recall edges in the last " + CHURN_TICKS + " ticks");
        }

        private void afterWorldTick() {
            if (pendingFailure != null) {
                close();
                throw pendingFailure;
            }
            if (tick == RELOAD_TICK && !reloaded) {
                require(previous.live() == 0, "FIXTURE", "The NBT checkpoint needs a fully recalled lineup");
                PatrolWolf old = wolf;
                CompoundTag saved = old.saveWithoutId(new CompoundTag());
                MobStandAI.clear(old, POLICY);
                old.discard();
                wolf = new PatrolWolf(level);
                wolf.load(saved);
                addWolf(wolf);
                require(wolf.getUUID().equals(old.getUUID()) && StandSlots.extraSlots(wolf) == types.length - 1,
                        "NBT", "The reconstructed wolf lost its identity or slot capacity");
                Frame loaded = frame();
                for (int i = 0; i < types.length; i++) {
                    Slot prior = previous.slots()[i];
                    Slot restored = loaded.slots()[i];
                    require(types[i].equals(power(i).getPowerType().getId())
                                    && prior.recovering() == restored.recovering()
                                    && Math.abs(prior.stamina() - restored.stamina()) < 0.001F
                                    && prior.caster() == restored.caster(),
                            "NBT", "The reconstructed wolf lost state for " + types[i]);
                }
                reloaded = true;
            }
            if (tick == PATROL_TICKS && !finished) {
                require(reloaded && finishTick != 0 && finishHealth > 17 && supportCasts > 1, "FINISH_OWNERSHIP",
                        "Missing an observed NBT reload, effective owner finish, or preceding treatment");
                require(fighterMask == (1 << types.length) - 1 || openRecoveryPolls >= 8, "I4",
                        "The routine recovery probe did not cover both sides of the reload");
                require(nativeAcrossBouts == fighterMask && (fighterMask == 0 || boutsWithNativeCombat >= 2),
                        "I5", "The patrol lacked native actions with the supplied enemy"
                                + " (fighter slots=" + nativeAcrossBouts + ", active bouts=" + boutsWithNativeCombat + ")");
                require(previous.live() == 0 && enemy == null, "FINAL_CALM", "A Stand remained out in settled calm");
                LogUtils.getLogger().info("Support patrol {} seed {}: {} ticks, {} casts, {} handoffs, peak {}/{} edges, finish tick {}",
                        pair, Long.toHexString(seed), tick, supportCasts, handoffs, peakChurn, CHURN_TICKS, finishTick);
                close();
                helper.succeed();
            }
        }

        private StandPower power(int slot) {
            return StandSlots.power(wolf, slot);
        }

        private void setStamina(int slot, float ratio) {
            StandPower power = power(slot);
            power.setStamina(power.getMaxStamina() * ratio);
        }

        private static long clock(LivingEntity patient, String key) {
            return patient.getPersistentData().getLong(key);
        }

        private void require(boolean condition, String rule, String detail) {
            if (!condition) {
                if (!inEntityTick) {
                    close();
                }
                helper.fail("tick " + tick + ", " + pair + ", seed " + Long.toHexString(seed) + ", " + rule + ": " + detail);
            }
        }

        private void close() {
            finished = true;
            if (wolf != null) {
                MobCreatureAIGameTests.refuseSummons(wolf, false, false);
                MobStandAI.clear(wolf, POLICY);
                StandSlots.unsummonAll(wolf);
                wolf.discard();
            }
            if (owner != null) {
                owner.connection.disconnect(Component.literal("Friendly support patrol test complete"));
            }
            if (ally != null) {
                ally.discard();
            }
            if (enemy != null) {
                enemy.discard();
            }
        }
    }

    private static final class PatrolWolf extends Wolf {
        Scene scene;

        PatrolWolf(ServerLevel level) {
            super(EntityType.WOLF, level);
        }

        @Override
        public void tick() {
            if (scene.finished || scene.pendingFailure != null) {
                return;
            }
            scene.inEntityTick = true;
            try {
                Frame before = scene.beforeWolfTick();
                MobStandAI.Think mode = MobStandAI.think(this);
                scene.nativeReadTarget = false;
                super.tick();
                scene.afterWolfTick(before, mode);
            }
            catch (GameTestAssertException failure) {
                // A real entity tick can fail a rule. Report it through the GameTest scheduler.
                scene.pendingFailure = failure;
            }
            finally {
                scene.inEntityTick = false;
            }
        }
    }

    private static boolean contains(int[] values, int target) {
        for (int value : values) {
            if (value == target) {
                return true;
            }
        }
        return false;
    }

    private static void pin(LivingEntity actor, Vec3 position) {
        actor.setPos(position);
        actor.setDeltaMovement(Vec3.ZERO);
    }

}
