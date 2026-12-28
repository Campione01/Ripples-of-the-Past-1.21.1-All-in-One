package rotp.addons.spin.cholla;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.BlockPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaNeedleConfig;

public final class ChollaBlockEntity extends BlockEntity implements VibrationSystem, VibrationSystem.User,
        GameEventListener.Provider<VibrationSystem.Listener> {
    private static final DustParticleOptions SAND = new DustParticleOptions(new Vector3f(0.69F, 0.53F, 0.31F), 1);
    private static final DustParticleOptions SPIN = new DustParticleOptions(new Vector3f(0.34F, 0.54F, 0.23F), 1);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(0.76F, 0.56F, 0.25F), 1);
    private static final DustParticleOptions YELLOW = new DustParticleOptions(new Vector3f(1.0F, 0.86F, 0.21F), 1);
    private static final DustParticleOptions ORANGE = new DustParticleOptions(new Vector3f(1.0F, 0.42F, 0.06F), 1);
    final Vec3 center;
    private final PositionSource positionSource;
    private final VibrationSystem.Data vibrations = new VibrationSystem.Data();
    private final VibrationSystem.Listener listener = new VibrationSystem.Listener(this) {
        @Override
        public int getListenerRadius() {
            // The registry rounds to block centers. Include diagonal cells that overlap the exact sphere.
            int range = super.getListenerRadius();
            return range == 0 ? 0 : range + 1;
        }

        @Override
        public boolean handleGameEvent(ServerLevel server, Holder<GameEvent> event, GameEvent.Context context, Vec3 pos) {
            int range = super.getListenerRadius();
            if (range == 0 || pos.distanceToSqr(center) > range * range
                    || !super.handleGameEvent(server, event, context, pos)) return false;
            // Use vanilla filtering and occlusion, then let offer() arbitrate immediately during the existing tell.
            vibrations.getSelectionStrategy().startOver();
            onReceiveVibration(server, BlockPos.containing(pos), event, context.sourceEntity(), null,
                    (float) pos.distanceTo(center));
            return true;
        }
    };
    private int stock;
    private int growth;
    private int cooldown;
    private int windup;
    private ChollaVolley pending;
    private boolean struck;

    public ChollaBlockEntity(BlockPos pos, BlockState state) {
        super(ChollaContent.PLANT.get(), pos, state);
        center = Vec3.atCenterOf(pos);
        positionSource = new BlockPositionSource(pos);
        stock = ChollaConfig.MAX_NEEDLES.get();
    }

    @Override
    public VibrationSystem.Listener getListener() {
        return listener;
    }

    @Override
    public VibrationSystem.Data getVibrationData() {
        return vibrations;
    }

    @Override
    public VibrationSystem.User getVibrationUser() {
        return this;
    }

    @Override
    public PositionSource getPositionSource() {
        return positionSource;
    }

    @Override
    public int getListenerRadius() {
        return ChollaConfig.VIBRATION.get() ? ChollaConfig.VIBRATION_RANGE.get() : 0;
    }

    @Override
    public boolean canReceiveVibration(ServerLevel server, BlockPos pos, Holder<GameEvent> event, GameEvent.Context context) {
        return !(context.sourceEntity() instanceof ChollaNeedleEntity)
                && !(event.is(GameEvent.SHEAR) && pos.equals(worldPosition))
                && listening(server);
    }

    @Override
    public void onReceiveVibration(ServerLevel server, BlockPos pos, Holder<GameEvent> event, Entity source,
            Entity projectileOwner, float distance) {
        LivingEntity target = source instanceof LivingEntity living && ChollaVolley.valid(living)
                ? living : ChollaAirflow.startledTarget(server, center);
        offer(ChollaVolley.at(2, target));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) ChollaField.get(server).add(this);
    }

    @Override
    public void onChunkUnloaded() {
        if (level instanceof ServerLevel server) ChollaField.get(server).remove(this);
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel server) ChollaField.get(server).remove(this);
        super.setRemoved();
    }

    public int needles() {
        return Math.min(stock, ChollaConfig.MAX_NEEDLES.get());
    }

    public static int barbs(int count) {
        return Mth.clamp(Mth.ceil(count * 3.0 / ChollaConfig.MAX_NEEDLES.get()), 0, 3);
    }

    public int replenish(int amount) {
        int added = Math.min(Math.max(0, amount), ChollaConfig.MAX_NEEDLES.get() - needles());
        stock = needles() + added;
        if (stock == ChollaConfig.MAX_NEEDLES.get()) growth = 0;
        if (added > 0) updateStage();
        return added;
    }

    public int spend(int amount) {
        int spent = Math.min(needles(), Math.max(0, amount));
        stock = needles() - spent;
        if (spent > 0) updateStage();
        return spent;
    }

    private void updateStage() {
        if (isRemoved()) return;
        setChanged();
        BlockState state = getBlockState();
        int stage = barbs(needles());
        if (level instanceof ServerLevel server && state.getValue(ChollaBlock.BARBS) != stage) {
            server.setBlock(worldPosition, state.setValue(ChollaBlock.BARBS, stage), Block.UPDATE_CLIENTS);
        }
    }

    boolean armed() {
        return cooldown == 0 && needles() > 0 && ChollaNeedleConfig.ENABLED.get();
    }

    boolean listening(ServerLevel server) {
        return armed() && ChollaField.active(server) && ChollaField.awake(server, center);
    }

    public void directHit(ServerLevel server, Entity attacker) {
        if (ChollaConfig.DIRECT_HIT.get() && listening(server) && attacker.isAlive() && !attacker.isSpectator()) {
            strike(ChollaVolley.at(4, attacker));
        }
    }

    boolean strike(ChollaVolley signal) {
        offer(signal);
        if (pending == signal) struck = true;
        return pending == signal;
    }

    public boolean finishingStrike() {
        return struck && pending != null;
    }

    public void offer(ChollaVolley signal) {
        if (!armed() || signal.count() <= 0) return;
        if (pending == null) windup = ChollaConfig.TELL.get();
        else if (signal.priority() <= pending.priority()) return;
        pending = signal;
        struck = false;
    }

    public void advance(ServerLevel server) {
        if (isRemoved()) {
            advanceVolley(server);
            return;
        }
        if (stock != needles() || barbs(needles()) != getBlockState().getValue(ChollaBlock.BARBS)) {
            stock = needles();
            updateStage();
        }
        if (cooldown > 0) cooldown--;
        int interval = ChollaConfig.REGROW_TICKS.get();
        if (stock < ChollaConfig.MAX_NEEDLES.get() && interval > 0 && ++growth >= interval) {
            growth = 0;
            replenish(ChollaConfig.REGROW_COUNT.get());
        }
        advanceVolley(server);
    }

    private void advanceVolley(ServerLevel server) {
        if (pending == null) return;
        if (!armed()) {
            pending = null;
            return;
        }
        if (windup > 0) {
            if (ChollaConfig.DUST.get()) swirl(server);
            windup--;
            return;
        }
        ChollaVolley shot = pending;
        pending = null;
        int count = spend(shot.count());
        cooldown = ChollaConfig.COOLDOWN.get();
        shot.fire(server, center, count);
    }

    private void swirl(ServerLevel server) {
        var dust = pending.golden() || pending.superSpin() ? GOLD : pending.owner() != null ? SPIN : SAND;
        double turn = Math.PI * 2 * windup / Math.max(1, ChollaConfig.TELL.get());
        for (int i = 0; i < 4; i++) {
            double angle = turn + i * Math.PI / 2;
            var spark = pending.hamon() ? ((windup + i) % 2 == 0 ? YELLOW : ORANGE) : dust;
            server.sendParticles(spark, center.x + Math.cos(angle) * 0.56, center.y + i * 0.11,
                    center.z + Math.sin(angle) * 0.56, 1, 0, 0, 0, 0);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Needles", needles());
        tag.putInt("Growth", growth);
        tag.putInt("Cooldown", cooldown);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Needles")) stock = Mth.clamp(tag.getInt("Needles"), 0, ChollaConfig.MAX_NEEDLES.get());
        growth = tag.getInt("Growth");
        cooldown = tag.getInt("Cooldown");
    }
}
