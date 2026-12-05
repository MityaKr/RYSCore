package works.repka.ryscore.rate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class RateSourceTest {
    private static final ResourceLocation AMP = ResourceLocation.fromNamespaceAndPath("t", "amp");
    private static final ResourceLocation CAPSULE = ResourceLocation.fromNamespaceAndPath("t", "capsule");

    @Test
    void setupDefaultsAndCopy() {
        RateSource.Setup plain = RateSource.Setup.plain();
        assertEquals(1, plain.stage());
        assertTrue(plain.modules().isEmpty());
        RateSource.Setup s = plain.toBuilder().stage(2).module(AMP, 2).boost(CAPSULE, true).build();
        assertEquals(2, s.stage());
        assertEquals(2, s.modules(AMP));
        assertTrue(s.boost(CAPSULE));
        assertEquals(s, s.toBuilder().build());
        assertNotEquals(s, s.toBuilder().module(AMP, 0).build());
        assertEquals(0, s.toBuilder().module(AMP, 0).build().modules(AMP));
        assertFalse(s.toBuilder().boost(CAPSULE, false).build().boost(CAPSULE));
        assertEquals(1, RateSource.Setup.builder().stage(-3).build().stage());
    }

    @Test
    void resultAndFlows() {
        RateSource.Result r = RateSource.Result.builder().rate(4.5).capped(true, 4).energy(600).rotation(256).main(1).build();
        assertEquals(4.5, r.rate());
        assertTrue(r.capped());
        assertEquals(4, r.cap());
        assertEquals(600, r.energy());
        assertEquals(256, r.rotation());
        assertEquals(1, r.main());
        assertTrue(r.ins().isEmpty());
    }

    @Test
    void moduleMaxPerStage() {
        RateSource.Module m = RateSource.Module.builder(AMP).max(1).max(3, 4).build();
        assertEquals(1, m.max(1));
        assertEquals(4, m.max(3));
        assertNull(m.item());
    }

    @Test
    void stageNamesAreRoman() {
        assertEquals("III", RateSource.Stage.builder(3).build().name().getString());
        assertEquals("IX", RateSource.roman(9));
    }

    @Test
    void registryFindsSelfAndAdapters() {
        RateSource self = new RateSource() {
            @Override
            public ResourceLocation rateId() {
                return AMP;
            }

            @Override
            public Result rateAt(Setup setup) {
                return Result.builder().rate(setup.stage()).build();
            }
        };
        assertSame(self, RateSources.of(self));
        assertNull(RateSources.of(null));
        assertNull(RateSources.of("nothing"));
        RateSources.register(o -> { throw new IllegalStateException("broken adapter"); });
        RateSources.register(o -> "wrapped".equals(o) ? self : null);
        assertSame(self, RateSources.of("wrapped"));
        assertEquals(3, self.rateAt(RateSource.Setup.builder().stage(3).build()).rate());
    }
}
