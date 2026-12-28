package rotp.addons.inasilentway;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoundEffectGameTests {
    private SoundEffectGameTests() {}

    @GameTest(template = "empty", setupTicks = 1)
    public static void weaponHarvestIgnoresPlayback(GameTestHelper helper) {
        Cow user = listener(helper, 4);
        SoundBank bank = SoundBank.get(user);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.FIRE_ASPECT), 1);
        user.setItemInHand(InteractionHand.MAIN_HAND, sword);
        Cow victim = cow(helper, 6, 6);
        victim.hurt(user.damageSources().mobAttack(user), 1F);
        helper.assertTrue(bank.has(SoundKind.BURN) && bank.has(SoundKind.CUT),
                "A real Fire Aspect sword hit must capture both sounds once");
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MACE));
        SoundKind.CUT.strike(user, user, victim, 1F);
        helper.assertTrue(bank.has(SoundKind.CUT) && !bank.has(SoundKind.MACE),
                "A stored sound must not recapture the user's weapon");
        SoundCapture.weapon(user, new ItemStack(Items.MACE));
        helper.assertTrue(bank.has(SoundKind.MACE), "A mace hit must teach Smash");
        SoundCapture.weapon(victim, sword);
        helper.assertTrue(!SoundBank.get(victim).has(SoundKind.CUT), "A non-user must not collect sound");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void blockPhaseAndElderSource(GameTestHelper helper) {
        Player user = helper.makeMockPlayer(GameType.SURVIVAL);
        user.setPos(helper.absoluteVec(new Vec3(5, 2, 5)));
        PowerClass.STAND.attachGet(user).setStand(InASilentWayAddon.STAND.get());
        SoundBank bank = SoundBank.get(user);
        useBlock(helper, user, new ItemStack(Items.FLINT_AND_STEEL));
        useBlock(helper, user, new ItemStack(Items.BUCKET));
        helper.assertTrue(bank.has(SoundKind.BURN) && bank.has(SoundKind.FREEZE),
                "Only the BLOCK phase of an igniter or bucket use may unlock these sounds");
        user.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 40), user);
        helper.assertTrue(!bank.has(SoundKind.ELDER_GUARDIAN), "Ordinary fatigue is not a curse");
        var elder = EntityType.ELDER_GUARDIAN.create(helper.getLevel());
        user.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 6000, 2), elder);
        helper.assertTrue(bank.has(SoundKind.ELDER_GUARDIAN), "The elder's curse must unlock the sound");
        helper.succeed();
    }

    private static void useBlock(GameTestHelper helper, Player user, ItemStack stack) {
        user.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var context = new UseOnContext(user, InteractionHand.MAIN_HAND, hit);
        for (var phase : UseItemOnBlockEvent.UsePhase.values()) {
            NeoForge.EVENT_BUS.post(new UseItemOnBlockEvent(context, phase));
        }
    }

    @GameTest(template = "empty", batch = "silent_way_harvest", setupTicks = 1)
    public static void nearbySoundsAndDistantThunder(GameTestHelper helper) {
        var level = helper.getLevel();
        Cow near = listener(helper, 3);
        Cow far = listener(helper, 13);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 2, 6));
        Vec3 origin = Vec3.atCenterOf(pos);
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.ARROW_SHOOT, near.getSoundSource(), 1F, 1F);
        level.gameEvent(GameEvent.SHRIEK, pos, GameEvent.Context.of(near));
        level.explode(null, origin.x, origin.y, origin.z, 0.5F, Level.ExplosionInteraction.NONE);
        var charge = EntityType.WIND_CHARGE.create(level);
        charge.setPos(origin);
        EventHooks.onProjectileImpact(charge, new BlockHitResult(origin, Direction.UP, pos.below(), false));
        for (SoundKind kind : new SoundKind[] { SoundKind.WHOOSH, SoundKind.SHRIEKER, SoundKind.BOOM, SoundKind.WIND_CHARGE }) {
            helper.assertTrue(SoundBank.get(near).has(kind) && !SoundBank.get(far).has(kind),
                    kind + " must reach only the listener in the five-block capture area");
        }
        // Remove before its first tick so this fixture cannot ignite any blocks.
        helper.spawn(EntityType.LIGHTNING_BOLT, 5, 2, 6).discard();
        helper.assertTrue(SoundBank.get(near).has(SoundKind.LIGHTNING)
                && SoundBank.get(far).has(SoundKind.LIGHTNING), "Thunder must carry past five blocks");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void cutBleedsAndBurnScales(GameTestHelper helper) {
        Cow user = listener(helper, 3);
        Cow carrier = cow(helper, 4, 6);
        Cow cut = cow(helper, 5, 6);
        SoundKind.CUT.strike(user, carrier, cut, 1F);
        helper.assertTrue(lost(cut, 0F), "An unlearned sound cannot be replayed");
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).harvest(SoundKind.BURN);
        SoundKind.CUT.strike(user, carrier, cut, 1F);
        var bleeding = cut.getEffect(ModStatusEffects.BLEEDING);
        helper.assertTrue(lost(cut, 6F) && bleeding != null && bleeding.getDuration() == 80,
                "CUT must deal six damage and four seconds of bleeding");
        var source = cut.getLastDamageSource();
        helper.assertTrue(source != null && source.getDirectEntity() == carrier && source.getEntity() == user,
                "Stored damage must retain both the carrier and the Stand user");
        Cow wet = cow(helper, 7, 6);
        Cow damped = cow(helper, 9, 6);
        SoundKind.BURN.strike(user, carrier, wet, 1.5F);
        SoundKind.BURN.strike(user, carrier, damped, 0.65F);
        helper.assertTrue(lost(wet, 7.5F) && lost(damped, 3.25F)
                && wet.getRemainingFireTicks() == 100 && damped.getRemainingFireTicks() == 100,
                "BURN must scale its five damage once and ignite for five seconds");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void blastRadiusAndDirectedGust(GameTestHelper helper) {
        Cow user = listener(helper, 4);
        Cow center = cow(helper, 6, 6);
        Cow edge = cow(helper, 9, 6);
        Cow outside = cow(helper, 9, 7);
        SoundBank.get(user).harvest(SoundKind.BOOM);
        SoundBank.get(user).harvest(SoundKind.WHOOSH);
        SoundKind.BOOM.strike(user, user, center, 1F);
        helper.assertTrue(lost(center, 8F) && lost(edge, 8F) && lost(outside, 0F) && lost(user, 0F),
                "BOOM must strike once in a sphere of radius three and spare its owner");
        helper.assertTrue(SoundBank.get(user).has(SoundKind.BOOM), "Playback must retain the BOOM unlock");
        Cow gust = cow(helper, 11, 6);
        SoundKind.WHOOSH.strike(user, user, gust, 1F);
        helper.assertTrue(lost(gust, 4F) && Math.abs(gust.getDeltaMovement().x - 1.8) < 0.001,
                "WHOOSH must deliver four damage and one directed 1.8 impulse");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void curseDarknessAndFrost(GameTestHelper helper) {
        Cow user = listener(helper, 3);
        Cow creature = cow(helper, 5, 6);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(7, 1, 6)));
        SoundBank.get(user).harvest(SoundKind.ELDER_GUARDIAN);
        SoundBank.get(user).harvest(SoundKind.SHRIEKER);
        SoundBank.get(user).harvest(SoundKind.FREEZE);
        SoundKind.ELDER_GUARDIAN.strike(user, user, creature, 1F);
        SoundKind.ELDER_GUARDIAN.strike(user, user, player, 1F);
        var mobCurse = creature.getEffect(MobEffects.DIG_SLOWDOWN);
        var playerCurse = player.getEffect(MobEffects.DIG_SLOWDOWN);
        helper.assertTrue(mobCurse != null && mobCurse.getAmplifier() == 2 && mobCurse.getDuration() == 200
                && playerCurse != null && playerCurse.getAmplifier() == 2 && playerCurse.getDuration() == 200,
                "Mining Fatigue III must last ten seconds for both targets");
        SoundKind.SHRIEKER.strike(user, user, creature, 1F);
        var darkness = creature.getEffect(MobEffects.DARKNESS);
        helper.assertTrue(darkness != null && darkness.getDuration() == 260 && darkness.getAmplifier() == 2,
                "Shrieker playback must apply Darkness III for 260 ticks");
        SoundKind.FREEZE.strike(user, user, creature, 1F);
        helper.assertTrue(creature.isInPowderSnow && creature.getTicksFrozen() == 200,
                "Freeze must put the target into the powder snow state for the hit");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void fallSmashThunderAndWindCharge(GameTestHelper helper) {
        Cow user = listener(helper, 3);
        Cow target = cow(helper, 5, 6);
        SoundBank.get(user).harvest(SoundKind.MACE);
        SoundBank.get(user).harvest(SoundKind.LIGHTNING);
        SoundBank.get(user).harvest(SoundKind.WIND_CHARGE);
        Cow observer = listener(helper, 12);
        SoundKind.MACE.strike(user, user, target, 1F);
        helper.assertTrue(lost(target, 0F), "A grounded carrier must not trigger a smash");
        user.fallDistance = 4F;
        SoundKind.MACE.strike(user, user, target, 1F);
        helper.assertTrue(lost(target, 14F + 4F * (float) user.getBoundingBox().getSize()),
                "Mace damage must use the carrier's fall distance and size");
        Cow struck = cow(helper, 7, 6);
        SoundKind.LIGHTNING.strike(user, user, struck, 1F);
        helper.assertTrue(lost(struck, 5F) && !SoundBank.get(observer).has(SoundKind.LIGHTNING),
                "Thunder must hit locally without spawning another harvestable lightning bolt");
        Cow gust = cow(helper, 11, 6);
        SoundKind.WIND_CHARGE.strike(user, user, gust, 1F);
        helper.assertTrue(lost(gust, 0F) && gust.getDeltaMovement().y > 0.5,
                "A harvested wind charge must launch its target without WHOOSH damage");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void smashAudioUsesTheCarriersFall(GameTestHelper helper) {
        Cow user = listener(helper, 3);
        SoundBank.get(user).harvest(SoundKind.MACE);
        Cow carrier = cow(helper, 5, 6);
        Cow grounded = cow(helper, 7, 6);
        Cow falling = cow(helper, 9, 6);
        falling.fallDistance = 7F;
        SoundEvent heavy = net.minecraft.sounds.SoundEvents.MACE_SMASH_GROUND_HEAVY;
        SoundEvent ordinary = net.minecraft.sounds.SoundEvents.MACE_SMASH_GROUND;
        List<SoundEvent> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() != helper.getLevel() || event.getSound() == null) return;
            SoundEvent sound = event.getSound().value();
            if (sound == heavy || sound == ordinary) heard.add(sound);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            carrier.fallDistance = 6F;
            SoundKind.MACE.strike(user, carrier, grounded, 1F);
            carrier.fallDistance = 5F;
            SoundKind.MACE.strike(user, carrier, falling, 1F);
            helper.assertTrue(heard.equals(List.of(heavy, ordinary)),
                    "A falling carrier should sound heavy only above five blocks, whatever the victim's fall");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.succeed();
    }

    // R775 review ISW p1 11: vanilla thunder hurt without an attacker, so the caster got no kill, loot or experience.
    @GameTest(template = "empty", setupTicks = 1)
    public static void storedThunderBelongsToItsCaster(GameTestHelper helper) {
        Cow user = listener(helper, 3);
        SoundBank.get(user).harvest(SoundKind.LIGHTNING);
        Cow struck = cow(helper, 7, 6);
        SoundKind.LIGHTNING.strike(user, user, struck, 1F);
        var source = struck.getLastDamageSource();
        helper.assertTrue(lost(struck, 5F) && source != null && source.is(DamageTypes.LIGHTNING_BOLT)
                && source.getEntity() == user && struck.getLastHurtByMob() == user, "Stored thunder lost its caster");
        helper.succeed();
    }

    private static Cow listener(GameTestHelper helper, int x) {
        Cow user = cow(helper, x, 6);
        PowerClass.STAND.attachGet(user).setStand(InASilentWayAddon.STAND.get());
        helper.assertTrue(InASilentWayAddon.isUser(user), "Fixture could not grant In a Silent Way");
        return user;
    }

    private static Cow cow(GameTestHelper helper, int x, int z) {
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, x, 2, z);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        cow.setHealth(40);
        return cow;
    }

    private static boolean lost(LivingEntity entity, float damage) {
        return Math.abs(40F - entity.getHealth() - damage) < 0.001F;
    }
}
