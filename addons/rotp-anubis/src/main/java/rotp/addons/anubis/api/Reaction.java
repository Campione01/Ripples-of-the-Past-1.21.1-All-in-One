package rotp.addons.anubis.api;

/**
 * How the sword answered an attack.
 *
 * @param damageLeft health points still to be taken; 0 for a parry and a dodge
 */
public record Reaction(Answer answer, float damageLeft) {
    public enum Answer {
        /** No attack one can learn, or one it does not know well enough yet: it lands as it came. */
        NONE,
        WEAKENED,
        PARRIED,
        DODGED
    }

    public static Reaction none(float amount) {
        return new Reaction(Answer.NONE, amount);
    }
}
