package rotp.addons.tomboftheboom.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tomboftheboom.ArmorConfig;
import rotp.addons.tomboftheboom.Blademail;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.damage.LateDefences;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlademailGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;

    private BlademailGameTests() {}

    private static Wolf companion(GameTestHelper helper, LivingEntity owner) {
        Wolf wolf = helper.spawn(EntityType.WOLF, 7, 3, 3);
        wolf.setNoAi(true);
        wolf.setNoGravity(true);
        wolf.setOwnerUUID(owner.getUUID());
        wolf.setTame(true, false);
        CreatureBonds.invalidate(wolf);
        return wolf;
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void blademailBurstsOnTheTargetAndRecastsToRemove(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        Cow target = SandGameTests.cow(helper, 12, 8);
        float health = target.getHealth();
        helper.assertTrue(Blademail.apply(user, target) && target.hasEffect(Blademail.EFFECT)
                && target.getHealth() == health - 4.0F && !user.hasEffect(Blademail.EFFECT),
                "Only the enemy should receive the four-point burst and the blades");
        helper.assertTrue(target.getEffect(Blademail.EFFECT).getDuration() == 200
                && ModStatusEffects.TRACKED_EFFECTS.contains(Blademail.EFFECT),
                "The ten-second effect must also be visible to players starting to track its wearer");
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(Blademail.apply(user, target) && !target.hasEffect(Blademail.EFFECT)
                    && target.getHealth() == health - 4.0F, "Recasting must remove the blades without a second burst");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladeSpikesFollowVisibleMobEffect(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        Cow wearer = SandGameTests.cow(helper, 12, 8);
        helper.assertTrue(!Blademail.showsSpikes(wearer) && Blademail.apply(user, wearer)
                && Blademail.showsSpikes(wearer), "A visible mob must show spikes only after receiving blades");
        wearer.setInvisible(true);
        helper.assertTrue(!Blademail.showsSpikes(wearer), "The shards revealed an invisible mob");
        wearer.setInvisible(false);
        helper.assertTrue(Blademail.showsSpikes(wearer) && Blademail.apply(user, wearer)
                && !Blademail.showsSpikes(wearer), "A recast left the mob's shards visible");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void hostileBladesSparePlayerAndAlly(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Cow wearer = SandGameTests.cow(helper, 12, 8);
            Cow outsider = SandGameTests.cow(helper, 12, 9);
            // Record attempted thorns before temporary spawn protection can hide a bad hit.
            var user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BladeCaster")) {
                int thorns;

                @Override
                public boolean hurt(DamageSource source, float amount) {
                    if (source.is(DamageTypes.THORNS)) thorns++;
                    return super.hurt(source, amount);
                }
            };
            user.setPos(wearer.position().add(1, 0, 0));
            user.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(helper.getLevel().addFreshEntity(user), "Failed to add the player caster");
            try {
                var power = PowerClass.STAND.attachGet(user);
                helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(TombOfTheBoomAddon.STAND.get())).applied(),
                        "Failed to give the player Tomb of the Boom");
                Wolf ally = companion(helper, user);
                ally.setPos(wearer.position().add(-1, 0, 0));
                float health = ally.getHealth();
                float outside = outsider.getHealth();
                helper.assertTrue(user.isAlliedTo(ally) && Blademail.apply(user, wearer), "Missing bond or hostile cast");
                Blademail.EFFECT.get().applyEffectTick(wearer, 0);
                helper.assertTrue(user.thorns == 0 && ally.getHealth() == health && outsider.getHealth() == outside - 2.5F,
                        "Enemy contact must cut only the unrelated bystander");

                var sources = wearer.damageSources();
                helper.assertTrue(DamageUtil.hurtThroughInvulTicks(wearer, sources.playerAttack(user), 1.0F)
                        && DamageUtil.hurtThroughInvulTicks(wearer, sources.mobAttack(ally), 1.0F)
                        && DamageUtil.hurtThroughInvulTicks(wearer, sources.mobAttack(outsider), 1.0F),
                        "One of the three melee hits failed to land");
                helper.assertTrue(user.thorns == 0 && ally.getHealth() == health && outsider.getHealth() == outside - 2.75F,
                        "Enemy reflection must spare the caster and its ally without disabling thorns on other attackers");
            } finally {
                user.discard();
            }
            helper.succeed();
        });
    }

    // Its own batch: the burst is switched off for every caster while it runs.
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40, batch = "tomb_no_blade_burst")
    public static void aResistedCastWithoutABurstReportsFailure(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        Cow target = SandGameTests.cow(helper, 12, 8);
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable> resist = event -> {
            if (event.getEntity() == target) {
                event.setResult(net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        };
        net.neoforged.neoforge.common.ModConfigSpec.DoubleValue burst;
        try {
            var field = ArmorConfig.class.getDeclaredField("burstDamage");
            field.setAccessible(true);
            burst = (net.neoforged.neoforge.common.ModConfigSpec.DoubleValue) field.get(null);
        } catch (ReflectiveOperationException missing) {
            throw new AssertionError(missing);
        }
        double previous = burst.get();
        burst.set(0.0);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false,
                net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable.class, resist);
        try {
            float health = target.getHealth();
            helper.assertTrue(!Blademail.apply(user, target) && target.getHealth() == health
                    && !target.hasEffect(Blademail.EFFECT), "A cast that neither cut nor applied the blades reported success");
        } finally {
            NeoForge.EVENT_BUS.unregister(resist);
            burst.set(previous);
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladesStillSpareTheCastersTeamFromAnotherDimension(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        var nether = helper.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(nether != null, "Missing the Nether");
        Cow wearer = EntityType.COW.create(nether);
        Cow ally = EntityType.COW.create(nether);
        wearer.setPos(0, 80, 0);
        ally.setPos(1, 80, 0);
        var scoreboard = helper.getLevel().getScoreboard();
        String name = "tomb_blade_allies";
        var old = scoreboard.getPlayerTeam(name);
        if (old != null) scoreboard.removePlayerTeam(old);
        var team = scoreboard.addPlayerTeam(name);
        try {
            scoreboard.addPlayerToTeam(user.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
            var field = Blademail.class.getDeclaredField("CASTER");
            field.setAccessible(true);
            var caster = (java.util.function.Supplier<net.neoforged.neoforge.attachment.AttachmentType<UUID>>) field.get(null);
            wearer.addEffect(new net.minecraft.world.effect.MobEffectInstance(Blademail.EFFECT, 200));
            wearer.setData(caster.get(), user.getUUID());
            float health = ally.getHealth();
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(wearer, wearer.damageSources().mobAttack(ally), 2.0F),
                    "The ally's hit failed to land");
            helper.assertTrue(ally.getHealth() == health, "The blades cut the caster's teammate while the caster was away");
        } catch (ReflectiveOperationException missing) {
            throw new AssertionError(missing);
        } finally {
            scoreboard.removePlayerTeam(team);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladeBurstScalesWithBlood(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(ArmorConfig.bladeRange(false) == 10 && ArmorConfig.bladeRange(true) == 14,
                    "The bloody cast should extend the ten-block range by four");
            for (int tier = 1; tier <= 3; tier++) {
                Cow target = SandGameTests.cow(helper, 6 + tier * 3, 9);
                for (int i = 0; i < tier; i++) Blood.volleyHit(user, target);
                float before = target.getHealth();
                helper.assertTrue(Blood.tier(user, target) == tier && Blademail.apply(user, target)
                        && target.getHealth() == before - 4 - tier, "Incorrect burst at blood tier " + tier);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladeCastNeedsBloodAtTwelveBlocks(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        var stand = TombGameTests.summon(helper, user);
        Cow target = SandGameTests.cow(helper, 12, 15);
        float health = target.getHealth();
        TombGameTests.start(user, stand, "blademail");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(!target.hasEffect(Blademail.EFFECT) && target.getHealth() == health
                    && !StandPower.get(user).isAbilityOnCooldown("blademail"),
                    "A dry target at twelve blocks should not take a burst or spend the cooldown");
            Blood.volleyHit(user, target);
            TombGameTests.start(user, stand, "blademail");
        });
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(target.hasEffect(Blademail.EFFECT) && target.getHealth() < health
                    && StandPower.get(user).isAbilityOnCooldown("blademail_self"),
                    "A blood mark should put the same target in range and start the shared cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void selfBlademailCutsOnlyAtContactEveryHalfSecond(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        Cow near = SandGameTests.cow(helper, 11, 3);
        Cow far = SandGameTests.cow(helper, 14, 3);
        near.setPos(user.position().add(1.25, 0, 0));
        far.setPos(user.position().add(-1.35, 0, 0));
        float ownHealth = user.getHealth();
        float health = near.getHealth();
        helper.assertTrue(Blademail.apply(user, user) && user.getHealth() == ownHealth, "Self cast injured the wearer");
        helper.runAfterDelay(3, () -> helper.assertTrue(near.getHealth() == health - 2.5F,
                "Blades must cut a target 0.35 blocks from the wearer"));
        helper.runAfterDelay(8, () -> helper.assertTrue(near.getHealth() == health - 2.5F,
                "A second contact hit arrived in under ten ticks"));
        helper.runAfterDelay(13, () -> {
            helper.assertTrue(near.getHealth() == health - 5.0F && far.getHealth() == health && user.getHealth() == ownHealth,
                    "The second pulse must spare the wearer and a target 0.45 blocks away");
            helper.assertTrue(near.getLastDamageSource() != null && near.getLastDamageSource().is(DamageTypes.THORNS)
                    && near.getLastDamageSource().getEntity() == user, "Contact thorns lost the wearer as source");
            helper.succeed();
        });
    }

    private static Cow shellUser(GameTestHelper helper) {
        Cow user = SandGameTests.user(helper);
        // A four-point hit on a ten-health cow triggers Resolve mitigation on the same hit.
        user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
        user.setHealth(user.getMaxHealth());
        return user;
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void blademailReflectsMeleeOnceAndIgnoresThorns(GameTestHelper helper) {
        Cow user = shellUser(helper);
        Cow attacker = SandGameTests.cow(helper, 12, 9);
        helper.assertTrue(Blademail.apply(user, user), "Failed to apply the defensive variant");
        helper.runAfterDelay(2, () -> {
            float health = attacker.getHealth();
            float before = user.getHealth();
            helper.assertTrue(user.hurt(user.damageSources().mobAttack(attacker), 5.0F)
                    && user.getHealth() == before - 4.0F && attacker.getHealth() == health - 1.0F,
                    "Self blades must reduce the hit by a fifth and reflect a quarter of the amount taken");
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(user, user.damageSources().thorns(attacker), 1.0F)
                    && attacker.getHealth() == health - 1.0F, "Thorns must never trigger another reflection");
            Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
            arrow.setOwner(attacker);
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(user, user.damageSources().arrow(arrow, attacker), 1.0F)
                    && attacker.getHealth() == health - 1.0F, "A ranged attacker did not touch a blade");
            helper.succeed();
        });
    }

    private static float afterShell(Cow wearer, DamageSource source) {
        return NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(wearer, new DamageContainer(source, 5.0F))).getNewDamage();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladeShellUsesTheActualMaterial(GameTestHelper helper) {
        Cow user = shellUser(helper);
        Cow attacker = SandGameTests.cow(helper, 12, 9);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(Blademail.apply(user, user), "Missing self blades");
            var sources = user.damageSources();
            Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
            Snowball snow = new Snowball(EntityType.SNOWBALL, helper.getLevel());
            attacker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            helper.assertTrue(afterShell(user, sources.mobAttack(attacker)) == 4.0F
                    && afterShell(user, sources.thrown(snow, attacker)) == 5.0F,
                    "An iron weapon should be blocked, but not a snowball from its wielder");
            attacker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
            helper.assertTrue(afterShell(user, sources.mobAttack(attacker)) == 5.0F
                    && afterShell(user, sources.arrow(arrow, attacker)) == 4.0F,
                    "A wooden weapon bypasses the shell, but the arrow itself is metal");
            var sand = new rotp.addons.tomboftheboom.SandProjectile(rotp.addons.tomboftheboom.SandProjectile.TYPE.get(),
                    helper.getLevel());
            helper.assertTrue(afterShell(user, sources.thrown(sand, attacker)) == 4.0F, "Iron sand passed the iron shell");
            helper.assertTrue(afterShell(user, sources.indirectMagic(arrow, attacker)) == 5.0F
                    && afterShell(user, sources.source(DamageTypes.IN_FIRE, arrow, attacker)) == 5.0F
                    && afterShell(user, sources.fall()) == 5.0F, "Magic, fire or falling damage was reduced");
            helper.assertTrue(afterShell(user, new StandLinkDamageSource(helper.getLevel(), user,
                    sources.indirectMagic(arrow, attacker))) == 5.0F, "A Stand link hid the magical source");
            helper.assertTrue(Blademail.apply(user, user) && afterShell(user, sources.arrow(arrow, attacker)) == 5.0F,
                    "Recasting left a hidden shell");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladeShellIsToldBeforeTheBlowLands(GameTestHelper helper) {
        Cow user = shellUser(helper);
        Cow attacker = SandGameTests.cow(helper, 12, 9);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(Blademail.apply(user, user), "Missing self blades");
            DamageSource blow = user.damageSources().mobAttack(attacker);
            float before = user.getHealth();
            float told = LateDefences.past(user, blow, 5.0F);
            helper.assertTrue(user.getHealth() == before && user.hasEffect(Blademail.EFFECT), "Asking what the shell takes changed the wearer");
            helper.assertTrue(user.hurt(blow, 5.0F) && told == before - user.getHealth(),
                    "Told " + told + " beforehand, the blow took " + (before - user.getHealth()));
            attacker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
            helper.assertTrue(LateDefences.past(user, blow, 5.0F) == 5.0F && LateDefences.past(attacker, blow, 5.0F) == 5.0F,
                    "A share was told where the shell takes none");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bladeShellBelongsToSelfOnly(GameTestHelper helper) {
        Cow user = shellUser(helper);
        Cow enemy = SandGameTests.cow(helper, 12, 9);
        Wolf companion = companion(helper, user);
        helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(companion),
                new StandInstance(TombOfTheBoomAddon.STAND.get())).applied(), "Could not give the companion its Stand");
        helper.runAfterDelay(2, () -> {
            float health = user.getHealth();
            helper.assertTrue(Blademail.apply(companion, user) && user.hasEffect(Blademail.EFFECT)
                    && user.getHealth() == health, "Friendly support must not burst on the owner");
            helper.assertTrue(afterShell(user, user.damageSources().mobAttack(enemy)) == 5.0F,
                    "Another caster's support blades gave the owner a self shell");
            Cow intruder = SandGameTests.cow(helper, 12, 4);
            float before = intruder.getHealth();
            Blademail.EFFECT.get().applyEffectTick(user, 0);
            helper.assertTrue(intruder.getHealth() == before - 2.5F
                    && user.hurt(user.damageSources().mobAttack(intruder), 4.0F)
                    && intruder.getHealth() == before - 3.5F,
                    "Friendly support must still cut by contact and reflect a quarter of a melee hit");
            helper.assertTrue(Blademail.apply(user, enemy)
                    && afterShell(enemy, enemy.damageSources().mobAttack(user)) == 5.0F,
                    "An offensive cast protected the enemy");
            helper.succeed();
        });
    }
}
