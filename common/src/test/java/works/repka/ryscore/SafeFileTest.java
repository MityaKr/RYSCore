package works.repka.ryscore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Настройки пишутся через временный файл: новое на месте, лишнего рядом нет, сбой записи прежний файл не трогает. */
class SafeFileTest {
    private static List<String> names(Path dir) throws IOException {
        try (var s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void createsFoldersAndReplaces(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("config/ryscore/ui.json");
        SafeFile.write(file, "{\"a\":\"длинная первая запись\"}");
        SafeFile.write(file, "{}");
        assertEquals("{}", Files.readString(file));
        assertEquals(List.of("ui.json"), names(file.getParent()));
    }

    @Test
    void failedWriteKeepsOldFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("keys.json");
        SafeFile.write(file, "старое");
        Files.createDirectory(dir.resolve("keys.json.tmp")); // на месте временного файла папка: запись невозможна
        assertThrows(IOException.class, () -> SafeFile.write(file, "новое"));
        assertEquals("старое", Files.readString(file));
    }
}
