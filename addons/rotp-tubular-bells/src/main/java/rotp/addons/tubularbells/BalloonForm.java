package rotp.addons.tubularbells;

public enum BalloonForm {
    DOG, SWAN, SPIKE, PLATE, CUSHION;

    boolean trap() {
        return this == SPIKE || this == PLATE;
    }
}
