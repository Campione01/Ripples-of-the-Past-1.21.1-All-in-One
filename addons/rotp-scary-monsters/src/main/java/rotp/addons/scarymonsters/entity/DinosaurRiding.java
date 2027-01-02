package rotp.addons.scarymonsters.entity;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.mixin.RiderJumpAccessor;
import rotp.core.api.creature.CreatureDisguise;

public final class DinosaurRiding {
    private static final Set<SourceClass> SEATED_SOURCES = Set.of(SourceClass.MOUNT, SourceClass.VEHICLE, SourceClass.SEAT);
    private static final double RAIL_SPEED = 0.4D;
    private static final double CLIMB_SPEED = 0.18D;
    private static final double GLIDE_SPEED = -0.065D;
    private static final double DIVE_SPEED = -0.19D;

    // an item whose own Item.interactLivingEntity answers a click on a creature (name tag, saddle, dye, a mod's net...)
    private static final ClassValue<Boolean> ENTITY_USE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("interactLivingEntity", ItemStack.class, Player.class, LivingEntity.class,
                        InteractionHand.class).getDeclaringClass() != Item.class;
            } catch (NoSuchMethodException missing) {
                return false;
            }
        }
    };

    private DinosaurRiding() {}

    /**
     * A19 (as a horse): the plain right-click of the main hand mounts; crouched it is the dinosaur's panel, and an item
     * with a use of its own on the dinosaur keeps the click. Server: mounts. Client: whether the server will, for the owner.
     */
    public static boolean mountOnClick(ScaryDinosaurEntity dinosaur, Player player, InteractionHand hand) {
        if (!isMountClick(player, hand)) return false;
        if (dinosaur.level().isClientSide()) return player.getUUID().equals(dinosaur.getSyncedOwner()) && rideable(dinosaur);
        if (!tryMount(dinosaur, player)) return false;
        dinosaur.getNavigation().stop();
        dinosaur.setTarget(null);
        return true;
    }

    private static boolean isMountClick(LivingEntity player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown() && !keepsTheClick(player.getItemInHand(hand));
    }

    /**
     * Whether a right-click of this user, as they stand now, mounts their own dinosaur or opens its panel (DinosaurPanels):
     * a bare hand always does one of the two. Both sides.
     */
    static boolean answersItsOwner(ScaryDinosaurEntity dinosaur, LivingEntity user) {
        return user.getUUID().equals(dinosaur.getSyncedOwner())
                && (user.getMainHandItem().isEmpty() && !dinosaur.isPlayerControlled()
                        || isMountClick(user, InteractionHand.MAIN_HAND) && rideable(dinosaur));
    }

    /** Whether the held item, not the mount, answers a right-click on the dinosaur: food, a lead, a spawn egg, an item use. */
    public static boolean keepsTheClick(ItemStack item) {
        return !item.isEmpty() && (item.has(DataComponents.FOOD) || item.is(Items.LEAD)
                || item.getItem() instanceof SpawnEggItem || ENTITY_USE.get(item.getItem().getClass()));
    }

    public static boolean tryMount(ScaryDinosaurEntity dinosaur, Player rider) {
        if (!canMount(dinosaur, rider)) return false;
        boolean crouched = rider.isShiftKeyDown();
        rider.setShiftKeyDown(false);
        try {
            return rider.startRiding(dinosaur);
        } finally {
            rider.setShiftKeyDown(crouched);
        }
    }

    public static boolean canMount(ScaryDinosaurEntity dinosaur, Player rider) {
        if (!rideable(dinosaur) || !rider.isAlive() || rider.isSpectator()) return false;
        return rider.getUUID().equals(dinosaur.getOwnerUuid()) || ScaryMonstersConfig.OTHERS_MAY_RIDE.get();
    }

    /** Whether the dinosaur takes riders at all, whoever clicks (its owner opens its panel crouched instead). */
    public static boolean rideable(ScaryDinosaurEntity dinosaur) {
        UUID owner = dinosaur.level().isClientSide() ? dinosaur.getSyncedOwner() : dinosaur.getOwnerUuid();
        if (!dinosaur.isAlive() || dinosaur.isPlayerControlled() || dinosaur.hasPossessedPlayer()
                || CreatureDisguise.isDisguised(dinosaur) || owner == null || seats(dinosaur).isEmpty()) return false;
        var kind = dinosaur.getKind();
        if (kind.id().equals(ScaryMonstersAddon.id("pteranodon")) && dinosaur.getDinosaurType() == ScaryDinosaurType.SMALL) return false;
        return kind.list() == KindList.OBJECT ? dinosaur.hasSeatedSource() : kind.rideable();
    }

    static boolean hasSeat(Set<SourceClass> source) {
        return source.stream().anyMatch(SEATED_SOURCES::contains);
    }

    static List<Vec3> seats(ScaryDinosaurEntity dinosaur) {
        var seats = dinosaur.getKind().profile().seats();
        return seats.size() > 1 && dinosaur.getDinosaurType() != ScaryDinosaurType.MEDIUM ? seats.subList(0, 1) : seats;
    }

    static Vec3 seatPosition(ScaryDinosaurEntity dinosaur, Entity passenger) {
        var seats = seats(dinosaur);
        int index = dinosaur.getPassengers().indexOf(passenger);
        if (index < 0 || index >= seats.size()) return dinosaur.position();
        return dinosaur.position().add(seats.get(index).scale(dinosaur.getSourceScale() * dinosaur.getScale())
                .yRot(-dinosaur.getYRot() * Mth.DEG_TO_RAD));
    }

    static boolean jumping(Player player) {
        return ((RiderJumpAccessor) player).scaryMonsters$isJumping();
    }

    static float speed(ScaryDinosaurEntity dinosaur) {
        double scale = ScaryMonstersConfig.RIDING_SPEED_SCALE.get();
        if (dinosaur.getKind().id().equals(ScaryMonstersAddon.id("stool_dome"))) scale *= 0.6D;
        return (float) (dinosaur.getAttributeValue(Attributes.MOVEMENT_SPEED) * scale);
    }

    static Vec3 input(ScaryDinosaurEntity dinosaur, Player player) {
        if (dinosaur.getKind().body() == Body.AQUATIC && dinosaur.isInWater()) {
            double pitch = player.getXRot() * Mth.DEG_TO_RAD;
            return new Vec3(player.xxa, -Math.sin(pitch) * player.zza, Math.cos(pitch) * player.zza);
        }
        return new Vec3(player.xxa, 0, player.zza);
    }

    static int flightCapacity(ScaryDinosaurEntity dinosaur) {
        if (dinosaur.getKind().id().equals(ScaryMonstersAddon.id("quetzalcoatlus"))) return 600;
        if (dinosaur.getKind().id().equals(ScaryMonstersAddon.id("pteranodon"))
                && dinosaur.getDinosaurType() == ScaryDinosaurType.LARGE) return 400;
        return 0;
    }

    static boolean moveSpecial(ScaryDinosaurEntity dinosaur, Player player, Vec3 input) {
        if (dinosaur.getKind().body() == Body.FLYING) {
            double vertical = player.isShiftKeyDown() ? DIVE_SPEED : GLIDE_SPEED;
            if (!player.isShiftKeyDown() && jumping(player) && dinosaur.spendFlightTick()) vertical = CLIMB_SPEED;
            if (dinosaur.consumesGlideLaunch()) vertical = 0.12D;
            Vec3 movement = (input.lengthSqr() > 1.0D ? input.normalize() : input).scale(dinosaur.getSpeed())
                    .yRot(-dinosaur.getYRot() * Mth.DEG_TO_RAD);
            move(dinosaur, new Vec3(movement.x, vertical, movement.z));
            return true;
        }
        return dinosaur.getKind().id().equals(ScaryMonstersAddon.id("cart_cera")) && moveOnRail(dinosaur, input);
    }

    private static boolean moveOnRail(ScaryDinosaurEntity dinosaur, Vec3 input) {
        BlockPos pos = dinosaur.blockPosition();
        if (dinosaur.level().getBlockState(pos.below()).getBlock() instanceof BaseRailBlock) pos = pos.below();
        var state = dinosaur.level().getBlockState(pos);
        if (!(state.getBlock() instanceof BaseRailBlock rail)) return false;
        RailShape shape = rail.getRailDirection(state, dinosaur.level(), pos, null);
        Vec3i[] ends = switch (shape) {
            case NORTH_SOUTH -> new Vec3i[] {new Vec3i(0, 0, -1), new Vec3i(0, 0, 1)};
            case EAST_WEST -> new Vec3i[] {new Vec3i(-1, 0, 0), new Vec3i(1, 0, 0)};
            case ASCENDING_EAST -> new Vec3i[] {new Vec3i(-1, 0, 0), new Vec3i(1, 2, 0)};
            case ASCENDING_WEST -> new Vec3i[] {new Vec3i(-1, 2, 0), new Vec3i(1, 0, 0)};
            case ASCENDING_NORTH -> new Vec3i[] {new Vec3i(0, 2, -1), new Vec3i(0, 0, 1)};
            case ASCENDING_SOUTH -> new Vec3i[] {new Vec3i(0, 0, -1), new Vec3i(0, 2, 1)};
            case SOUTH_EAST -> new Vec3i[] {new Vec3i(0, 0, 1), new Vec3i(1, 0, 0)};
            case SOUTH_WEST -> new Vec3i[] {new Vec3i(0, 0, 1), new Vec3i(-1, 0, 0)};
            case NORTH_WEST -> new Vec3i[] {new Vec3i(0, 0, -1), new Vec3i(-1, 0, 0)};
            case NORTH_EAST -> new Vec3i[] {new Vec3i(0, 0, -1), new Vec3i(1, 0, 0)};
        };
        Vec3 base = Vec3.atBottomCenterOf(pos).add(0, 0.0625D, 0);
        Vec3 from = base.add(Vec3.atLowerCornerOf(ends[0]).scale(0.5D));
        Vec3 to = base.add(Vec3.atLowerCornerOf(ends[1]).scale(0.5D));
        Vec3 track = to.subtract(from);
        Vec3 horizontal = new Vec3(track.x, 0, track.z);
        Vec3 relative = dinosaur.position().subtract(from);
        double progress = Mth.clamp(relative.dot(horizontal) / horizontal.lengthSqr(), 0.0D, 1.0D);
        Vec3 heading = input.yRot(-dinosaur.getYRot() * Mth.DEG_TO_RAD);
        double distance = Mth.clamp(heading.dot(horizontal.normalize()), -1.0D, 1.0D)
                * RAIL_SPEED * ScaryMonstersConfig.RIDING_SPEED_SCALE.get();
        Vec3 target = from.add(track.scale(progress + distance / horizontal.length()));
        move(dinosaur, target.subtract(dinosaur.position()));
        return true;
    }

    private static void move(ScaryDinosaurEntity dinosaur, Vec3 movement) {
        dinosaur.setDeltaMovement(movement);
        dinosaur.move(MoverType.SELF, movement);
        dinosaur.calculateEntityAnimation(true);
    }
}
