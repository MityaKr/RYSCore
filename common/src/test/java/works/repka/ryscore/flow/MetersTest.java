package works.repka.ryscore.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** 1.26: строитель счётчика, отбор закреплённого, ответы источников и пакеты туда и обратно. */
class MetersTest {
    private static final ResourceLocation SRC = ResourceLocation.fromNamespaceAndPath("t", "machine");
    private static final ResourceLocation BROKEN = ResourceLocation.fromNamespaceAndPath("t", "broken");
    private static final ResourceLocation ABSENT = ResourceLocation.fromNamespaceAndPath("t", "absent");

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Meter sample(String key) {
        CompoundTag args = new CompoundTag();
        args.putInt("n", 7);
        return Meter.builder(SRC, key).title(Component.literal("Глубинный бур")).icon(new ItemStack(Items.FURNACE, 5))
            .value(1800).norm(3000).unit(Component.literal("мБ"))
            .state(Meter.State.LOW, Component.literal("проседает: запас кончится через 2 мин"))
            .note(Component.literal("веха 2 из 4"))
            .place(GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 64, -3)))
            .action(Meters.SHOW_PLACE, args).build();
    }

    @Test
    void builderDefaultsAndFraction() {
        Meter plain = Meter.builder(SRC, "k").build();
        assertEquals(Meter.State.OK, plain.state());
        assertTrue(plain.icon().isEmpty());
        assertNull(plain.place());
        assertNull(plain.action());
        assertEquals(0, plain.fraction());
        Meter m = sample("k");
        assertEquals(1, m.icon().getCount());
        assertEquals(0.6, m.fraction(), 1e-9);
        assertEquals(1, m.toBuilder().value(5000).build().fraction());
        assertEquals(1, m.toBuilder().value(0).state(Meter.State.DONE, Component.empty()).build().fraction());
        assertEquals(0, Meter.builder(SRC, "k").value(Double.NaN).norm(Double.POSITIVE_INFINITY).build().value());
        // данные действия не меняются снаружи
        m.args().putInt("n", 1);
        assertEquals(7, m.args().getInt("n"));
        assertThrows(IllegalArgumentException.class, () -> Meter.builder(SRC, "x".repeat(Meters.KEY_MAX + 1)));
    }

    @Test
    void cleanDropsRepeatsAndKeepsLimit() {
        List<Meters.Pin> pins = new ArrayList<>();
        for (int i = 0; i < 10; i++) pins.add(new Meters.Pin(SRC, "k" + (i % 8)));
        pins.add(1, new Meters.Pin(SRC, "k0"));
        List<Meters.Pin> clean = Meters.clean(pins);
        assertEquals(Meters.LIMIT, clean.size());
        assertEquals("k0", clean.get(0).key());
        assertEquals("k1", clean.get(1).key());
    }

    @Test
    void answersSkipMissingNullAndBrokenSources() {
        Meters.register(SRC, (player, key) -> "none".equals(key) ? null : Meter.builder(ResourceLocation.fromNamespaceAndPath("t", "other"), "x")
            .title(Component.literal(key)).build());
        Meters.register(BROKEN, (player, key) -> { throw new IllegalStateException("broken source"); });
        List<Meter> out = Meters.answer(null, List.of(new Meters.Pin(ABSENT, "a"), new Meters.Pin(SRC, "none"),
            new Meters.Pin(BROKEN, "b"), new Meters.Pin(SRC, "drill"), new Meters.Pin(BROKEN, "c")));
        assertEquals(1, out.size());
        // ответ ложится под ключ закрепления, даже если источник назвал строку иначе
        assertEquals(SRC, out.get(0).source());
        assertEquals("drill", out.get(0).key());
        assertEquals("drill", out.get(0).title().getString());
        Meters.unregister(SRC);
        Meters.unregister(BROKEN);
        assertTrue(Meters.answer(null, List.of(new Meters.Pin(SRC, "drill"))).isEmpty());
    }

    @Test
    void packetsRoundTrip() {
        RegistryAccess access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        MetersNet.Update.CODEC.encode(buf, new MetersNet.Update(List.of(sample("a"), Meter.builder(SRC, "b").build())));
        MetersNet.Update back = MetersNet.Update.CODEC.decode(buf);
        assertEquals(2, back.meters().size());
        Meter m = back.meters().get(0);
        assertEquals("a", m.key());
        assertEquals("Глубинный бур", m.title().getString());
        assertEquals(Items.FURNACE, m.icon().getItem());
        assertEquals(1800, m.value());
        assertEquals(3000, m.norm());
        assertEquals("мБ", m.unit().getString());
        assertEquals(Meter.State.LOW, m.state());
        assertEquals("веха 2 из 4", m.note().getString());
        assertEquals(new BlockPos(1, 64, -3), m.place().pos());
        assertEquals(Level.OVERWORLD, m.place().dimension());
        assertEquals(Meters.SHOW_PLACE, m.action());
        assertEquals(7, m.args().getInt("n"));
        Meter plain = back.meters().get(1);
        assertTrue(plain.icon().isEmpty());
        assertNull(plain.place());
        assertNull(plain.action());

        FriendlyByteBuf pb = new FriendlyByteBuf(Unpooled.buffer());
        MetersNet.Pins.CODEC.encode(pb, new MetersNet.Pins(List.of(new Meters.Pin(SRC, "overworld|1,2,3|"))));
        assertEquals(List.of(new Meters.Pin(SRC, "overworld|1,2,3|")), MetersNet.Pins.CODEC.decode(pb).pins());
    }
}
