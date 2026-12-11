package rotp.addons.twoh.client.morph;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import rotp.addons.twoh.overwrite.conversion.species.SpeciesEntry;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The movement traits on the local player's own client. A player moves on his client and the server takes the
 * result, so the server's checks (MorphTraits: wall climbing, standing on lava, walking on powder snow, cobwebs and
 * the blocks a species ignores, sinking in water, the slow fall) do nothing for his movement unless the client makes
 * the same ones. These are the server's rules on the synced traits, number for number; the mixins ask them only for
 * the local player.
 */
@OnlyIn(Dist.CLIENT)
public final class MorphClientMovement {
    /** A sinking species is pulled down this much a tick in water (MorphTraits.tick). */
    static final double SINK = -0.04;
    /** A slow-falling or gliding species falls no faster than this a tick (MorphTraits.tick). */
    static final double FALL_CAP = -0.12;

    private MorphClientMovement() {}

    public static boolean canClimb(LocalPlayer player) {
        return climbs(MorphClientState.trait(player, "climb_walls").orElse(null), player.horizontalCollision,
                player.isSpectator(), () -> BlockPos.betweenClosedStream(player.getBoundingBox().inflate(0.08, 0, 0.08))
                        .map(player.level()::getBlockState));
    }

    /** MorphTraits.canClimb: against a wall, not a spectator, and none of the species' invalid blocks around him. */
    static boolean climbs(@Nullable SpeciesEntry climb, boolean horizontalCollision, boolean spectator,
                          Supplier<Stream<BlockState>> around) {
        if (!horizontalCollision || spectator || climb == null) {
            return false;
        }
        List<String> blocked = climb.selectors("invalid_blocks");
        return blocked.isEmpty() || around.get().noneMatch(state -> matchesBlock(blocked, state));
    }

    public static boolean standsOn(Entity entity, FluidState fluid) {
        return fluid.is(FluidTags.LAVA) && MorphClientState.has(entity, "lava_walk");
    }

    public static boolean walksOnPowderSnow(Entity entity) {
        return MorphClientState.has(entity, "powder_snow_walk");
    }

    public static boolean ignoresBlock(Entity entity, BlockState state) {
        MorphClientState.Form form = MorphClientState.form(entity);
        return form != null && ignores(form.traits(), state);
    }

    /** MorphTraits.ignoresBlock: a cobweb for cobweb_free, the listed blocks for immune_to. */
    static boolean ignores(Map<String, SpeciesEntry> traits, BlockState state) {
        if (state.is(Blocks.COBWEB) && traits.containsKey("cobweb_free")) {
            return true;
        }
        SpeciesEntry immune = traits.get("immune_to");
        return immune != null && matchesBlock(immune.selectors("blocks"), state);
    }

    /** MorphTraits.matchesBlock: a block id or a #tag. */
    static boolean matchesBlock(List<String> selectors, BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return selectors.stream().anyMatch(value -> value.startsWith("#")
                ? state.is(TagKey.create(Registries.BLOCK, ResourceLocation.parse(value.substring(1))))
                : id.equals(value));
    }

    /** After the local player's tick, as MorphTraits.tick after the server's: sinking, then the fall cap. */
    public static void tick(LocalPlayer player) {
        MorphClientState.Form form = MorphClientState.form(player);
        if (form == null) {
            return;
        }
        Map<String, SpeciesEntry> traits = form.traits();
        boolean sinks = traits.containsKey("sinks") && player.isInWater();
        if (sinks) {
            player.setSwimming(false);
        }
        Vec3 motion = player.getDeltaMovement();
        double rate = TimeFlowPlayerActions.motionRate(player);
        Vec3 next = motion(traits, motion, player.isInWater(), rate);
        if (!next.equals(motion)) {
            player.setDeltaMovement(next);
        }
        if (caps(traits) && motion.y + (sinks ? SINK * rate : 0.0) < FALL_CAP * rate) {
            player.resetFallDistance();
        }
    }

    /**
     * The motion after one tick of the traits: SINK added in water, then no faster fall than FALL_CAP; both scaled by
     * the time-flow field's motion rate, as the field scales a player's gravity (M6: a x4 field left a chicken form
     * falling at its own pace).
     */
    static Vec3 motion(Map<String, SpeciesEntry> traits, Vec3 motion, boolean inWater, double rate) {
        if (traits.containsKey("sinks") && inWater) {
            motion = motion.add(0.0, SINK * rate, 0.0);
        }
        if (caps(traits) && motion.y < FALL_CAP * rate) {
            motion = new Vec3(motion.x, FALL_CAP * rate, motion.z);
        }
        return motion;
    }

    /** slow_fall, or flight in its glide_flap mode. */
    static boolean caps(Map<String, SpeciesEntry> traits) {
        SpeciesEntry flight = traits.get("flight");
        return traits.containsKey("slow_fall") || flight != null && flight.text("mode", "free").equals("glide_flap");
    }
}
