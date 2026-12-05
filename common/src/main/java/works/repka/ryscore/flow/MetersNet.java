package works.repka.ryscore.flow;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Пакеты счётчиков (1.26). Регистрирует и шлёт их загрузчиковая часть ядра, модам здесь делать нечего.
 * Клиент шлёт список закреплённого ({@link Pins}) при входе в мир и при каждом изменении; сервер раз в секунду отвечает
 * одним пакетом на все строки игрока ({@link Update}).
 */
public final class MetersNet {
    private MetersNet() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("ryscore", path);
    }

    /** Что закрепил игрок, по порядку; больше {@link Meters#LIMIT} сервер не берёт. */
    public record Pins(List<Meters.Pin> pins) implements CustomPacketPayload {
        public static final Type<Pins> TYPE = new Type<>(id("meters_pins"));
        public static final StreamCodec<FriendlyByteBuf, Pins> CODEC = CustomPacketPayload.codec(Pins::write, Pins::read);

        public Pins {
            pins = List.copyOf(pins);
        }

        private void write(FriendlyByteBuf b) {
            int n = Math.min(pins.size(), Meters.LIMIT);
            b.writeVarInt(n);
            for (int i = 0; i < n; i++) {
                b.writeResourceLocation(pins.get(i).source());
                b.writeUtf(pins.get(i).key(), Meters.KEY_MAX);
            }
        }

        private static Pins read(FriendlyByteBuf b) {
            int n = b.readVarInt();
            if (n < 0 || n > Meters.LIMIT) throw new IllegalArgumentException("Too many pinned meters: " + n);
            List<Meters.Pin> out = new ArrayList<>(n);
            for (int i = 0; i < n; i++) out.add(new Meters.Pin(b.readResourceLocation(), b.readUtf(Meters.KEY_MAX)));
            return new Pins(out);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Ответ сервера: строки закреплённого, на которые источник ответил. Чего нет в списке, на то ответа нет. */
    public record Update(List<Meter> meters) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(id("meters_update"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = CustomPacketPayload.codec(Update::write, Update::read);

        public Update {
            meters = List.copyOf(meters);
        }

        private void write(RegistryFriendlyByteBuf b) {
            int n = Math.min(meters.size(), Meters.LIMIT);
            b.writeVarInt(n);
            for (int i = 0; i < n; i++) Meter.write(b, meters.get(i));
        }

        private static Update read(RegistryFriendlyByteBuf b) {
            int n = b.readVarInt();
            if (n < 0 || n > Meters.LIMIT) throw new IllegalArgumentException("Too many meters: " + n);
            List<Meter> out = new ArrayList<>(n);
            for (int i = 0; i < n; i++) out.add(Meter.read(b));
            return new Update(out);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
