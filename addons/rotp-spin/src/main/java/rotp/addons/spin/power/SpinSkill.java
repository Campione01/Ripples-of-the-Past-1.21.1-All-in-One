package rotp.addons.spin.power;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

public enum SpinSkill {
    CHARGE_SPIN(1, 0, Source.LESSON, false, "action.rotp_spin.spin_ball_charge"),
    SPIN_BALL_THROW(1, 0, Source.LESSON, false, "action.rotp_spin.spin_ball_throw"),
    SPIN_BALL_STRIKE(1, 0, Source.LESSON, false, "action.rotp_spin.spin_ball_strike"),
    SPIN_LEAP(1, 0, Source.LESSON, false, "rotp_spin.configuration.spin_leap"),
    BODY_SPIN_CHARGE(1, 0, Source.LESSON, false),
    SPIN_BODY_BRACE(1, 0, Source.LESSON, false, "action.rotp_spin.spin_body_brace"),
    SPIN_PUSH(1, 40, Source.TEACHER, false, BODY_SPIN_CHARGE),
    TIGHTEN_SKIN(1, 60, Source.TEACHER, false, BODY_SPIN_CHARGE),
    SPIN_MUSCLE_HIJACK(2, 100, Source.LESSON, false, "action.rotp_spin.spin_muscle_hijack"),
    SPIN_HEALING(2, 100, Source.LESSON, false, "action.rotp_spin.spin_healing"),
    BLEEDING_REMOVAL(2, 120, Source.TEACHER, true, TIGHTEN_SKIN),
    THROW_DISARMING_BALL(2, 140, Source.TEACHER, false, SPIN_BALL_THROW),
    SPIN_ROTATE_ENEMY(2, 180, Source.TEACHER, true, SPIN_PUSH),
    UNEXPECTED_USAGES(2, 200, Source.TEACHER, true, TIGHTEN_SKIN),
    SPIN_BALL_STEER(3, 250, Source.LESSON, false, "action.rotp_spin.spin_ball_steer"),
    SPIN_ITEM_THROW(3, 250, Source.LESSON, false, "action.rotp_spin.spin_item_throw"),
    SPIN_BLOCK_THROW(3, 250, Source.LESSON, false, "action.rotp_spin.spin_block_throw"),
    THROW_REDIRECTING_BALL(3, 280, Source.TEACHER, false, THROW_DISARMING_BALL),
    MOUNT_DASH(3, 320, Source.TEACHER, false, SPIN_PUSH),
    BALL_CREATION(3, 360, Source.TEACHER, false, SPIN_BALL_THROW),
    GOLDEN_RECTANGLE(4, 450, Source.LESSON, false, "action.rotp_spin.spin_golden_frame"),
    VIBRATION_SENSE(4, 550, Source.TEACHER, false, SPIN_HEALING),
    OPTICAL_ILLUSIONS(4, 600, Source.TEACHER, false, GOLDEN_RECTANGLE),
    SUPER_SPIN(5, 750, Source.LESSON, true),
    DETOUR_KICK(5, 750, Source.LESSON, false),
    BALL_BREAKER(5, 750, Source.LESSON, true, "stand.rotp_spin.ball_breaker"),
    TUSK_INFINITE_ROTATION(5, 750, Source.LESSON, true),
    THROW_SCANNING_BALL(0, 0, Source.RIGHT_EYE, false);

    public enum Source { LESSON, TEACHER, RIGHT_EYE }

    private static final List<SpinSkill> ORDERED = List.of(values());

    private final String id = name().toLowerCase(Locale.ROOT);
    private final int lesson;
    private final int mastery;
    private final Source source;
    private final boolean passive;
    private final String nameKey;
    private final List<SpinSkill> prerequisites;

    SpinSkill(int lesson, int mastery, Source source, boolean passive, SpinSkill... prerequisites) {
        this(lesson, mastery, source, passive, null, prerequisites);
    }

    SpinSkill(int lesson, int mastery, Source source, boolean passive, String nameKey, SpinSkill... prerequisites) {
        this.lesson = lesson;
        this.mastery = mastery;
        this.source = source;
        this.passive = passive;
        this.nameKey = nameKey == null ? "rotp_spin.skill." + id : nameKey;
        this.prerequisites = List.of(prerequisites);
    }

    public static List<SpinSkill> ordered() { return ORDERED; }
    public String id() { return id; }
    public int lesson() { return lesson; }
    public int mastery() { return mastery; }
    public Source source() { return source; }
    public boolean passive() { return passive; }
    public List<SpinSkill> prerequisites() { return prerequisites; }
    public Component title() { return Component.translatable(nameKey); }
    public Component hint() { return Component.translatable("rotp_spin.skill." + id + ".hint"); }

    @Nullable
    public static SpinSkill byId(String id) {
        if (id == null) return null;
        switch (id) {
            case "spin_ball_charge": return CHARGE_SPIN;
            case "spin_golden_frame": return GOLDEN_RECTANGLE;
            case "spin_block_hand_throw": return SPIN_BLOCK_THROW;
            case "ball_barrage", "drop_shard_shooting_ball": return BALL_CREATION;
        }
        for (SpinSkill skill : ORDERED) {
            if (skill.id.equals(id)) return skill;
        }
        return null;
    }

    long flag() {
        return 1L << ordinal();
    }
}
