package rotp.addons.oasis.ground;

/** An item entity, for what its picture reads off its age: how far it has turned and how high it floats. */
public interface TurningItem {
    /** Client: one tick more of that for a thing that does not tick by itself. */
    void oasis$turnOn();
}
