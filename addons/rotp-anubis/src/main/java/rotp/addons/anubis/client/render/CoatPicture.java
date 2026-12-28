package rotp.addons.anubis.client.render;

import net.minecraft.resources.ResourceLocation;

/** The pictures of the powers' own effects that lie on a blade; a resource pack that changes one changes it here as well. */
enum CoatPicture {
    /** What Hermit Purple's vines are covered with. */
    VINE(Kept.FILE, How.SOLID, "rotp_zhp", "textures/entity/projectiles/hp_vine.png"),
    HAMON_SPARK(Kept.PARTICLES, How.SOLID, "jojo_ripples", "hamon/orange/hamon_spark"),
    /** Three of those of the core's aura of Hamon. */
    HAMON_AURA_1(Kept.PARTICLES, How.GLOW, "jojo_ripples", "hamon/orange/hamon_charge_1"),
    HAMON_AURA_2(Kept.PARTICLES, How.GLOW, "jojo_ripples", "hamon/orange/hamon_charge_2"),
    HAMON_AURA_3(Kept.PARTICLES, How.GLOW, "jojo_ripples", "hamon/orange/hamon_charge_3"),
    /** The ice of White Album's shield, see-through as there. */
    ICE(Kept.FILE, How.VEIL, "rotp_zwa", "textures/entity/stand/ice_shield.png"),
    /** Magician's Red's fire, that of its body and of Silver Chariot's burning rapier. */
    FIRE_0(Kept.BLOCKS, How.SOLID, "jojo_ripples", "block/mr_fire_0"),
    FIRE_1(Kept.BLOCKS, How.SOLID, "jojo_ripples", "block/mr_fire_1"),
    /** Red Hot Chili Pepper's sparks are the game's own, in red: the older, the smaller. */
    SPARK_YOUNG(Kept.PARTICLES, How.SOLID, "minecraft", "generic_4"),
    SPARK(Kept.PARTICLES, How.SOLID, "minecraft", "generic_2"),
    SPARK_OLD(Kept.PARTICLES, How.SOLID, "minecraft", "generic_0"),
    /** Tomb of the Boom's iron, copies of its own pictures: Metallica holds iron as well where that module is not installed. */
    IRON_SPIKE(Kept.FILE, How.SOLID, "rotp_anubis", "textures/coat/spike.png"),
    IRON_SAND_1(Kept.FILE, How.SOLID, "rotp_anubis", "textures/coat/iron_sand_1.png"),
    IRON_SAND_2(Kept.FILE, How.SOLID, "rotp_anubis", "textures/coat/iron_sand_2.png"),
    IRON_SAND_3(Kept.FILE, How.SOLID, "rotp_anubis", "textures/coat/iron_sand_3.png"),
    IRON_SAND_4(Kept.FILE, How.SOLID, "rotp_anubis", "textures/coat/iron_sand_4.png"),
    /** What runs over everything that Scary Monsters has made a dinosaur. */
    DINOSAUR_GLINT(Kept.FILE, How.GLINT, "scary_monsters", "textures/misc/dinosaur_glint_item.png");

    /** Where the picture is: in one of the game's two large ones, or a file of its own. */
    enum Kept { PARTICLES, BLOCKS, FILE }

    enum How {
        SOLID,
        /** See-through as far as the picture is. */
        VEIL,
        /** Light that is added to what is behind it. */
        GLOW,
        /** As the game's own glint: it moves over the very face it is given, on whatever texel is there already. */
        GLINT
    }

    final Kept kept;
    final How how;
    /** Of the sprite, or of the file with its folder and ending. */
    final ResourceLocation id;

    CoatPicture(Kept kept, How how, String mod, String path) {
        this.kept = kept;
        this.how = how;
        id = ResourceLocation.fromNamespaceAndPath(mod, path);
    }
}
