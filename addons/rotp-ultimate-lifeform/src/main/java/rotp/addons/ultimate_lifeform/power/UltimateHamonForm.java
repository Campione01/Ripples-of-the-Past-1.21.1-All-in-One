package rotp.addons.ultimate_lifeform.power;

import javax.annotation.Nullable;

import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.client.UltimateHamonAuraClient;
import rotp.addons.ultimate_lifeform.effect.UltimateHamonSpreadEffect;
import rotp.core.api.hamon.HamonForm;
import rotp.core.api.hamon.HamonForms;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;
import rotp.core.impl.powers.hamon.entity.HamonTurquoiseBlueOverdriveEntity;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.BigDripleafStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CoralFanBlock;
import net.minecraft.world.level.block.CoralPlantBlock;
import net.minecraft.world.level.block.CoralWallFanBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FrogspawnBlock;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.HangingRootsBlock;
import net.minecraft.world.level.block.SnifferEggBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the Ultimate Lifeform's body makes of the core's Hamon: it is far stronger, breathes by itself and throws
 * rainbow sparks. The other values are those of the Hamon moves this add-on had in 1.16.
 */
public final class UltimateHamonForm implements HamonForm {
    // in place of the 7 of the highest Strength level
    public static final float STRENGTH_FACTOR = 25.0F;
    // what 1.16's infusions dealt to the undead, a fifth of it to the living
    public static final float LEAST_INFUSION_DAMAGE = 50.0F;
    public static final int FULL_BAR_TICKS = 40;
    public static final int INFUSION_SHOCK_TICKS = 60;

    private static final String OVERDRIVE_BARRAGE = "overdrive_barrage";
    private static final String SENDO_WAVE_KICK = "sendo_wave_kick";
    private static final int BARRAGE_HITS_PER_BURN = 5;

    private static final UltimateHamonForm INSTANCE = new UltimateHamonForm();

    private UltimateHamonForm() {}

    public static void register() {
        HamonForms.register(UltimateLifeformAddon.id("ultimate_hamon"), user -> data(user) != null ? INSTANCE : null);
    }

    @Nullable
    private static UltimateLifeformData data(LivingEntity user) {
        return PlayerPower.getPowerData(user, UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElse(null);
    }

    @Nullable
    private static HamonData hamon(LivingEntity user) {
        return PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElse(null);
    }

    /** How full the user's Hamon bar is, 0 to 1; 0 for a user without Hamon. Both sides. */
    public static float energyShare(LivingEntity user) {
        HamonData hamon = hamon(user);
        return hamon != null && hamon.getMaxEnergy() > 0.0F
                ? Mth.clamp(hamon.getEnergy() / hamon.getMaxEnergy(), 0.0F, 1.0F) : 0.0F;
    }

    /** Whether the user's Hamon bar holds this much energy. Both sides. */
    public static boolean hasEnergy(LivingEntity user, float amount) {
        HamonData hamon = hamon(user);
        return amount <= 0.0F || hamon != null && hamon.getEnergy() >= amount;
    }

    /** Server: takes this much energy from the user's Hamon bar, or nothing and answers false when it holds less. */
    public static boolean spend(LivingEntity user, float amount) {
        if (!hasEnergy(user, amount)) {
            return false;
        }
        HamonData hamon = hamon(user);
        if (amount > 0.0F && hamon != null) {
            hamon.consumeEnergy(amount, user);
            hamon.syncOnUpdate(user);
        }
        return true;
    }

    /** Server: empties the user's Hamon bar. */
    public static void spendAll(LivingEntity user) {
        HamonData hamon = hamon(user);
        if (hamon != null) {
            spend(user, hamon.getEnergy());
        }
    }

    /** Both sides: a move of this power that draws on Hamon goes off, so the rainbow shows as after a technique. */
    public static void showAura(LivingEntity user) {
        HamonData hamon = hamon(user);
        if (hamon != null) {
            hamon.showFormAuraAfterTechnique();
        }
    }

    @Override
    public float strengthFactor(float levelFactor) {
        return STRENGTH_FACTOR;
    }

    @Override
    public int selfBreathingTicks() {
        return FULL_BAR_TICKS;
    }

    @Override
    public boolean liftsTechniqueLimit() {
        return true;
    }

    @Override
    public boolean keepsHamonOnDeath(LivingEntity user) {
        return UltimateLifeformAddon.ULTIMATE_LIFEFORM.get().keepOnDeath(PlayerPower.get(user));
    }

    @Override
    public boolean hasOwnAura() {
        return true;
    }

    @Override
    public void tickAura(LivingEntity user, float energyShare) {
        UltimateHamonAuraClient.tick(user, energyShare);
    }

    @Override
    public ParticleOptions spark() {
        return UltimateLifeformAddon.RAINBOW_SPARK.get();
    }

    /** Every hit leaves the burn of 1.16's stackUltimateHamonBurn, a wave or a kick at level II; the barrage each fifth. */
    @Override
    public void afterHit(LivingEntity user, LivingEntity target, @Nullable Entity direct) {
        if (!target.isAlive()) {
            return;
        }
        String technique = direct == user ? techniqueOf(user) : null;
        if (OVERDRIVE_BARRAGE.equals(technique)) {
            UltimateLifeformData data = data(user);
            if (data == null || data.countHamonBarrageHit() < BARRAGE_HITS_PER_BURN) {
                return;
            }
            data.resetHamonBarrageHits();
        }
        boolean wave = direct instanceof HamonSendoOverdriveEntity
                || direct instanceof HamonTurquoiseBlueOverdriveEntity
                || SENDO_WAVE_KICK.equals(technique);
        UltimateHamonSpreadEffect.stackUltimateHamonBurn(target, wave ? 1 : 0);
    }

    @Nullable
    private static String techniqueOf(LivingEntity user) {
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(user);
        return action != null && action.ability instanceof Ability ability ? ability.name() : null;
    }

    @Override
    public boolean skipsHolding() {
        return true;
    }

    @Override
    public float sendoRadius(float ordinary) {
        return 9.0F;
    }

    @Override
    public int sendoWaves(int ordinary) {
        return 8;
    }

    @Override
    public float turquoiseRadius(float ordinary) {
        return 6.0F;
    }

    @Override
    public int turquoiseTicks(int ordinary) {
        return 190;
    }

    @Override
    public double kickLeapSpeedShare(double ordinary) {
        return 10.0D;
    }

    @Override
    public double kickLeapRiseShare(double ordinary) {
        return 0.75D;
    }

    @Override
    public int kickLandingWaves() {
        return 4;
    }

    @Override
    public float kickLandingRadius() {
        return 4.0F;
    }

    @Override
    public int shockTicks(int ordinary) {
        return 28_000;
    }

    @Override
    public int shockAmplifier(int ordinary) {
        return 4;
    }

    @Override
    public int hypnosisTicks(int ordinary) {
        return 64_000;
    }

    @Override
    public float infusionDamage(float ordinary) {
        return Math.max(ordinary, LEAST_INFUSION_DAMAGE);
    }

    @Override
    public int infusionTicks(int ordinary) {
        return 802_183;
    }

    @Override
    public int infusionShockTicks(int ordinary) {
        return INFUSION_SHOCK_TICKS;
    }

    @Override
    public boolean shotChargeWearsOff() {
        return false;
    }

    /*
     * 1.16 UltimateLifeformOrganismInfusion.isBlockLiving (:215-226), the
     * add-on's own rule, beside the core's (logs, coral blocks): Material
     * REPLACEABLE_PLANT unless "dead" is in the name; PLANT, WATER_PLANT,
     * REPLACEABLE_FIREPROOF_PLANT, REPLACEABLE_WATER_PLANT, GRASS,
     * BAMBOO_SAPLING, BAMBOO, LEAVES, CACTUS, CORAL, VEGETABLE and EGG; a
     * SnowyDirtBlock; "mossy" in the name.
     * GRASS was the grass block, mycelium, hay, dried kelp, the two wart
     * blocks, shroomlight and the target block; VEGETABLE the pumpkins and the
     * melon; EGG the turtle and dragon eggs.
     * Blocks added after 1.16 count by their kind, as the sniffer egg: the
     * plants (big dripleaf and its stem, spore blossom, hanging roots, moss
     * carpet: PLANT / REPLACEABLE_PLANT in 1.17-1.19; glow lichen and the moss
     * block: plants on their own 1.17 materials); the newer bushes, saplings,
     * crops, vines and leaves already fall under the plant classes and the
     * leaves tag. Roots of wood, mud, rooted dirt, sculk, froglights,
     * amethyst and the bamboo block are not living.
     */
    @Override
    public boolean infuses(BlockState state) {
        Block block = state.getBlock();
        String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (block instanceof BushBlock
                || block instanceof VineBlock
                || block instanceof GrowingPlantBlock
                || block instanceof SugarCaneBlock
                || block instanceof CocoaBlock
                || block instanceof ChorusPlantBlock
                || block instanceof ChorusFlowerBlock
                || block instanceof CoralPlantBlock
                || block instanceof CoralFanBlock
                || block instanceof CoralWallFanBlock) {
            return !name.contains("dead");
        }
        return state.is(BlockTags.LEAVES)
                || block instanceof CactusBlock
                || block instanceof BambooStalkBlock
                || block instanceof BambooSaplingBlock
                || state.is(Blocks.PUMPKIN)
                || state.is(Blocks.CARVED_PUMPKIN)
                || state.is(Blocks.JACK_O_LANTERN)
                || state.is(Blocks.MELON)
                || isEggBlock(block)
                || state.is(Blocks.HAY_BLOCK)
                || state.is(Blocks.DRIED_KELP_BLOCK)
                || state.is(Blocks.NETHER_WART_BLOCK)
                || state.is(Blocks.WARPED_WART_BLOCK)
                || state.is(Blocks.SHROOMLIGHT)
                || state.is(Blocks.TARGET)
                || block instanceof SnowyDirtBlock
                || name.contains("mossy")
                || block instanceof BigDripleafBlock
                || block instanceof BigDripleafStemBlock
                || block instanceof SporeBlossomBlock
                || block instanceof HangingRootsBlock
                || block instanceof GlowLichenBlock
                || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.MOSS_BLOCK);
    }

    // 1.16 Material.EGG: the turtle egg and the dragon egg; the sniffer egg
    // (1.20, after materials were gone) and frogspawn (1.19, its own
    // material) are egg blocks of the same kind
    private static boolean isEggBlock(Block block) {
        return block instanceof TurtleEggBlock
                || block instanceof DragonEggBlock
                || block instanceof SnifferEggBlock
                || block instanceof FrogspawnBlock;
    }
}
