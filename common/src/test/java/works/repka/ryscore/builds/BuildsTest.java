package works.repka.ryscore.builds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import works.repka.ryscore.quest.QuestsApi;
import works.repka.ryscore.scene.StructurePreview;

/** 1.32: постройки модов: ответы без мода, выбор источника, ступень в границах, лучший ход, сбой источника, извещения, пакет. */
class BuildsTest {
    private static final ResourceLocation MILL = ResourceLocation.fromNamespaceAndPath("t", "mill");
    private static final ResourceLocation ABSENT = ResourceLocation.fromNamespaceAndPath("t", "absent");
    private static final GlobalPos PLACE = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 64, -3));

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void clean() {
        Builds.reset();
        ClientBuilds.reset();
    }

    private static BuildProgress at(int have, int need, @Nullable GlobalPos place) {
        return new BuildProgress(have, need, false, 0, place, List.of());
    }

    /** Стан в две ступени по 10 и 20 блоков; помнит, о какой ступени спросили. */
    private static class Mill implements BuildSource {
        int asked;

        @Override
        public Collection<ResourceLocation> all() {
            return List.of(MILL);
        }

        @Override
        public Component name(ResourceLocation build) {
            return Component.literal("Стан");
        }

        @Override
        public int stages(ResourceLocation build) {
            return 2;
        }

        @Override
        public @Nullable ResourceLocation of(ItemStack stack) {
            return stack.is(Items.FURNACE) ? MILL : null;
        }

        @Override
        public BuildProgress progress(@Nullable UUID owner, ResourceLocation build, int stage) {
            asked = stage;
            return at(owner == null ? 9 : (int) (owner.getLeastSignificantBits() & 7), stage * 10, PLACE);
        }

        @Override
        public int builtStage(@Nullable UUID owner, ResourceLocation build) {
            return 1;
        }

        @Override
        public Builds.Shown show(ServerPlayer player, ResourceLocation build, int stage) {
            asked = stage;
            return Builds.Shown.GHOST;
        }
    }

    @Test
    void withoutAModEverythingIsUnknown() {
        UUID me = UUID.randomUUID();
        assertFalse(Builds.known(MILL));
        assertFalse(Builds.known(null));
        assertTrue(Builds.all().isEmpty());
        assertNull(Builds.name(MILL));
        assertEquals(0, Builds.stages(MILL));
        assertNull(Builds.of(new ItemStack(Items.FURNACE)));
        assertNull(Builds.progress(me, MILL, 1));
        assertNull(Builds.best(List.of(me), MILL, 1));
        assertEquals(0, Builds.builtStage(me, MILL));
        assertEquals(Builds.Shown.NOTHING, Builds.show(null, MILL, 1));
        assertFalse(ClientBuilds.known(MILL));
        assertNull(ClientBuilds.name(MILL));
        assertTrue(ClientBuilds.icon(MILL).isEmpty());
        assertNull(ClientBuilds.preview(MILL, 1));
        assertEquals(0, ClientBuilds.stages(MILL));
        assertEquals(0, ClientBuilds.builtStage(MILL));
        assertNull(QuestsApi.get().questFor(MILL), "книги нет");
    }

    @Test
    void askedStageStaysWithinTheBuild() {
        Mill mill = new Mill();
        Builds.register(mill);
        assertEquals(List.of(MILL), Builds.all());
        assertEquals("Стан", Builds.name(MILL).getString());
        assertEquals(20, Builds.progress(null, MILL, 9).need());
        assertEquals(2, mill.asked);
        Builds.progress(null, MILL, 0);
        assertEquals(1, mill.asked);
        assertEquals(Builds.Shown.GHOST, Builds.show(null, MILL, -5));
        assertEquals(1, mill.asked);
        assertNull(Builds.progress(null, ABSENT, 1));
        assertEquals(MILL, Builds.of(new ItemStack(Items.FURNACE)));
        assertNull(Builds.of(new ItemStack(Items.DIRT)));
        assertNull(Builds.of(ItemStack.EMPTY));
        assertEquals(6, Builds.best(List.of(new UUID(0, 2), new UUID(0, 6), new UUID(0, 5)), MILL, 1).have(), "лучший из участников");
        assertNull(Builds.best(List.of(), MILL, 1));
    }

    @Test
    void brokenSourceDoesNotHideOthers() {
        Builds.register(new Mill() {
            @Override
            public Collection<ResourceLocation> all() {
                throw new IllegalStateException("test");
            }
        });
        Builds.register(new Mill());
        assertEquals(List.of(MILL), Builds.all());
        assertEquals(9, Builds.progress(null, MILL, 1).have());
    }

    @Test
    void listenersHearBuiltAndChanged() {
        List<String> heard = new ArrayList<>();
        UUID team = UUID.randomUUID();
        Builds.listen(new Builds.Listener() {
            @Override
            public void onBuilt(UUID t, ResourceLocation build, int stage) {
                throw new IllegalStateException("test");
            }
        });
        Builds.listen(new Builds.Listener() {
            @Override
            public void onBuilt(UUID t, ResourceLocation build, int stage) {
                heard.add("built " + t.equals(team) + " " + build + " " + stage);
            }

            @Override
            public void onProgress(UUID t, ResourceLocation build) {
                heard.add("changed " + build);
            }
        });
        Builds.built(team, MILL, 2);
        Builds.changed(team, MILL);
        assertEquals(List.of("built true t:mill 2", "changed t:mill"), heard);
    }

    @Test
    void progressKeepsItsPromises() {
        BuildProgress.Missing bricks = new BuildProgress.Missing(new ItemStack(Items.BRICKS, 5), 24);
        assertEquals(1, bricks.item().getCount());
        assertThrows(IllegalArgumentException.class, () -> new BuildProgress.Missing(ItemStack.EMPTY, 1));
        BuildProgress p = new BuildProgress(113, 144, false, -1, PLACE, List.of(bricks));
        assertEquals(113 / 144.0, p.fraction());
        assertEquals(0, p.wrong());
        BuildProgress done = new BuildProgress(3, 144, true, 2, null, List.of(bricks));
        assertEquals(144, done.have());
        assertEquals(0, done.wrong());
        assertEquals(1, done.fraction());
        assertTrue(done.missing().isEmpty(), "засчитанная ничего не просит");
        assertEquals(0, new BuildProgress(0, 0, false, 0, null, List.of()).fraction());
        assertEquals(10, at(12, 10, null).have());
    }

    @Test
    void betterBuildWins() {
        BuildProgress none = at(0, 144, null), fresh = at(0, 144, PLACE), half = at(72, 144, PLACE), nearly = at(113, 144, PLACE);
        BuildProgress foreign = new BuildProgress(113, 144, false, 3, PLACE, List.of());
        BuildProgress done = new BuildProgress(0, 144, true, 0, null, List.of());
        assertSame(nearly, BuildProgress.better(half, nearly));
        assertSame(nearly, BuildProgress.better(nearly, half));
        assertSame(fresh, BuildProgress.better(none, fresh), "контроллер уже стоит");
        assertSame(nearly, BuildProgress.better(foreign, nearly));
        assertSame(done, BuildProgress.better(nearly, done), "засчитанная главнее");
        assertSame(half, BuildProgress.better(null, half));
        assertNull(BuildProgress.better(null, null));
        BuildProgress twin = at(72, 144, PLACE);
        assertSame(half, BuildProgress.better(half, twin), "при равенстве первый");
        // у веток разный счёт: сравнивается доля
        assertSame(half, BuildProgress.better(at(80, 200, PLACE), half));
    }

    @Test
    void progressSurvivesThePacket() {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        BuildProgress p = new BuildProgress(113, 144, false, 2, PLACE, List.of(
            new BuildProgress.Missing(new ItemStack(Items.FURNACE), 1),
            new BuildProgress.Missing(List.of(new ItemStack(Items.BRICKS), new ItemStack(Items.STONE_BRICKS)), 240)));
        BuildProgress.STREAM_CODEC.encode(buf, p);
        BuildProgress back = BuildProgress.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(113, back.have());
        assertEquals(144, back.need());
        assertEquals(2, back.wrong());
        assertEquals(PLACE, back.at());
        assertEquals(240, back.missing().get(1).count());
        assertTrue(back.missing().get(1).options().get(1).is(Items.STONE_BRICKS));
        BuildProgress.STREAM_CODEC.encode(buf, at(0, 144, null));
        assertNull(BuildProgress.STREAM_CODEC.decode(buf).at());
    }

    @Test
    void clientAsksTheView() {
        int[] asked = {0};
        ClientBuilds.register(new BuildView() {
            @Override
            public Collection<ResourceLocation> all() {
                return List.of(MILL);
            }

            @Override
            public Component name(ResourceLocation build) {
                return Component.literal("Стан");
            }

            @Override
            public ItemStack icon(ResourceLocation build) {
                return new ItemStack(Items.FURNACE);
            }

            @Override
            public int stages(ResourceLocation build) {
                return 2;
            }

            @Override
            public @Nullable StructurePreview preview(ResourceLocation build, int stage) {
                asked[0] = stage;
                return null;
            }

            @Override
            public int builtStage(ResourceLocation build) {
                return 2;
            }
        });
        assertTrue(ClientBuilds.known(MILL));
        assertFalse(ClientBuilds.known(ABSENT));
        ClientBuilds.preview(MILL, 7);
        assertEquals(2, asked[0]);
        assertEquals(2, ClientBuilds.builtStage(MILL));
        assertEquals(0, ClientBuilds.builtStage(ABSENT));
        assertTrue(ClientBuilds.icon(MILL).is(Items.FURNACE));
        int v = ClientBuilds.version();
        ClientBuilds.changed();
        assertTrue(ClientBuilds.version() > v);
    }
}
