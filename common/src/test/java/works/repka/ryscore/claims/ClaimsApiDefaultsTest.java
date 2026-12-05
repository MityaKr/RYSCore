package works.repka.ryscore.claims;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** 1.24: без RYSClaims земля из кода не занимается, константа земли сервера совпадает с RYSClaims. */
class ClaimsApiDefaultsTest {
    @Test
    void serverLandIsTheRysClaimsOne() {
        assertEquals(UUID.nameUUIDFromBytes("rysclaims:server-land".getBytes(StandardCharsets.UTF_8)), ClaimsApi.SERVER_LAND);
    }

    @Test
    void withoutRysClaimsNothingHappens() {
        LongSet one = LongSet.of(0L);
        assertEquals(0, ClaimsApi.get().claim(ClaimsApi.SERVER_LAND, Level.OVERWORLD, one));
        assertEquals(0, ClaimsApi.get().forceLoad(ClaimsApi.SERVER_LAND, Level.OVERWORLD, one, true));
        assertEquals(0, ClaimsApi.get().release(ClaimsApi.SERVER_LAND, Level.OVERWORLD, one));
    }
}
