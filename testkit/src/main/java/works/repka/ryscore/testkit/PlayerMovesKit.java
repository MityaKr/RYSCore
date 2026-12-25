package works.repka.ryscore.testkit;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.player.PlayerMoves;

/**
 * Перенос игрока в JUnit мода без сервера и команды. Боевое ядро такого входа не даёт: на сервере переносит только оператор,
 * поэтому закрытые методы ядра зовутся отсюда отражением.
 */
public final class PlayerMovesKit {
    private PlayerMovesKit() {}

    /** Кого и куда, {@code server()} пустой: для прямых вызовов {@code preview} и {@code move} своего поставщика. */
    public static PlayerMoves.Context context(Path worldDir, UUID from, String fromName, UUID to, String toName, boolean replace) {
        try {
            Constructor<PlayerMoves.Context> c = PlayerMoves.Context.class.getDeclaredConstructor(MinecraftServer.class, Path.class, Path.class,
                UUID.class, String.class, UUID.class, String.class, boolean.class);
            c.setAccessible(true);
            return c.newInstance(null, worldDir, null, from, fromName, to, toName, replace);
        } catch (ReflectiveOperationException e) {
            throw rethrow(e);
        }
    }

    /** Показ и перенос разом, со всеми зарегистрированными модами и слушателями. {@code operator} пустой у консоли. */
    public static void run(PlayerMoves.Context context, @Nullable UUID operator, String operatorName) {
        try {
            Method plan = PlayerMoves.class.getDeclaredMethod("plan", PlayerMoves.Context.class);
            plan.setAccessible(true);
            Method apply = PlayerMoves.class.getDeclaredMethod("apply", plan.getReturnType(), UUID.class, String.class);
            apply.setAccessible(true);
            apply.invoke(null, plan.invoke(null, context), operator, operatorName);
        } catch (ReflectiveOperationException e) {
            throw rethrow(e);
        }
    }

    private static RuntimeException rethrow(ReflectiveOperationException e) {
        if (e instanceof InvocationTargetException t && t.getCause() instanceof RuntimeException r) return r;
        return new IllegalStateException("the testkit does not fit this RYSCore, use the same version", e);
    }
}
