package rotp.addons.anubis.gametest;

import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.ledger.Arrival;
import rotp.addons.anubis.net.AnubisActs;
import rotp.addons.anubis.net.AnubisPackets;
import rotp.addons.anubis.strike.BladeDamage;
import rotp.addons.anubis.strike.MoveView;
import rotp.addons.anubis.strike.Rests;
import rotp.addons.anubis.strike.Stroke;
import rotp.core.api.stand.UsableWithStandOutItems;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

/** The same survival player and unarmoured target for the five holder comparisons. */
public final class BladeComparison implements GameTestListener {
    private static final int PRESS = 40;
    private static final int DRAW = 130;
    private static final int COMBO = 170;
    private final GameTestHelper test;
    private final ServerPlayer player;
    private final EmbeddedChannel channel;
    private final StandPower power;
    private final Mob target;
    private final Vec3 here;
    private HamonData hamon;
    private ItemStack sword;
    private float fist, plain, skill, before;
    private int fistTicks, plainTicks, skillTicks;
    private String skillName = "none";
    private final ArrayList<Float> cuts = new ArrayList<>();
    private final ArrayList<Integer> steps = new ArrayList<>();

    public static void compare(GameTestHelper test, String name, StandType type, Consumer<ServerPlayer> form,
            String attack, boolean withHamon) {
        BladeComparison scene = new BladeComparison(test, name);
        test.testInfo.addListener(scene);
        scene.begin(type, form, withHamon);
        test.onEachTick(() -> scene.tick(name, attack));
    }

    private BladeComparison(GameTestHelper test, String name) {
        this(test, name, false);
    }

    private BladeComparison(GameTestHelper test, String name, boolean undead) {
        this.test = test;
        var level = test.getLevel();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        here = test.absoluteVec(new Vec3(2.5, 4, 1.5));
        player.moveTo(here.x, here.y, here.z, 0, 15);
        power = PowerClass.STAND.attachGet(player);
        target = undead ? test.spawnWithNoFreeWill(EntityType.HUSK, 2, 4, 3)
                : test.spawnWithNoFreeWill(EntityType.COW, 2, 4, 3);
        if (undead) target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(512);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(target.getMaxHealth());
        test.assertTrue(target.getArmorValue() == 0, "Target must be unarmoured");
    }

    private void begin(StandType type, Consumer<ServerPlayer> form, boolean withHamon) {
        if (withHamon) {
            var personal = PowerClass.PLAYER_POWER.attachGet(player);
            personal.setPowerType(ModPlayerPowers.HAMON.get());
            hamon = personal.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            hamon.setBreathingLevel(HamonData.MAX_BREATHING_LEVEL);
            hamon.setHamonStatPoints(HamonData.HamonStat.STRENGTH, HamonData.MAX_HAMON_POINTS, true, true);
            hamon.setHamonStatPoints(HamonData.HamonStat.CONTROL, HamonData.MAX_HAMON_POINTS, true, true);
            hamon.learnSkill(ModHamonSkills.REBUFF_OVERDRIVE.get());
            hamon.setBreathStability(hamon.getMaxBreathStability());
        }
        if (type != null) {
            power.setStand(type);
            power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            test.assertTrue(type.summon(player, power), "Could not summon " + type.getId());
            form.accept(player);
        }
    }

    private void tick(String name, String attack) {
        int t = Math.toIntExact(test.getTick());
        target.setPos(here.add(0, 0, 2));
        target.setDeltaMovement(Vec3.ZERO);
        player.setXRot(15);
        player.setYRot(0);
        player.setYHeadRot(0);
        // The test connection sends no movement packets to advance the hand's attack strength.
        if (t < PRESS || t > DRAW && t < DRAW + 16) player.doTick();
        if (t == 20) {
            fistTicks = fullSwingTicks();
            fist = plainHit();
        }
        if (attack != null && t == PRESS) {
            ready();
            var stand = power.getSummonedStandEntity();
            var aim = new ActionTarget(target);
            LivingComponentAction.getComponent(player).entityAim.setTarget(aim);
            if (stand != null) LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
            Power<?> source = hamon == null ? power : PowerClass.PLAYER_POWER.get(player);
            var slot = source.getAbility(attack);
            var move = source.updateAvailableMoves().getCheckedContainerFor(source, slot);
            test.assertTrue(AbilityInput.withConditionCheck(move, player, InputMethod.CLICK), "Refused " + attack);
            skillName = move.ability.name();
            var input = BufferingState.clickOnly();
            AbilityInput.keyPress((short) 61, move.ability, player, null, InputMethod.CLICK, 0, input, slot.getAbilityId());
            AbilityInput.keyRelease((short) 61, player);
            test.assertTrue(input.isActionSuccess, "Did not start " + skillName);
        }
        if (attack != null && t > PRESS && t < DRAW && skillTicks == 0) {
            var action = LivingComponentAction.getCurEntityAction(hamon == null ? power.getSummonedStandEntity() : player);
            if (action == null || action.isOver() || skillName.equals("punch") && action.getPhase() == ActionPhase.RECOVERY) {
                skill = before - target.getHealth();
                int cooldown = hamon == null ? power.getAbilityCooldown(skillName) : hamon.getAbilityCooldown(skillName);
                skillTicks = t - PRESS + cooldown;
            }
        }
        if (t == DRAW) {
            test.assertTrue(attack == null || skill > 0, "No landed " + skillName + " in " + skillTicks + " ticks");
            sword = Dwellings.bring(test.getLevel(), player.blockPosition(), Arrival.Way.HAND);
            draw();
            if ("example_stand_heavy_punch".equals(attack)) {
                var binding = power.getMoveset().controlScheme.defaultGroup.separateBinds.get(attack);
                test.assertTrue(binding != null && binding.getFirst() == InputMethod.CLICK
                        && binding.getSecond() instanceof InputKey key && key.device == InputKey.RMB.device
                        && key.keyCode == InputKey.RMB.keyCode && key.modifier == null,
                        "Heavy lost its use-button click binding");
                boolean tagged = UsableWithStandOutItems.inUseHand(player.getMainHandItem(), player.getOffhandItem());
                test.assertTrue(UsableWithStandOutItems.keepsRightClick(power.isSummoned(), true, true, tagged)
                        && !UsableWithStandOutItems.keepsRightClick(power.isSummoned(), true, false, tagged),
                        "The drawn antique should keep bare use and yield Variation + use to Heavy");
            }
        }
        if (t == DRAW + 16) {
            plainTicks = fullSwingTicks();
            plain = plainHit();
            Grips.release(player, EndReason.SHEATHED);
        }
        if (t == COMBO) {
            draw();
            ready();
            slash();
        }
        if (t <= COMBO) return;
        var move = MoveView.of(player, 0);
        if (move != null && move.step() == steps.size()) steps.add(t - COMBO - 1);
        if (target.getHealth() < before) {
            cuts.add(before - target.getHealth());
            before = target.getHealth();
            if (cuts.size() < 3) slash();
        }
        if (move == null) {
            test.assertTrue(cuts.size() == 3 && steps.size() == 3, "Incomplete combo " + cuts + " starts " + steps);
            steps.add(t - COMBO);
            double total = cuts.stream().mapToDouble(Float::doubleValue).sum();
            double fistDps = fist * 20.0 / fistTicks;
            double skillDps = skillTicks == 0 ? 0 : skill * 20.0 / skillTicks;
            double plainDps = plain * 20.0 / plainTicks;
            double comboDps = total * 20 / (t - COMBO);
            LogUtils.getLogger().info("A29-BLOWS {} fist={} ticks={} dps={} skill={} damage={} ticks={} dps={} "
                    + "plain={} ticks={} dps={} cuts={} starts/end={} mean={} dps={} resolve={}", name,
                    fist, fistTicks, fistDps, skillName, skill, skillTicks, skillDps,
                    plain, plainTicks, plainDps, cuts, steps, total / 3, comboDps, power.getResolveLevel());
            test.assertTrue(plain >= fist, name + " plain sword " + plain + " fell below fist " + fist);
            for (int step = 0; step < cuts.size(); step++) {
                test.assertTrue(cuts.get(step) >= fist, name + " stroke " + (step + 1) + " dealt " + cuts.get(step)
                        + " below fist " + fist);
            }
            double requiredDps = Math.max(fistDps, skillDps);
            test.assertTrue(plainDps >= requiredDps, name + " plain sword DPS " + plainDps + " below " + requiredDps);
            test.assertTrue(comboDps >= requiredDps, name + " combo DPS " + comboDps + " below " + requiredDps);
            test.succeed();
        }
    }

    private void ready() {
        if (hamon != null) hamon.setEnergy(hamon.getMaxEnergy());
        if (power.hasPower()) power.setStamina(power.getMaxStamina());
        before = target.getHealth();
    }

    private int fullSwingTicks() {
        return Math.max(10, (int) Math.ceil(player.getCurrentItemAttackStrengthDelay() - 0.5F));
    }

    private float plainHit() {
        ready();
        test.assertTrue(player.getAttackStrengthScale(0.5F) == 1, "Swing had not recharged");
        player.attack(target);
        test.assertTrue(target.getHealth() < before, "Plain swing missed");
        return before - target.getHealth();
    }

    private void draw() {
        test.assertTrue(Grips.takeUp(player, InteractionHand.MAIN_HAND, sword, true).done() && Grips.holdsBare(player, sword),
                "Did not draw the antique sword");
    }

    private void slash() {
        test.assertTrue(AnubisActs.press(player, HolderAct.SLASH).done(), "Slash was not accepted");
    }

    private Infused infused;

    public static void infusion(GameTestHelper helper, StandType type, BladeCoat.Kind coat, String attack) {
        boolean vines = coat == BladeCoat.Kind.VINES;
        BladeComparison scene = new BladeComparison(helper, vines ? "Vines" : "Chill", vines);
        helper.testInfo.addListener(scene);
        scene.infused = scene.new Infused(coat);
        scene.infused.start(type);
        helper.onEachTick(() -> scene.infused.tick(attack));
    }

    private final class Infused {
        private final BladeCoat.Kind coat;
        private final Consumer<LivingDamageEvent.Post> damage = this::damage;
        private final Consumer<MobEffectEvent.Added> effect = this::effect;
        private final ArrayList<Runnable> floor = new ArrayList<>();
        private int started, activated, bladeHits, contacts, freezes;
        private float steel, contact, plainSteel, plainDps;
        private HolderAct move;

        Infused(BladeCoat.Kind coat) {
            this.coat = coat;
        }

        void start(StandType type) {
            var level = test.getLevel();
            BlockPos foot = BlockPos.containing(here).below();
            for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-1, 0, -1), foot.offset(1, 0, 9))) {
                BlockPos at = pos.immutable();
                var old = level.getBlockState(at);
                floor.add(() -> level.setBlockAndUpdate(at, old));
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            }
            player.setNoGravity(false);
            target.setNoGravity(false);
            boolean vines = coat == BladeCoat.Kind.VINES;
            sword = vines ? Dwellings.unseen(new ItemStack(Items.DIAMOND_SWORD))
                    : Dwellings.bring(level, foot.above(), Arrival.Way.HAND);
            if (vines) begin(type, p -> {}, false);
            draw();
            press(HolderAct.INFUSE);
            test.assertTrue(BladeInfusions.of(player) == null && !BladeInfusions.runs(player),
                    "Infusion without the suit or without personal Hamon");
            Grips.release(player, EndReason.SHEATHED);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            if (vines) {
                begin(null, p -> {}, true);
                hamon.learnSkill(ModHamonSkills.HAMON_SPREAD.get());
            } else begin(type, p -> {}, false);
            NeoForge.EVENT_BUS.addListener(damage);
            NeoForge.EVENT_BUS.addListener(effect);
        }

        private void press(HolderAct act) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(new AnubisPackets.Act(act, true)));
        }

        private boolean coated() {
            var view = GripView.of(player);
            return view != null && view.coats().stream().anyMatch(layer -> layer.kind() == coat);
        }

        private float balance() {
            return hamon == null ? power.getStamina() : hamon.getEnergy();
        }

        private void activate(int t) {
            var infusion = BladeInfusions.of(player);
            test.assertTrue(infusion != null && infusion.name().equals(hamon == null ? "chill" : "hamon")
                    && !coated(), "Missing infusion or premature coat");
            float price = hamon == null ? power.getStaminaCostShare(160) : 750;
            float shortBalance = hamon == null ? price - 1 : 0;
            if (hamon == null) power.setStamina(shortBalance);
            else hamon.setEnergy(0);
            test.assertFalse(infusion.canPay(player), "Insufficient balance lit the slot");
            press(HolderAct.INFUSE);
            test.assertTrue(!BladeInfusions.runs(player) && balance() == shortBalance && Rests.ticksLeft(player, HolderAct.INFUSE) == 0,
                    "Unpaid infusion started, charged or rested");
            if (hamon == null) {
                power.setStamina(price);
                test.assertTrue(infusion.canPay(player), "One second of Freeze did not light the slot");
            }
            ready();
            float expected = balance() - price;
            test.assertTrue(infusion.canPay(player), "Full bar left the slot dim");
            press(HolderAct.INFUSE);
            press(HolderAct.INFUSE);
            test.assertTrue(coated() && BladeInfusions.shareLeft(player, 0) == 1 && Math.abs(balance() - expected) < 0.01F,
                    coat + " payment or coat wrong: " + balance() + " expected " + expected + " " + GripView.of(player));
            activated = t;
        }

        private void damage(LivingDamageEvent.Post hit) {
            if (move == null || hit.getEntity() != target || hit.getNewDamage() <= 0) return;
            if (hit.getSource() instanceof BladeDamage) {
                bladeHits++;
                steel += hit.getNewDamage();
            } else if (hit.getSource().is(hamon == null ? ModDamageTypes.VAMPIRE_FREEZE : ModDamageTypes.HAMON)) {
                contacts++;
                contact += hit.getNewDamage();
            }
        }

        private void effect(MobEffectEvent.Added added) {
            var status = added.getEffectInstance();
            if (move != null && added.getEntity() == target && status.getEffect().equals(ModStatusEffects.FREEZE)
                    && status.getDuration() == 60 && status.getAmplifier() == 1) freezes++;
        }

        void tick(String attack) {
            int t = Math.toIntExact(test.getTick());
            if (t < DRAW) {
                if (t != 20) BladeComparison.this.tick(coat.name(), attack);
                return;
            }
            player.doTick();
            if (t == DRAW) {
                test.assertTrue(skill > 0 && player.onGround() && power.getSummonedStandEntity().isFollowingUser(),
                        "Missing grounded single press " + skillName + " " + skill);
                draw();
                startStroke(t, HolderAct.PHASING);
            } else if (move != null) {
                if (MoveView.of(player, 0) == null) finishStroke(t);
            } else if (activated == 0 && Rests.ticksLeft(player, HolderAct.PHASING) == 0) {
                activate(t);
                startStroke(t, HolderAct.PHASING);
            } else if (activated != 0 && t == activated + 36) {
                startStroke(t, HolderAct.DRAW_SLASH);
            } else if (activated != 0 && t == activated + 199) {
                test.assertTrue(coated() && BladeInfusions.runs(player), "Infusion expired early");
            } else if (activated != 0 && t == activated + 201) {
                test.assertTrue(!coated() && !BladeInfusions.runs(player) && Rests.ticksLeft(player, HolderAct.INFUSE) == 399,
                        "Infusion did not end after 200 ticks");
                test.succeed();
            }
        }

        private void startStroke(int t, HolderAct act) {
            boolean dash = act == HolderAct.DRAW_SLASH;
            target.setPos(player.position().add(0, 0, dash ? 6 : 2));
            target.setDeltaMovement(Vec3.ZERO);
            player.setXRot(hamon == null ? 15 : 5);
            player.setYRot(0);
            ready();
            Grips.of(player).setMomentum(0);
            bladeHits = contacts = freezes = 0;
            steel = contact = 0;
            started = t;
            move = act;
            press(act);
            var view = MoveView.of(player, 0);
            test.assertTrue(player.onGround() && power.getSummonedStandEntity().isFollowingUser()
                    && view != null && view.act() == act, "No grounded " + act + " with following Stand: " + view);
        }

        private void finishStroke(int t) {
            float amount = before - target.getHealth();
            float dps = amount * 20 / (t - started);
            boolean dash = move == HolderAct.DRAW_SLASH;
            LogUtils.getLogger().info("A31 {} single={} hp={} ticks={} dps={} infused={} {} hp={} ticks={} dps={} steel={} contact={} count={} freeze={} advance={}",
                    coat, skillName, skill, skillTicks, skill * 20 / skillTicks, activated != 0, move, amount,
                    t - started, dps, steel, contact, contacts, freezes, player.getZ() - here.z);
            test.assertTrue(bladeHits == 1 && Math.abs(amount - steel - contact) < 0.01F, "Expected one cut plus its contact");
            test.assertTrue(contacts == (hamon != null && activated != 0 ? 2 : 1)
                    && freezes == (hamon == null && activated != 0 ? 1 : 0), "Wrong number of effects");
            if (activated == 0) {
                plainSteel = steel;
                plainDps = dps;
            } else {
                float ratio = dash ? Stroke.DRAW_SLASH.shape().damageScale() / Stroke.PHASING.shape().damageScale() : 1;
                test.assertTrue(Math.abs(steel - plainSteel * ratio * 1.5F) < 0.01F, "Wrong physical damage factor");
                test.assertTrue(dps > plainDps && dps > skill * 20 / skillTicks, "Infused DPS fell below a baseline");
                if (hamon != null) test.assertTrue(target.hasEffect(ModStatusEffects.HAMON_SPREAD), "Hamon did not spread");
                if (dash) test.assertTrue(player.getZ() > here.z + 2, "Dash failed to close six blocks");
            }
            move = null;
        }

        void close() {
            NeoForge.EVENT_BUS.unregister(damage);
            NeoForge.EVENT_BUS.unregister(effect);
            floor.forEach(Runnable::run);
        }
    }

    private void close() {
        if (infused != null) infused.close();
        if (sword != null) {
            Dwellings.goBack(player.server);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        target.discard();
        if (power.isSummoned()) power.getPowerType().forceUnsummon(player, power);
        player.connection.disconnect(Component.empty());
        channel.finishAndReleaseAll();
    }

    @Override public void testStructureLoaded(GameTestInfo info) {}
    @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
}
