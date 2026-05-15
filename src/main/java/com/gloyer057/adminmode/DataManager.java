package com.gloyer057.adminmode;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Управляет хранением данных мода в JSON файле.
 * Структура JSON:
 * {
 *   "positions": ["admin", "moder", ...],
 *   "players": {
 *     "UUID": ["должность1", "должность2"],
 *     ...
 *   }
 * }
 */
public class DataManager {

    private static final Path DATA_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("adminmode_data.json");

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    // Список всех созданных должностей
    private final Set<String> positions = new LinkedHashSet<>();

    // Карта: UUID игрока -> список его должностей
    private final Map<String, Set<String>> playerPositions = new LinkedHashMap<>();

    public DataManager() {
        load();
    }

    // ─── Должности ────────────────────────────────────────────────────────────

    public boolean positionExists(String name) {
        return positions.contains(name.toLowerCase());
    }

    public boolean createPosition(String name) {
        boolean added = positions.add(name.toLowerCase());
        if (added) save();
        return added;
    }

    public boolean deletePosition(String name) {
        String lower = name.toLowerCase();
        boolean removed = positions.remove(lower);
        if (removed) {
            // Убираем эту должность у всех игроков
            for (Set<String> set : playerPositions.values()) {
                set.remove(lower);
            }
            save();
        }
        return removed;
    }

    public Set<String> getPositions() {
        return Collections.unmodifiableSet(positions);
    }

    // ─── Игроки ───────────────────────────────────────────────────────────────

    /**
     * Добавить должность игроку. Возвращает false если должность не существует
     * или у игрока она уже есть.
     */
    public boolean addPlayerPosition(String uuid, String position) {
        String lower = position.toLowerCase();
        if (!positions.contains(lower)) return false;
        playerPositions.computeIfAbsent(uuid, k -> new LinkedHashSet<>()).add(lower);
        save();
        return true;
    }

    /**
     * Снять должность с игрока. Возвращает false если у игрока её нет.
     */
    public boolean removePlayerPosition(String uuid, String position) {
        String lower = position.toLowerCase();
        Set<String> set = playerPositions.get(uuid);
        if (set == null || !set.contains(lower)) return false;
        set.remove(lower);
        if (set.isEmpty()) playerPositions.remove(uuid);
        save();
        return true;
    }

    public Set<String> getPlayerPositions(String uuid) {
        return Collections.unmodifiableSet(
                playerPositions.getOrDefault(uuid, Collections.emptySet())
        );
    }

    public boolean playerHasAnyPosition(String uuid) {
        Set<String> set = playerPositions.get(uuid);
        return set != null && !set.isEmpty();
    }

    /** Возвращает карту UUID -> список должностей для всех игроков у которых есть хоть одна должность */
    public Map<String, Set<String>> getAllPlayerPositions() {
        return Collections.unmodifiableMap(playerPositions);
    }

    // ─── Сериализация ─────────────────────────────────────────────────────────

    private void save() {
        JsonObject root = new JsonObject();

        JsonArray posArr = new JsonArray();
        for (String p : positions) posArr.add(p);
        root.add("positions", posArr);

        JsonObject playersObj = new JsonObject();
        for (Map.Entry<String, Set<String>> entry : playerPositions.entrySet()) {
            JsonArray arr = new JsonArray();
            for (String pos : entry.getValue()) arr.add(pos);
            playersObj.add(entry.getKey(), arr);
        }
        root.add("players", playersObj);

        try (Writer writer = new OutputStreamWriter(
                Files.newOutputStream(DATA_FILE), StandardCharsets.UTF_8)) {
            gson.toJson(root, writer);
        } catch (IOException e) {
            AdminModeMod.LOGGER.error("[AdminMode] Ошибка сохранения данных: {}", e.getMessage());
        }
    }

    private void load() {
        if (!Files.exists(DATA_FILE)) return;
        try (Reader reader = new InputStreamReader(
                Files.newInputStream(DATA_FILE), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();

            if (root.has("positions")) {
                for (JsonElement el : root.getAsJsonArray("positions")) {
                    positions.add(el.getAsString().toLowerCase());
                }
            }

            if (root.has("players")) {
                JsonObject playersObj = root.getAsJsonObject("players");
                for (Map.Entry<String, JsonElement> entry : playersObj.entrySet()) {
                    Set<String> set = new LinkedHashSet<>();
                    for (JsonElement el : entry.getValue().getAsJsonArray()) {
                        set.add(el.getAsString().toLowerCase());
                    }
                    if (!set.isEmpty()) playerPositions.put(entry.getKey(), set);
                }
            }
        } catch (IOException | JsonParseException e) {
            AdminModeMod.LOGGER.error("[AdminMode] Ошибка загрузки данных: {}", e.getMessage());
        }
    }
}
