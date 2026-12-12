package rotp.addons.spin.power;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import net.minecraft.network.chat.Component;

public record SpinPage(int lesson, int effectiveLesson, int mastery, int effectiveMastery, Optional<Teacher> teacher,
        List<LessonRow> lessons, List<SkillRow> skills) {
    public record Teacher(Component name, double distance) {}

    public record LessonRow(int lesson, int masteryFloor, Practice practice, int progress, int target) {
        public Component title() { return Component.translatable("rotp_spin.lesson." + lesson); }
        public Component hint() { return Component.translatable("rotp_spin.lesson." + lesson + ".hint"); }
    }

    public enum Practice {
        STEEL_BALL_HITS, MUSCLE_HIJACKS, SPINNING_BALL_HITS, GOLDEN_HITS, COMPLETE;

        public Component title() {
            return Component.translatable("rotp_spin.practice." + name().toLowerCase(Locale.ROOT));
        }
    }

    public record SkillRow(SpinSkill skill, SkillStatus status, List<SpinSkill> missingPrerequisites, boolean readyToClaim) {
        public Component statusText() {
            String key = status.translationKey();
            return switch (status) {
                case LESSON_REQUIRED -> Component.translatable(key, skill.lesson());
                case MASTERY_REQUIRED -> Component.translatable(key, skill.mastery());
                case PREREQUISITE_REQUIRED -> Component.translatable(key, missingPrerequisites.getFirst().title());
                default -> Component.translatable(key);
            };
        }
    }

    public enum SkillStatus {
        LEARNED, READY, TEACHER_REQUIRED, LESSON_REQUIRED, MASTERY_REQUIRED, PREREQUISITE_REQUIRED,
        RIGHT_EYE_REQUIRED, UNAVAILABLE, SEALED;

        public String translationKey() {
            return "rotp_spin.skill.status." + name().toLowerCase(Locale.ROOT);
        }
    }
}
