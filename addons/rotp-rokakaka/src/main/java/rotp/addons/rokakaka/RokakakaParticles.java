package rotp.addons.rokakaka;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * World-lit pixel particles (textures/particle). The server sends some, the client spawns the rest;
 * RokakakaParticleRender owns their motion.
 */
public final class RokakakaParticles {
    private static final DeferredRegister<ParticleType<?>> TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, RokakakaAddon.MOD_ID);

    public static final Supplier<SimpleParticleType> STONE_FLAKE = type("stone_flake");
    public static final Supplier<SimpleParticleType> STONE_SHARD = type("stone_shard");
    public static final Supplier<SimpleParticleType> CONTACT_EDDY = type("contact_eddy");
    public static final Supplier<SimpleParticleType> PAIRING_EDDY = type("pairing_eddy");
    public static final Supplier<SimpleParticleType> FUSION_BURST = type("fusion_burst");
    public static final Supplier<SimpleParticleType> DISEASE_FLAKE = type("disease_flake");
    public static final Supplier<SimpleParticleType> OLIVE_FLAKE = type("olive_flake");
    public static final Supplier<SimpleParticleType> SAP_DROP = type("sap_drop");
    public static final Supplier<SimpleParticleType> HEAL_MOTE = type("heal_mote");

    private RokakakaParticles() {}

    private static Supplier<SimpleParticleType> type(String name) {
        return TYPES.register(name, () -> new SimpleParticleType(false));
    }

    static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    /**
     * Near-ripe cue for a mutating graft (GAMEPLAY-SUGGESTIONS 1.3): now and then an olive leaf flake and a drop of
     * sap fall from the branch tip. Display only; it reads the synced harvest deadline and ends at maturity.
     */
    static void nearRipe(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!Plants.nearRipe(level, pos)) return;
        var facing = state.getValue(PlantBlock.FACING);
        double x = pos.getX() + 0.5 + facing.getStepX() * 0.2;
        double z = pos.getZ() + 0.5 + facing.getStepZ() * 0.2;
        if (random.nextInt(3) == 0) {
            level.addParticle(OLIVE_FLAKE.get(), x + (random.nextDouble() - 0.5) * 0.4, pos.getY() + 0.75,
                    z + (random.nextDouble() - 0.5) * 0.4, 0, 0, 0);
        }
        if (random.nextInt(5) == 0) {
            level.addParticle(SAP_DROP.get(), x, pos.getY() + 0.3, z, 0, 0, 0);
        }
    }
}
