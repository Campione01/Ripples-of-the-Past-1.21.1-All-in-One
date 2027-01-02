package rotp.addons.softandwet.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetEvents;
import rotp.addons.softandwet.SoftAndWetPayloads;
import rotp.addons.softandwet.SoftAndWetPopTargeting;
import rotp.addons.softandwet.SoftAndWetSelection;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.ability.BubbleVolleyAbility;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.ladder.BubbleLadders;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.packet.TrStandAbilityCooldownPacket;

@GameTestHolder(SoftAndWetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoftAndWetGameTests {
    private static final short KEY = 47;

    @GameTest(template = "empty")
    public static void t01MovesetAndShootingBindings(GameTestHelper test) {
        try (User user = new User(test)) {
            // the template the HUD draws: every control scheme merged
            var hotbars = user.power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup.hotbars;
            test.assertTrue(hotbars.size() == 1, "T1: one skill bar on the HUD");
            var slots = hotbars.getFirst().slots;
            test.assertTrue(slots.size() == 7, "T1: seven skill slots");
            var base = slots.getFirst().get(null);
            var variation = slots.getFirst().get(InputKey.Modifier.SHIFT);
            test.assertTrue("plunder".equals(base.get(InputMethod.CLICK))
                    && "plunder_wheel".equals(base.get(InputMethod.HOLD))
                    && "plunder_spread".equals(variation.get(InputMethod.CLICK))
                    && "plunder_redirect".equals(variation.get(InputMethod.HOLD)), "T1: four slot-one bindings");
            test.assertTrue(user.power.getAbility("go_beyond").getResolveLevelToUnlock() == 4
                    && user.power.getAbility("shooting_mode").getResolveLevelToUnlock() == 3
                    && user.power.getAbility("water_shield").getResolveLevelToUnlock() == 2
                    && user.power.getAbility("bubble_ladder").getResolveLevelToUnlock() == 1, "T1: Resolve tiers");
            user.summon(test);
            test.assertTrue(Shooting.toggle(user.player), "T1: shooting mode failed");
            var moves = user.power.updateAvailableMoves();
            test.assertTrue("explosive_bubble".equals(moves.getContextVariation("punch").name())
                    && "rapid_fire".equals(moves.getContextVariation("barrage").name())
                    && "item_bubble".equals(moves.getContextVariation("heavy_punch").name())
                    && "guard".equals(moves.getContextVariation("guard").name()), "T1: shooting-mode bindings");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t03WheelRejectsInvalidLockedAndWrongStand(GameTestHelper test) {
        try (User user = new User(test, 0)) {
            test.assertTrue(SoftAndWetSelection.pick(user.player, 3), "T3: unlocked starting type refused");
            test.assertTrue(!SoftAndWetSelection.pick(user.player, -1) && !SoftAndWetSelection.pick(user.player, 8)
                    && SoftAndWetSelection.selectedIndex(user.player) == 3, "T3/X1: invalid index");
            test.assertTrue(!SoftAndWetSelection.pick(user.player, 0)
                    && SoftAndWetSelection.selectedIndex(user.player) == 3, "T3/X2: locked type");
            var other = EntityType.COW.create(test.getLevel());
            test.assertTrue(!SoftAndWetSelection.pick(other, 3), "T3: wrong Stand identity");
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 45)
    public static void t04ActualPlunderPressAndCap(GameTestHelper test) {
        User user = new User(test);
        user.summon(test);
        user.power.setStamina(0);
        test.assertTrue(!user.power.getAbility("plunder").checkConditions(user.power).isPositive(),
                "T4: empty stamina admitted");
        user.power.setStamina(user.power.getMaxStamina());
        user.aim(new Vec3(0, 1, 0));
        user.press("plunder", InputMethod.CLICK);
        test.runAfterDelay(7, () -> {
            try (user) {
                List<PlunderBubbleEntity> before = user.bubbles();
                test.assertTrue(before.size() == 1 && user.power.getAbilityCooldown("plunder") > 0
                        && user.power.getStamina() < user.power.getMaxStamina(), "T4: launch, cooldown and stamina");
                for (int i = 0; i < 24; i++) {
                    BubbleVolleyAbility.spawn(user.player, user.player.getEyePosition().add(0, 3, 0),
                            new Vec3(0, 1, 0), PlunderKind.SOUND, false);
                }
                test.assertTrue(user.bubbles().size() == 24 && before.getFirst().isRemoved(), "T4/X8: oldest cap");
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 85)
    public static void t13TwelveSpreadBubblesThenPopThatBatch(GameTestHelper test) {
        User user = new User(test);
        user.summon(test);
        user.press("plunder_spread", InputMethod.CLICK);
        test.runAfterDelay(38, () -> test.assertTrue(
                user.bubbles().stream().filter(PlunderBubbleEntity::isSpread).count() == 12, "T13: spread count"));
        test.runAfterDelay(49, () -> {
            try (user) {
                List<TrStandAbilityCooldownPacket> packets = user.spreadCooldowns;
                test.assertTrue(packets.size() == 1
                        && packets.getFirst().cooldown() == SoftAndWetTuning.PLUNDER_SPREAD_COOLDOWN
                        && packets.getFirst().totalCooldown() == SoftAndWetTuning.PLUNDER_SPREAD_COOLDOWN,
                        "Bubble Spread did not publish its 160-tick skill-bar cooldown: " + packets);
                var other = user.bubble(6, 4, 0, PlunderKind.SOUND);
                test.assertTrue(user.admits("plunder_spread", InputMethod.CLICK),
                        "Spread cooldown blocked the second press before it could pop the bubbles");
                user.press("plunder_spread", InputMethod.CLICK);
                test.assertTrue(user.bubbles().size() == 1 && !other.isRemoved(), "T13: pop just the spread batch");
                test.assertTrue(packets.size() == 1 && !user.admits("plunder_spread", InputMethod.CLICK),
                        "Popping reset the recharge or allowed a new spread before it recharged");
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void softAndWetRefusalsGiveActionableFeedback(GameTestHelper test) {
        try (User user = new User(test)) {
            test.assertTrue(!user.admits("water_shield", InputMethod.CLICK), "Water Shield worked with the Stand recalled");
            user.summon(test);
            test.assertTrue(!user.admits("water_shield", InputMethod.CLICK), "Water Shield worked without a water source");
            test.assertTrue(!user.admits("encase_float", InputMethod.HOLD), "Float worked without an encasement");
            test.assertTrue(!user.admits("charged_bomb", InputMethod.CLICK), "Charged Bomb worked outside shooting mode");
            test.assertTrue(!user.admits("go_beyond", InputMethod.CLICK), "Go Beyond worked without Explosive Spin");
            test.assertTrue(Shooting.toggle(user.player), "Fixture could not enable shooting mode");
            test.assertTrue(!user.admits("item_bubble", InputMethod.CLICK), "Item Bubble worked with empty hands");
            Vec3 origin = user.player.getEyePosition();
            for (int bomb = 0; bomb < 4; bomb++) {
                test.assertTrue(Shooting.chargedBomb(user.player, origin), "Fixture could not tire its shooter");
            }
            user.power.setStamina(SoftAndWetTuning.CHARGED_BOMB_STAMINA);
            test.assertTrue(!user.admits("charged_bomb", InputMethod.CLICK), "A tired shooter fired a Charged Bomb for its plain cost");
            user.power.setStamina(user.power.getMaxStamina());
            test.assertTrue(user.admits("charged_bomb", InputMethod.CLICK), "A tired shooter with a full bar was refused");
            for (int hit = 0; hit < 25; hit++) {
                Shooting.hit(user.player);
            }
            user.aim(new Vec3(0, 1, 0));
            test.assertTrue(!user.admits("go_beyond", InputMethod.CLICK), "Go Beyond worked with no target in aim");
            test.assertTrue(user.actionBar.equals(List.of("jojo.message.action_condition.soft_and_wet_no_water",
                    "jojo.message.action_condition.soft_and_wet_not_encased", "jojo.message.action_condition.soft_and_wet_shooting_off",
                    "jojo.message.action_condition.soft_and_wet_no_spin", "jojo.message.action_condition.soft_and_wet_no_item",
                    "jojo.message.action_condition.not_enough_stamina",
                    "jojo.message.action_condition.soft_and_wet_no_target")),
                    "Soft & Wet refusal action bars were missing or wrong: " + user.actionBar);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void goBeyondReportsATargetLostDuringWindup(GameTestHelper test) {
        try (User user = new User(test)) {
            StandEntity stand = user.summon(test);
            user.power.setStamina(user.power.getMaxStamina());
            test.assertTrue(Shooting.toggle(user.player), "Fixture could not enable shooting mode");
            for (int hit = 0; hit < 25; hit++) {
                Shooting.hit(user.player);
            }
            user.actionBar.clear();
            var target = EntityType.PIG.create(user.level);
            target.setPos(user.player.position().add(0, 0, 4));
            target.setNoAi(true);
            target.setNoGravity(true);
            test.assertTrue(user.level.addFreshEntity(target), "Fixture could not add the Go Beyond target");
            try {
                user.aim(target.getEyePosition().subtract(user.player.getEyePosition()));
                test.assertTrue(Shooting.goBeyondTarget(user.player) == target && user.admits("go_beyond", InputMethod.CLICK),
                        "Fixture could not target the pig with Go Beyond");
                float stamina = user.power.getStamina();
                int spin = Shooting.state(user.player).spinTicks();
                user.press("go_beyond", InputMethod.CLICK);
                var action = LivingComponentAction.getComponent(stand);
                var goBeyond = LivingComponentAction.getCurEntityAction(stand);
                test.assertTrue(goBeyond != null && goBeyond.getPhase() == ActionPhase.WINDUP,
                        "Fixture did not start the Go Beyond windup");
                user.aim(new Vec3(0, 1, 0));
                test.assertTrue(Shooting.goBeyondTarget(user.player) == null, "Fixture did not lose the Go Beyond target");
                for (int tick = 0; tick < SoftAndWetTuning.GO_BEYOND_WINDUP + 4; tick++) {
                    action.tick();
                }
                test.assertTrue(Shooting.goBeyondEntities(user.player).isEmpty() && user.power.getStamina() == stamina
                        && Shooting.state(user.player).spinTicks() == spin && user.power.getAbilityCooldown("go_beyond") == 0,
                        "Go Beyond launched or consumed a resource after its target was lost");
                test.assertTrue(user.actionBar.equals(List.of("jojo.message.action_condition.soft_and_wet_target_lost")),
                        "Target lost during Go Beyond windup did not produce exactly one action bar: " + user.actionBar);
            }
            finally {
                target.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void t13RedirectOnlyActsWhileHeld(GameTestHelper test) {
        User user = new User(test);
        user.summon(test);
        user.aim(new Vec3(1, 0, 0));
        Vec3 start = user.player.getEyePosition().add(0, 8, 0);
        var bubble = PlunderBubbleEntity.launch(user.player, start, new Vec3(0, 1, 0), PlunderKind.SOUND, true);
        test.assertTrue(user.level.addFreshEntity(bubble), "T13: redirect fixture bubble");
        for (int i = 0; i < 22; i++) {
            bubble.tick();
        }
        Vec3 stationary = bubble.position();
        var held = user.press("plunder_redirect", InputMethod.HOLD);
        test.assertTrue(held != null, "T13: redirect hold was refused");
        test.runAfterDelay(6, () -> {
            test.assertTrue(bubble.getX() > stationary.x + 0.2, "T13: held redirect failed");
            test.assertTrue(AbilityInput.keyReleaseFromNetwork(KEY, user.player, held.generation)
                    == AbilityInput.ReleaseResult.RELEASED, "T13: redirect generation release");
        });
        test.runAfterDelay(9, () -> {
            try (user) {
                test.assertTrue(!bubble.isRemoved() && bubble.getDeltaMovement().lengthSqr() < 1.0E-10,
                        "T13: steering continued after release");
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void t14ReleaseRecomputesAimAndRejectsUnownedHiddenFar(GameTestHelper test) {
        try (User user = new User(test); User other = new User(test)) {
            Vec3 eye = user.player.getEyePosition();
            var pressed = user.bubble(7, 0, 0, PlunderKind.SOUND);
            var released = user.bubble(0, 0, 8, PlunderKind.SOUND);
            var far = user.bubble(0, 0, 31, PlunderKind.SOUND);
            var foreign = other.spawnBubble(eye.add(0, 0, 3), PlunderKind.SOUND);
            var hidden = user.bubble(8, 0, 8, PlunderKind.SOUND);
            BlockPos blocker = BlockPos.containing(eye.add(4, 0, 4));
            var previous = test.getLevel().getBlockState(blocker);
            test.getLevel().setBlockAndUpdate(blocker, Blocks.STONE.defaultBlockState());
            try {
                var candidates = SoftAndWetPopTargeting.candidates(user.player);
                test.assertTrue(candidates.stream().noneMatch(c -> c.entityId() == foreign.getId())
                        && candidates.stream().noneMatch(c -> c.entityId() == far.getId())
                        && candidates.stream().anyMatch(c -> c.entityId() == hidden.getId() && !c.perceivable())
                        && SoftAndWetPopTargeting.pick(eye, new Vec3(1, 0, 1), candidates).isEmpty(),
                        "T14: selector rejected wrong owner, range and blocked perception");
                test.assertTrue(!user.power.isSummoned(), "T14 fixture Stand must be recalled");
                user.aim(new Vec3(1, 0, 0));
                var held = user.press("bubble_pop_one", InputMethod.HOLD);
                test.assertTrue(held != null && !pressed.isRemoved() && !released.isRemoved(), "T14: hold must not pop");
                test.assertTrue(AbilityInput.keyReleaseFromNetwork(KEY, user.player, held.generation + 1)
                        == AbilityInput.ReleaseResult.STALE && !pressed.isRemoved(), "T14: stale release ignored");
                user.aim(new Vec3(0, 0, 1));
                test.assertTrue(AbilityInput.keyReleaseFromNetwork(KEY, user.player, held.generation)
                        == AbilityInput.ReleaseResult.RELEASED, "T14: matched generation release");
                test.assertTrue(released.isRemoved() && !pressed.isRemoved() && !foreign.isRemoved()
                                && !hidden.isRemoved() && !far.isRemoved(),
                        "T14/X21: only current aim was expected to pop");
                AbilityInput.keyReleaseFromNetwork(KEY, user.player, held.generation);
                test.assertTrue(!pressed.isRemoved(), "T14: duplicate release ignored");
                user.press("bubble_pop", InputMethod.CLICK);
                test.assertTrue(pressed.isRemoved() && far.isRemoved() && !foreign.isRemoved(), "T14: recalled pop all");
                user.press("bubble_recall", InputMethod.CLICK);
                test.assertTrue(user.power.getAbilityCooldown("bubble_recall") > 0, "T14: recalled recall");
            } finally {
                test.getLevel().setBlockAndUpdate(blocker, previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void t20FinisherEncasesItsHeavyPunchTarget(GameTestHelper test) {
        User user = new User(test);
        var stand = user.summon(test);
        var target = EntityType.COW.create(user.level);
        test.assertTrue(target != null, "T20: missing target fixture");
        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(80.0D);
        target.setHealth(80.0F);
        target.moveTo(user.player.position().add(0, 0, 2));
        target.setNoGravity(true);
        user.level.addFreshEntity(target);
        user.aim(target.getEyePosition().subtract(user.player.getEyePosition()));
        stand.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        stand.setFinisherMeter(1.0F);
        var ability = user.power.updateAvailableMoves().getContextVariation("heavy_punch");
        test.assertTrue("encasement_strike".equals(ability.name()), "T20: heavy punch did not resolve to finisher");
        user.press(ability.name(), InputMethod.CLICK);
        test.runAfterDelay(24, () -> {
            try (user) {
                test.assertTrue(target.getHealth() < 80.0F && Encasement.isEncased(target)
                                && !target.hasEffect(rotp.core.init.ModStatusEffects.STUN),
                        "T20: finisher should damage and encase without Stun");
            } finally {
                target.discard();
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void t23DimensionEventReleasesOriginalDimension(GameTestHelper test) {
        try (User user = new User(test); User other = new User(test)) {
            Vec3 pos = user.player.getEyePosition().add(5, 3, 0);
            var item = new ItemEntity(user.level, pos.x + 0.45, pos.y, pos.z, new ItemStack(Items.IRON_NUGGET, 5));
            user.level.addFreshEntity(item);
            user.aim(new Vec3(1, 0, 0));
            var bubble = user.spawnBubble(pos, PlunderKind.ITEMS);
            var foreign = other.bubble(0, 4, 0, PlunderKind.SOUND);
            for (int i = 0; i < 3 && !bubble.isCarrying(); i++) {
                bubble.tick();
            }
            test.assertTrue(item.isRemoved() && bubble.getCarriedItem().getCount() == 5, "T23: loading the item");
            SoftAndWetEvents.Game.changeDimension(new PlayerEvent.PlayerChangedDimensionEvent(
                    user.player, test.getLevel().dimension(), Level.NETHER));
            var drops = user.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos, pos).inflate(2),
                    entity -> entity.getItem().is(Items.IRON_NUGGET));
            try {
                int total = drops.stream().mapToInt(entity -> entity.getItem().getCount()).sum();
                test.assertTrue(bubble.isRemoved() && !foreign.isRemoved() && total == 5,
                        "T23/X20: release the original dimension contents exactly once");
            } finally {
                drops.forEach(ItemEntity::discard);
            }
        }
        test.succeed();
    }

    // Ten blocks around it reach into the fields beside this one: alone, or it takes a neighbour's effects away.
    @GameTest(template = "empty", batch = "sw_nullification")
    public static void t24NullificationReturnsSightAndEndsEncasement(GameTestHelper test) {
        try (User user = new User(test); User caster = new User(test); User target = new User(test)) {
            Vec3 eye = user.player.getEyePosition();
            caster.player.moveTo(eye.add(4, -1, 0));
            target.player.moveTo(eye.add(0, -1, 2));
            user.aim(new Vec3(0, 0, 1));
            var sight = PlunderBubbleEntity.launch(user.player, eye.add(0, 0, 1), new Vec3(0, 0, 1),
                    PlunderKind.SIGHT, false);
            test.assertTrue(test.getLevel().addFreshEntity(sight), "T24: no sight fixture");
            for (int i = 0; i < 7 && !sight.isCarrying(); i++) {
                sight.tick();
            }
            test.assertTrue(sight.isCarrying() && target.player.hasEffect(MobEffects.BLINDNESS),
                    "T24: fixture must steal sight");
            test.assertTrue(Encasement.encaseSelf(user.player), "T24: encasement fixture");
            var trail = BubbleLadders.Trail.start(user.player);
            test.assertTrue(BubbleLadders.place(user.player, trail, 0), "T24: ladder fixture");
            var casterOwn = caster.spawnBubble(eye.add(0, 2, 0), PlunderKind.SOUND);
            var distant = user.spawnBubble(eye.add(0, 35, 0), PlunderKind.SOUND);
            var placedLiquid = BlockPos.containing(eye.add(4, 2, 5));
            var original = user.level.getBlockState(placedLiquid);
            user.level.setBlockAndUpdate(placedLiquid, Blocks.WATER.defaultBlockState());
            try {
                StandNullificationEvent.post(caster.player, eye, 10, SoftAndWetAddon.id("test_nullification"));
                test.assertTrue(sight.isRemoved() && !target.player.hasEffect(MobEffects.BLINDNESS)
                        && !PlunderedState.get(target.player).has(PlunderKind.SIGHT), "T24/X16: sight must be returned");
                test.assertTrue(!Encasement.isEncased(user.player) && !casterOwn.isRemoved() && !distant.isRemoved(),
                        "T24: nullification range and caster ownership");
                test.assertTrue(user.level.getBlockState(trail.position(0)).isAir()
                        && user.level.getBlockState(placedLiquid).is(Blocks.WATER),
                        "T24: scaffold cleared while completed liquid placement stays");
            } finally {
                user.level.setBlockAndUpdate(placedLiquid, original);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void clearingStandHarmKeepsAnAllysBubbleButEndsAHostileWrap(GameTestHelper test) {
        try (User owner = new User(test); User target = new User(test); User caster = new User(test)) {
            var source = SoftAndWetAddon.id("test_nullification");
            test.assertTrue(Encasement.encaseHostile(owner.player, target.player), "Could not wrap the target");
            StandNullificationEvent.postStandHarm(caster.player, target.player, source);
            test.assertTrue(!Encasement.isEncased(target.player), "A hostile wrap survived");

            var scoreboard = owner.level.getScoreboard();
            var team = scoreboard.addPlayerTeam("sw_ally_wrap");
            try {
                scoreboard.addPlayerToTeam(owner.player.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(target.player.getScoreboardName(), team);
                owner.aim(new Vec3(0, 1, 0));
                var bubble = Encasement.place(owner.player);
                test.assertTrue(bubble != null && Encasement.enter(bubble, target.player), "Could not enter an ally's bubble");
                StandNullificationEvent.postStandHarm(caster.player, target.player, source);
                test.assertTrue(Encasement.lift(target.player), "The ally's bubble no longer lifts its occupant");
            } finally {
                scoreboard.removePlayerTeam(team);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t25TargetGate(GameTestHelper test) {
        try (User user = new User(test); User other = new User(test)) {
            var cow = EntityType.COW.create(test.getLevel());
            var boss = EntityType.WARDEN.create(test.getLevel());
            test.assertTrue(!SoftAndWetTargets.mayAffect(user.player, user.player, SoftAndWetTargets.Kind.DAMAGE)
                    && SoftAndWetTargets.mayAffect(user.player, cow, SoftAndWetTargets.Kind.SIGHT), "T25/X17: self exclusion");
            user.summon(test);
            test.assertTrue(!SoftAndWetTargets.mayAffect(user.player, user.power.getSummonedStandEntity(),
                    SoftAndWetTargets.Kind.SIGHT), "T25: own Stand immune");
            user.player.startRiding(cow, true);
            test.assertTrue(user.player.getVehicle() == cow
                    && !SoftAndWetTargets.mayAffect(user.player, cow, SoftAndWetTargets.Kind.SIGHT),
                    "T25: own mount immune");
            user.player.stopRiding();
            var scoreboard = user.level.getScoreboard();
            var team = scoreboard.addPlayerTeam("sw_t25_fixture");
            try {
                team.setAllowFriendlyFire(false);
                scoreboard.addPlayerToTeam(user.player.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(other.player.getScoreboardName(), team);
                test.assertTrue(!SoftAndWetTargets.mayAffect(user.player, other.player, SoftAndWetTargets.Kind.DAMAGE),
                        "T25: no friendly fire");
            } finally {
                scoreboard.removePlayerTeam(team);
            }
            other.player.setGameMode(GameType.CREATIVE);
            test.assertTrue(!SoftAndWetTargets.mayAffect(user.player, other.player, SoftAndWetTargets.Kind.SIGHT),
                    "T25: creative immune");
            other.player.setGameMode(GameType.SPECTATOR);
            test.assertTrue(!SoftAndWetTargets.mayAffect(user.player, other.player, SoftAndWetTargets.Kind.SIGHT),
                    "T25: spectator immune");
            test.assertTrue(!SoftAndWetTargets.mayAffect(user.player, boss, SoftAndWetTargets.Kind.SIGHT)
                    && SoftAndWetTargets.mayAffect(user.player, boss, SoftAndWetTargets.Kind.DAMAGE), "T25: boss kinds");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t27ProductionPacketCodecs(GameTestHelper test) {
        roundTrip(test, SoftAndWetPayloads.PlunderPick.CODEC, new SoftAndWetPayloads.PlunderPick(7));
        roundTrip(test, SoftAndWetPayloads.ShootingState.CODEC,
                new SoftAndWetPayloads.ShootingState(true, 0.75F, 0.9F, 198, 2));
        var entry = new PlunderedState.Entry(PlunderKind.SIGHT, UUID.randomUUID(), UUID.randomUUID(), 76, 8, 1);
        roundTrip(test, SoftAndWetPayloads.Plundered.CODEC,
                new SoftAndWetPayloads.Plundered(43, new PlunderedState(List.of(entry), 89)));
        test.succeed();
    }

    private static <T> void roundTrip(GameTestHelper test, StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            codec.encode(buffer, payload);
            test.assertTrue(payload.equals(codec.decode(buffer)) && !buffer.isReadable(), "T27: payload codec mismatch");
        } finally {
            buffer.release();
        }
    }

    static final class User implements AutoCloseable {
        final ServerLevel level;
        final ServerPlayer player;
        final StandPower power;
        final List<String> actionBar = new ArrayList<>();
        final List<TrStandAbilityCooldownPacket> spreadCooldowns = new ArrayList<>();
        final List<SoftAndWetPayloads.ShootingState> shootingStates = new ArrayList<>();
        final List<SoftAndWetPayloads.ShootingPose> shootingPoses = new ArrayList<>();
        final List<SoftAndWetPayloads.Plundered> plundered = new ArrayList<>();
        private final EmbeddedChannel channel;

        User(GameTestHelper test) {
            this(test, 4);
        }

        User(GameTestHelper test, int resolve) {
            level = test.getLevel();
            UUID identity = UUID.randomUUID();
            GameProfile profile = new GameProfile(identity, "sw_" + identity.toString().substring(0, 8));
            player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
                @Override
                public void displayClientMessage(Component message, boolean overlay) {
                    if (overlay) {
                        actionBar.add(message.getContents() instanceof TranslatableContents contents
                                ? contents.getKey() : message.getString());
                    }
                }
            };
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            new SilentListener(level.getServer(), connection, player, CommonListenerCookie.createInitial(profile, false), this);
            player.moveTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(0, 5, 0))));
            player.setNoGravity(true);
            level.addNewPlayer(player);
            player.setGameMode(GameType.SURVIVAL);
            power = PowerClass.STAND.attachGet(player);
            test.assertTrue(StandPowerTransitions.insert(power, new StandInstance(SoftAndWetAddon.SOFT_AND_WET.get()))
                    .status() == StandPowerTransitions.Status.APPLIED, "Could not grant Soft and Wet");
            power.setResolveLevel(resolve);
        }

        StandEntity summon(GameTestHelper test) {
            test.assertTrue(SoftAndWetAddon.SOFT_AND_WET.get().summon(player, power), "Could not summon Soft and Wet");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.setNoGravity(true);
            return stand;
        }

        HeldInputEntry press(String name, InputMethod method) {
            var ability = power.getAbility(name);
            return AbilityInput.keyPress(KEY, ability, player, null, method, 0, BufferingState.clickOnly(), ability.abilityId);
        }

        void release() {
            AbilityInput.keyRelease(KEY, player);
        }

        boolean admits(String name, InputMethod method) {
            AvailableAbilities abilities = new AvailableAbilities();
            abilities.update(power, power.getMoveset());
            return AbilityInput.withConditionCheck(abilities.getContextVariationContainer(name), player, method);
        }

        void aim(Vec3 direction) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition().add(direction));
        }

        List<PlunderBubbleEntity> bubbles() {
            return BubbleVolleyAbility.owned(level, player.getUUID());
        }

        PlunderBubbleEntity bubble(double x, double y, double z, PlunderKind kind) {
            return spawnBubble(player.getEyePosition().add(x, y, z), kind);
        }

        PlunderBubbleEntity spawnBubble(Vec3 point, PlunderKind kind) {
            var bubble = PlunderBubbleEntity.launch(player, point, new Vec3(1, 0, 0), kind, false);
            if (!level.addFreshEntity(bubble)) {
                throw new IllegalStateException("Could not add test bubble");
            }
            return bubble;
        }

        @Override
        public void close() {
            SoftAndWetEvents.Game.releaseOwnedIn(level, player.getUUID());
            if (power.getSummonedStandEntity() != null) {
                power.getSummonedStandEntity().discard();
            }
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            channel.finishAndReleaseAll();
        }
    }

    private static final class SilentListener extends ServerGamePacketListenerImpl {
        private final User user;

        private SilentListener(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie,
                User user) {
            super(server, connection, player, cookie);
            this.user = user;
        }

        @Override public void send(Packet<?> packet) { record(packet); }
        @Override public void send(Packet<?> packet, PacketSendListener listener) { record(packet); }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof TrStandAbilityCooldownPacket cooldown
                        && cooldown.abilityName().equals("rotp_sw:plunder_spread")) {
                    user.spreadCooldowns.add(cooldown);
                }
                if (custom.payload() instanceof SoftAndWetPayloads.ShootingState state) {
                    user.shootingStates.add(state);
                }
                if (custom.payload() instanceof SoftAndWetPayloads.ShootingPose pose) {
                    user.shootingPoses.add(pose);
                }
                if (custom.payload() instanceof SoftAndWetPayloads.Plundered plundered) {
                    user.plundered.add(plundered);
                }
            }
        }
    }
}
