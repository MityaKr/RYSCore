package works.repka.ryscore.claims;

import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Земля для модов семьи (1.11). Вызывается на сервере, из потока сервера. Пока RYSClaims не установлен, земли нет и всё
 * разрешено: {@link #ownerAt} отвечает null, {@link #can} истину. Клиентской части у контракта нет: моды семьи на клиенте о
 * земле не спрашивают, клиент привата получает своё пакетами RYSClaims.
 *
 * <p>Команда здесь это UUID из {@code TeamsApi.teamOf}: без RYSTeams команда игрока это он сам.
 *
 * <p>С 1.24 мод занимает, освобождает и прогружает землю сам, без команд консоли:
 *
 * <pre>{@code
 * LongSet node = LongSet.of(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
 * UUID owner = team != null ? team : ClaimsApi.SERVER_LAND;          // ничейный узел стоит на земле сервера
 * ClaimsApi.get().claim(owner, level.dimension(), node);
 * ClaimsApi.get().forceLoad(owner, level.dimension(), node, true);
 * // узел разрушен
 * ClaimsApi.get().release(owner, level.dimension(), node);
 * }</pre>
 */
@Preview(until = "rysclaims 1.0")
public interface ClaimsApi {
    /** Что игрок или машина делает на земле. */
    enum Action {
        /** Ставить и ломать блоки. */
        BUILD,
        /** Открывать контейнеры. */
        OPEN,
        /** Двери, рычаги, кнопки и прочий правый клик по блоку. */
        USE,
        /** Животные, рамки, стойки и прочие сущности. */
        ENTITY
    }

    /**
     * Земля сервера (1.24): владелец без команды, как {@code /claims admin server}. Своих на ней нет, строит только оператор
     * в режиме оператора, лимита и простоя нет. Моды ставят на неё ничейные постройки (узлы, места сервера).
     */
    UUID SERVER_LAND = UUID.nameUUIDFromBytes("rysclaims:server-land".getBytes(StandardCharsets.UTF_8));

    /** Установлен ли RYSClaims. Без него награды «+N к лимиту» не показываются. */
    default boolean present() {
        return false;
    }

    /** Чья земля в чанке: UUID команды или null, если чанк ничей. */
    @Nullable
    UUID ownerAt(ResourceKey<Level> dimension, int chunkX, int chunkZ);

    /** Может ли игрок сделать действие в этой точке. */
    boolean can(UUID player, ResourceKey<Level> dimension, BlockPos pos, Action action);

    /**
     * Может ли машина мода действовать: откуда она действует, чей у неё профиль (владелец блока, фейковый игрок или null,
     * если владельца нет) и куда действует. Машина на своей земле внутри своей земли может всё.
     */
    boolean canMachine(ResourceKey<Level> dimension, BlockPos from, @Nullable UUID profile, BlockPos target, Action action);

    /** Прогружен ли чанк приватом. */
    boolean forceLoaded(ResourceKey<Level> dimension, int chunkX, int chunkZ);

    /** Сколько чанков у команды. */
    int claimed(UUID team);

    /** Лимит чанков команды с добавками. Без RYSClaims 0. */
    int limit(UUID team);

    /** Добавка команде: клеймы и прогрузка, можно отрицательные. Остаётся у команды. */
    void addBonus(UUID team, int claims, int forceLoaded);

    /** Личная добавка: уходит с игроком в другую команду. Награда квеста «+N к лимиту» зовёт этот метод. */
    void addPlayerBonus(UUID player, int claims, int forceLoaded);

    /**
     * Занимает чанки за владельца от имени мода (1.24): без проверки прав игрока, лимита, соседства и буфера. Чужие чанки
     * и измерения, где приват закрыт настройками сервера, пропускаются; уже свои считаются занятыми. Освобождаемый свой
     * чанк остаётся за владельцем. События {@link Listener#onClaimed} приходят как обычно.
     *
     * @param owner  команда ({@code TeamsApi.teamOf}) или {@link #SERVER_LAND}
     * @param chunks упакованные {@code ChunkPos.asLong}
     * @return сколько чанков теперь у владельца из списка (занятые сейчас и уже бывшие его); без RYSClaims 0
     */
    default int claim(UUID owner, ResourceKey<Level> dimension, LongCollection chunks) {
        return 0;
    }

    /**
     * Освобождает чанки владельца сразу, без отсчёта (1.24): постройка мода ушла. Чужие и ничьи чанки не трогаются,
     * прогрузка с освобождённых снимается. Возвращает, сколько освобождено; без RYSClaims 0.
     */
    default int release(UUID owner, ResourceKey<Level> dimension, LongCollection chunks) {
        return 0;
    }

    /**
     * Включает или выключает прогрузку чанков владельца (1.24), без лимита прогрузки. Ничьи, чужие и освобождаемые чанки
     * пропускаются. Билет стоит по режиму прогрузки земли владельца, как у прогрузки игрока: пока кто-то из команды в
     * сети или всегда, если это разрешил сервер. Возвращает, сколько чанков теперь в нужном состоянии; без RYSClaims 0.
     */
    default int forceLoad(UUID owner, ResourceKey<Level> dimension, LongCollection chunks, boolean on) {
        return 0;
    }

    /** Что происходит с землёй. Вызывается в потоке сервера после записи. */
    interface Listener {
        /** Команда заняла чанки; {@code chunks} это упакованные {@code ChunkPos.asLong}. */
        default void onClaimed(UUID team, ResourceKey<Level> dimension, LongSet chunks) {}

        /** Чанки освобождены. */
        default void onReleased(UUID team, ResourceKey<Level> dimension, LongSet chunks) {}
    }

    /** Текущая реализация: «земли нет» или установленный RYSClaims. */
    static ClaimsApi get() {
        return Holder.current;
    }

    /** Вызывает RYSClaims при запуске. */
    static void provide(ClaimsApi implementation) {
        Holder.current = implementation;
    }

    static void listen(Listener listener) {
        synchronized (Holder.LISTENERS) {
            Holder.LISTENERS.add(listener);
        }
    }

    /** Подписчики, для реализации API. */
    static List<Listener> listeners() {
        synchronized (Holder.LISTENERS) {
            return List.copyOf(Holder.LISTENERS);
        }
    }

    final class Holder {
        private static final List<Listener> LISTENERS = new ArrayList<>();
        private static volatile ClaimsApi current = new ClaimsApi() {
            @Override
            public @Nullable UUID ownerAt(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
                return null;
            }

            @Override
            public boolean can(UUID player, ResourceKey<Level> dimension, BlockPos pos, Action action) {
                return true;
            }

            @Override
            public boolean canMachine(ResourceKey<Level> dimension, BlockPos from, @Nullable UUID profile, BlockPos target, Action action) {
                return true;
            }

            @Override
            public boolean forceLoaded(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
                return false;
            }

            @Override
            public int claimed(UUID team) {
                return 0;
            }

            @Override
            public int limit(UUID team) {
                return 0;
            }

            @Override
            public void addBonus(UUID team, int claims, int forceLoaded) {
                // без RYSClaims лимитов нет
            }

            @Override
            public void addPlayerBonus(UUID player, int claims, int forceLoaded) {
                // без RYSClaims лимитов нет
            }
        };

        private Holder() {}
    }
}
