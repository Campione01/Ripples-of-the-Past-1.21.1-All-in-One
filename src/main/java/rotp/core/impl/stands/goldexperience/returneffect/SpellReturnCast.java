package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnEffect.Cast;
import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnEffect.CastProgress;

final class SpellReturnCast implements Cast {
    private final Caster caster;
    private final boolean continuous;
    private CastProgress progress = CastProgress.RUNNING;
    private boolean consumed;

    private SpellReturnCast(Caster caster, boolean continuous) {
        this.caster = caster;
        this.continuous = continuous;
    }

    @Nullable
    static SpellReturnCast start(Caster caster, boolean continuous) {
        SpellReturnCast cast = new SpellReturnCast(caster, continuous);
        try {
            return caster.withAim(caster::start) ? cast : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            SpellReturn.warnOnce(failure);
            cast.finish(true);
            return null;
        }
    }

    @Override
    public CastProgress tick() {
        if (progress == CastProgress.RUNNING) {
            try {
                if (!caster.withAim(this::advance)) {
                    finish(true);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                SpellReturn.warnOnce(failure);
                finish(true);
            }
        }
        return progress;
    }

    private boolean advance() throws ReflectiveOperationException {
        int remaining = caster.advance();
        if (remaining <= 0) {
            if (!continuous) {
                emit();
            }
            finish(false);
        } else if (continuous && remaining % 10 == 9) {
            emit();
        }
        return true;
    }

    private void emit() throws ReflectiveOperationException {
        // A spell callback can apply its effect before throwing.
        consumed = true;
        caster.emit();
    }

    private void finish(boolean cancelled) {
        if (progress != CastProgress.RUNNING) {
            return;
        }
        progress = !cancelled && consumed ? CastProgress.USED : CastProgress.FAILED;
        try {
            caster.finish(cancelled);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            SpellReturn.warnOnce(failure);
        }
    }

    @Override
    public void cancel() {
        finish(true);
    }

    @Override
    public boolean consumed() {
        return consumed;
    }

    interface Caster {
        boolean withAim(Step step) throws ReflectiveOperationException;
        boolean start() throws ReflectiveOperationException;
        int advance() throws ReflectiveOperationException;
        void emit() throws ReflectiveOperationException;
        void finish(boolean cancelled) throws ReflectiveOperationException;
    }

    @FunctionalInterface
    interface Step {
        boolean run() throws ReflectiveOperationException;
    }
}