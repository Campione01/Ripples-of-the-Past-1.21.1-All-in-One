package rotp.addons.badcompany.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Owner preferences. A recall clears the selection and the soldiers' wait order. */
public record BadCompanyOrders(int summonMask, boolean explosiveMissiles, int waitMask, int closeMask, int formation) {
    static final int ALL_UNIT_MASK = BadCompanyUnitType.SOLDIER.mask()
            | BadCompanyUnitType.TANK.mask() | BadCompanyUnitType.HELICOPTER.mask();
    // The units fire at monsters by themselves, so missiles spare the blocks until the owner says otherwise (1.16: broke them).
    public static final BadCompanyOrders DEFAULT =
            new BadCompanyOrders(ALL_UNIT_MASK, false, 0, 0, BadCompanyFormation.RANDOM.ordinal());
    private static final Codec<Integer> MASK = Codec.intRange(0, ALL_UNIT_MASK);
    public static final Codec<BadCompanyOrders> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            MASK.optionalFieldOf("summon", DEFAULT.summonMask()).forGetter(BadCompanyOrders::summonMask),
            Codec.BOOL.optionalFieldOf("explosive", DEFAULT.explosiveMissiles()).forGetter(BadCompanyOrders::explosiveMissiles),
            MASK.optionalFieldOf("wait", DEFAULT.waitMask()).forGetter(BadCompanyOrders::waitMask),
            MASK.optionalFieldOf("close", DEFAULT.closeMask()).forGetter(BadCompanyOrders::closeMask),
            Codec.intRange(0, BadCompanyFormation.values().length - 1)
                    .optionalFieldOf("formation", DEFAULT.formation()).forGetter(BadCompanyOrders::formation)
    ).apply(instance, BadCompanyOrders::new));

}
