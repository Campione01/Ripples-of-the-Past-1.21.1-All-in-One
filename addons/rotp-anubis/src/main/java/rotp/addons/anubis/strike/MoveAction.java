package rotp.addons.anubis.strike;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier.ActionAnimIdHandsided;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.SpecialEntityActionType;

/**
 * A move with the blade as the core runs it: one timeline on every side for a player, a creature and a Stand, which stands still in
 * stopped time and goes at the pace of its body's time.
 */
public final class MoveAction extends SpecialEntityActionType {
    /**
     * Where the clips are looked for: {@code slash_right1} to {@code slash_right3}, {@code flurry_right}, {@code guard_right},
     * {@code phasing_slash_right}, {@code draw_slash_right}, and the same with {@code _left} for a blade in the left hand. A
     * missing one leaves the body as it is.
     */
    public static final ResourceLocation ANIMATION_SET = AnubisAddon.id("anubis");

    private static final DeferredRegister<SpecialEntityActionType> TYPES =
            DeferredRegister.create(JojoRegistries.NON_POWER_ACTIONS_REG, AnubisAddon.MOD_ID);
    private static final Map<Move, DeferredHolder<SpecialEntityActionType, MoveAction>> OF = new EnumMap<>(Move.class);

    static {
        for (Move move : Move.values()) {
            OF.put(move, TYPES.register(move.id().getPath(), id -> new MoveAction(id, move)));
        }
    }

    private final Move move;
    private final List<ActionAnimIdHandsided> clips;

    private MoveAction(ResourceLocation id, Move move) {
        super(null, id);
        this.move = move;
        animSet = ANIMATION_SET;
        String clip = id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
        clips = IntStream.range(0, move.steps())
                .mapToObj(step -> new ActionAnimIdHandsided(ActionAnimIdentifier.getOrCreate(clip, step, false))).toList();
        anim = clips.getFirst().get(HumanoidArm.RIGHT);
    }

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    static MoveAction of(Move move) {
        return Objects.requireNonNull(OF.get(move)).get();
    }

    @Override
    public RunningMove createActionObj() {
        return new RunningMove(this, move);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return action instanceof RunningMove running ? clips.get(running.step()).get(running.arm()) : anim;
    }

    @Override
    public boolean canContinueAction(EntityActionInstance action) {
        return !(action instanceof RunningMove running) || running.canContinue();
    }

    @Override
    public boolean shouldBufferInput(LivingComponentAction performer) {
        // Nothing of the core presses these; what waits for its turn is ours to know.
        return false;
    }
}
