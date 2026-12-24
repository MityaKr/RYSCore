package works.repka.ryscore.flow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.RYSCore;
import works.repka.ryscore.map.MapApi;
import works.repka.ryscore.theme.Theme;
import works.repka.ryscore.ui.Anchors;
import works.repka.ryscore.ui.Draw;
import works.repka.ryscore.ui.Kit;
import works.repka.ryscore.ui.Numbers;
import works.repka.ryscore.ui.Type.Weight;
import works.repka.ryscore.ui.UiScale;

/**
 * Клиентская часть счётчиков (1.26): закреплённое по миру в {@code config/ryscore/meters.json}, последние ответы сервера,
 * виджет {@code ryscore:meters} по макету {@code RYSMachines/design/m6-demand/08_hud.png} и щелчки по его строкам.
 * Размеры в единицах интерфейса (пиксели макета пополам), кегли в пикселях макета.
 */
final class MetersClient {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Ширина виджета, высота строки, отступы: макет 292 на строку 52, отступы 10 и 8. */
    static final int W = 150, ROW_H = 26, PAD_X = 5, PAD_Y = 4, ICON = 16, EDGE = 2;

    private static @Nullable String world;
    private static final List<Meters.Pin> PINNED = new ArrayList<>();
    private static Map<Meters.Pin, Meter> latest = Map.of();
    /** Строки виджета на последнем кадре: место и строка, для щелчка. */
    private static final List<Hit> HITS = new ArrayList<>();
    private static @Nullable Store store;

    private record Hit(float x, float y, float w, float h, Meters.Pin pin, Meter meter) {}

    /** Файл: закреплённое по ключу мира. */
    private static final class Store {
        Map<String, List<Saved>> worlds = new LinkedHashMap<>();
    }

    private static final class Saved {
        String source;
        String key;

        Saved(String source, String key) {
            this.source = source;
            this.key = key;
        }
    }

    private MetersClient() {}

    static {
        Meters.action(Meters.SHOW_PLACE, (m, args) -> {
            if (m.place() == null || !MapApi.get().present()) return;
            var p = m.place().pos();
            MapApi.get().open(MapApi.Target.builder(m.place().dimension(), p.getX() + 0.5, p.getY(), p.getZ() + 0.5).label(m.title()).build());
        });
    }

    // ---- закреплённое ----

    static synchronized List<Meters.Pin> pinned() {
        return List.copyOf(PINNED);
    }

    static synchronized boolean pin(Meters.Pin pin) {
        if (PINNED.contains(pin)) return true;
        if (PINNED.size() >= Meters.LIMIT || pin.key().length() > Meters.KEY_MAX) return false;
        PINNED.add(pin);
        changed();
        return true;
    }

    static synchronized void unpin(Meters.Pin pin) {
        if (!PINNED.remove(pin)) return;
        Map<Meters.Pin, Meter> next = new HashMap<>(latest);
        next.remove(pin);
        latest = next;
        changed();
    }

    static synchronized @Nullable Meter latest(Meters.Pin pin) {
        return latest.get(pin);
    }

    private static void changed() {
        save();
        Meters.toServer.accept(new MetersNet.Pins(List.copyOf(PINNED)));
    }

    /** Ключ мира: папка одиночного мира или адрес сервера. */
    static String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer local = mc.getSingleplayerServer();
        if (local != null) {
            Path root = local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            return "sp:" + (root.getFileName() == null ? "world" : root.getFileName().toString());
        }
        ServerData server = mc.getCurrentServer();
        if (server != null) return "mp:" + server.ip.toLowerCase(Locale.ROOT);
        return "other";
    }

    /** Вход в мир: закреплённое этого мира уходит серверу. Зовёт загрузчиковая часть ядра. */
    static synchronized void joined() {
        world = worldKey();
        PINNED.clear();
        latest = Map.of();
        for (Saved s : load().worlds.getOrDefault(world, List.of())) {
            ResourceLocation src = s == null || s.source == null ? null : ResourceLocation.tryParse(s.source);
            if (src == null || s.key == null || s.key.length() > Meters.KEY_MAX) continue;
            Meters.Pin pin = new Meters.Pin(src, s.key);
            if (!PINNED.contains(pin) && PINNED.size() < Meters.LIMIT) PINNED.add(pin);
        }
        if (!PINNED.isEmpty()) Meters.toServer.accept(new MetersNet.Pins(List.copyOf(PINNED)));
    }

    /** Выход из мира. */
    static synchronized void left() {
        world = null;
        PINNED.clear();
        latest = Map.of();
        HITS.clear();
    }

    /** Ответ сервера: строки по закреплённому. */
    static synchronized void receive(MetersNet.Update update) {
        Map<Meters.Pin, Meter> next = new HashMap<>();
        for (Meter m : update.meters()) {
            Meters.Pin pin = new Meters.Pin(m.source(), m.key());
            if (PINNED.contains(pin)) next.put(pin, m);
        }
        latest = next;
    }

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(RYSCore.MOD_ID).resolve("meters.json");
    }

    private static Store load() {
        if (store != null) return store;
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                store = GSON.fromJson(r, Store.class);
            } catch (IOException | RuntimeException e) {
                RYSCore.LOG.warn("Pinned meters not read: {}", e.toString());
            }
        }
        if (store == null) store = new Store();
        if (store.worlds == null) store.worlds = new LinkedHashMap<>();
        return store;
    }

    private static void save() {
        if (world == null) return;
        Store s = load();
        List<Saved> list = new ArrayList<>();
        for (Meters.Pin p : PINNED) list.add(new Saved(p.source().toString(), p.key()));
        if (list.isEmpty()) s.worlds.remove(world);
        else s.worlds.put(world, list);
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                GSON.toJson(s, w);
            }
        } catch (IOException e) {
            RYSCore.LOG.warn("Pinned meters not saved: {}", e.toString());
        }
    }

    // ---- виджет ----

    /** Строки на экран: закреплённое по порядку, на что сервер ответил. */
    static synchronized List<Meter> rows() {
        List<Meter> out = new ArrayList<>();
        for (Meters.Pin p : PINNED) {
            Meter m = latest.get(p);
            if (m != null) out.add(m);
            if (out.size() >= Meters.LIMIT) break;
        }
        return out;
    }

    static int height(int rows) {
        return rows <= 0 ? 0 : EDGE * 2 + rows * ROW_H;
    }

    /** Ставит виджет в реестр HUD. Зовёт загрузчиковая часть ядра при запуске клиента. */
    static void register() {
        Anchors.Widget.builder(Meters.WIDGET)
            .label(() -> Component.translatable("ryscore.meters.title"))
            .corner(Anchors.Corner.TOP_LEFT).order(10)
            .body(new Anchors.Widget.Body() {
                @Override
                public int @Nullable [] size(Theme t) {
                    int n = rows().size();
                    if (n == 0) {
                        synchronized (MetersClient.class) {
                            HITS.clear();
                        }
                        return null;
                    }
                    return new int[] {W, height(n)};
                }

                @Override
                public void draw(GuiGraphics g, Theme t, int x, int y, int w, int h, Anchors.Corner corner, float partialTick) {
                    MetersClient.draw(g, t, x, y, w);
                }
            }).register();
    }

    /** Нажимать строки можно, когда открыт чат или окно «Расположение на экране»: в игре курсора нет. */
    static boolean interactive() {
        var screen = Minecraft.getInstance().screen;
        return screen instanceof ChatScreen || Anchors.layoutOpen();
    }

    private static void draw(GuiGraphics g, Theme t, int x, int y, int w) {
        List<Meter> rows = rows();
        List<Meters.Pin> pins = new ArrayList<>(rows.size());
        for (Meter m : rows) pins.add(new Meters.Pin(m.source(), m.key()));
        int h = height(rows.size());
        Draw.roundBox(g, x, y, w, h, 6f, Draw.alpha(t.c("hud.bg"), 0.92f), t.c("hud.border"));
        boolean live = interactive();
        int mx = (int) Math.floor(UiScale.mouseX()), my = (int) Math.floor(UiScale.mouseY());
        List<Hit> hits = new ArrayList<>(rows.size());
        Meter hover = null;
        float ry = y + EDGE;
        for (int i = 0; i < rows.size(); i++) {
            Meter m = rows.get(i);
            if (i > 0) Draw.rect(g, x + PAD_X, Math.round(ry), w - PAD_X * 2, 1, Draw.alpha(t.c("hud.fg"), 0.08f));
            boolean over = live && mx >= x && mx < x + w && my >= ry && my < ry + ROW_H;
            if (over) {
                Draw.round(g, x + 1.5f, ry + 0.5f, w - 3, ROW_H - 1, 4.5f, Draw.alpha(t.c("hud.fg"), 0.06f));
                hover = m;
            }
            row(g, t, m, x, ry, w);
            hits.add(new Hit(x, ry, w, ROW_H, pins.get(i), m));
            ry += ROW_H;
        }
        synchronized (MetersClient.class) {
            HITS.clear();
            HITS.addAll(hits);
        }
        if (hover != null) {
            List<String> tip = new ArrayList<>();
            if (Meters.actionOf(hover.action()) != null && hover.action() != null) tip.add(Component.translatable("ryscore.meters.click").getString());
            tip.add(Component.translatable("ryscore.meters.unpin").getString());
            Kit.tooltip(g, t, tip, mx, my);
        }
    }

    /** Строка макета: значок, название, значение «из нормы», полоса, вторая строка. */
    private static void row(GuiGraphics g, Theme t, Meter m, int x, float y, int w) {
        float tx = x + PAD_X;
        if (!m.icon().isEmpty()) {
            g.renderItem(m.icon(), Math.round(tx), Math.round(y + (ROW_H - ICON) / 2f));
            tx += ICON + 5;
        }
        float right = x + w - PAD_X, room = right - tx;
        int stateColor = color(t, m.state());
        int fg = t.c("hud.fg"), muted = t.c("hud.muted");

        // верхняя строка: название слева, «1 800 из 3 000 мБ» справа
        float cy = y + PAD_Y + 3.5f;
        String value = number(m.value());
        String tail = m.norm() > 0 ? Component.translatable("ryscore.meters.of", number(m.norm()), m.unit()).getString()
            : m.unit().getString();
        float tailW = tail.isBlank() ? 0 : Draw.labelWidth(tail, 10.5f, Weight.REGULAR);
        float valueW = Draw.labelWidth(value, 12.5f, Weight.SEMIBOLD);
        float numbersW = valueW + (tailW > 0 ? 3 + tailW : 0);
        float titleRoom = Math.max(10, room - numbersW - 4);
        Draw.label(g, Draw.ellipsize(m.title().getString(), titleRoom, 12.5f, Weight.SEMIBOLD), tx, cy, 12.5f, Weight.SEMIBOLD, fg);
        float vx = right - numbersW;
        Draw.label(g, value, vx, cy, 12.5f, Weight.SEMIBOLD, m.state() == Meter.State.STOPPED ? muted : stateColor);
        if (tailW > 0) Draw.label(g, tail, vx + valueW + 3, cy + 0.5f, 10.5f, Weight.REGULAR, muted);

        // полоса доли нормы
        float by = y + PAD_Y + 8.5f;
        Draw.round(g, tx, by, room, 2, 1f, Draw.alpha(fg, 0.12f));
        float filled = (float) (room * m.fraction());
        if (filled >= 1) Draw.round(g, tx, by, filled, 2, 1f, stateColor);

        // вторая строка: слова состояния и дополнение
        String line = m.stateText().getString();
        String note = m.note().getString();
        if (!note.isBlank()) line = line.isBlank() ? note : line + " · " + note;
        if (!line.isBlank()) Draw.label(g, Draw.ellipsize(line, room, 10.5f, Weight.REGULAR), tx, y + PAD_Y + 15.5f, 10.5f, Weight.REGULAR, muted);
    }

    static int color(Theme t, Meter.State s) {
        return switch (s) {
            case OK, DONE -> t.c("hud.ok");
            case LOW -> t.c("state.warn");
            case STOPPED -> t.c("state.bad");
        };
    }

    /** Число строки: до 10 000 целиком с пробелами («1 800»), дальше с приставкой («12к»). */
    static String number(double v) {
        double a = Math.abs(v);
        if (a >= 10_000) return Numbers.compact(v);
        if (a >= 100 || Math.abs(v - Math.rint(v)) < 1e-9) {
            long n = Math.round(v);
            String digits = Long.toString(Math.abs(n));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < digits.length(); i++) {
                if (i > 0 && (digits.length() - i) % 3 == 0) sb.append(' ');
                sb.append(digits.charAt(i));
            }
            return (n < 0 ? "-" : "") + sb;
        }
        return Numbers.trim(v);
    }

    /**
     * Щелчок в открытом чате или окне «Расположение на экране», координаты в единицах интерфейса. Левая кнопка: действие строки,
     * правая: снять строку с экрана. Истина, если щелчок попал в строку.
     */
    static boolean click(double mx, double my, int button) {
        if (!interactive()) return false;
        Hit hit = null;
        synchronized (MetersClient.class) {
            for (Hit h : HITS) if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) hit = h;
        }
        if (hit == null) return false;
        if (button == 1) {
            unpin(hit.pin);
            return true;
        }
        if (button != 0) return true;
        Meters.Action a = Meters.actionOf(hit.meter.action());
        if (a != null) {
            try {
                a.run(hit.meter, hit.meter.args());
            } catch (RuntimeException e) {
                RYSCore.LOG.error("Meter action {} failed", hit.meter.action(), e);
            }
        }
        return true;
    }
}
