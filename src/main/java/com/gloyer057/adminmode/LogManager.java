package com.gloyer057.adminmode;

import net.fabricmc.loader.api.FabricLoader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Управляет логированием событий AdminMode в файл.
 * Файл: config/adminmode_log.log
 * Формат строки: [2026-05-04 16:30:00] ENABLE | gloyer (uuid) | должности: admin, moder
 */
public class LogManager {

    private static final Path LOG_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("adminmode_log.log");

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Записывает событие включения админ-мода. */
    public static void logEnable(String playerName, String uuid, List<String> positions) {
        String line = String.format("[%s] ENABLE  | %s (%s) | должности: %s",
                now(), playerName, uuid, String.join(", ", positions));
        write(line);
    }

    /** Записывает событие выключения админ-мода. */
    public static void logDisable(String playerName, String uuid, List<String> positions) {
        String line = String.format("[%s] DISABLE | %s (%s) | должности: %s",
                now(), playerName, uuid, String.join(", ", positions));
        write(line);
    }

    /**
     * Возвращает все записи за последние 6 часов.
     * Парсим дату из начала строки — формат [yyyy-MM-dd HH:mm:ss].
     */
    public static List<String> getRecentLogs(int hours) {
        List<String> result = new ArrayList<>();
        if (!Files.exists(LOG_FILE)) return result;

        LocalDateTime cutoff = LocalDateTime.now().minusHours(hours);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(Files.newInputStream(LOG_FILE), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                try {
                    // Формат: [yyyy-MM-dd HH:mm:ss] ...
                    String datePart = line.substring(1, 20); // вырезаем дату без скобок
                    LocalDateTime time = LocalDateTime.parse(datePart, FORMATTER);
                    if (time.isAfter(cutoff)) {
                        result.add(line);
                    }
                } catch (Exception ignored) {
                    // Строка не парсится — пропускаем
                }
            }
        } catch (IOException e) {
            AdminModeMod.LOGGER.error("[AdminMode] Ошибка чтения лог-файла: {}", e.getMessage());
        }

        return result;
    }

    private static void write(String line) {
        try {
            Files.createDirectories(LOG_FILE.getParent());
            try (BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(
                            Files.newOutputStream(LOG_FILE,
                                    StandardOpenOption.CREATE,
                                    StandardOpenOption.APPEND),
                            StandardCharsets.UTF_8))) {
                writer.write(line);
                writer.newLine();
            }
        } catch (IOException e) {
            AdminModeMod.LOGGER.error("[AdminMode] Ошибка записи в лог-файл: {}", e.getMessage());
        }
    }

    private static String now() {
        return LocalDateTime.now().format(FORMATTER);
    }
}
