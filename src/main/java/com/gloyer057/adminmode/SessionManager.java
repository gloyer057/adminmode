package com.gloyer057.adminmode;

import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/**
 * Хранит активные сессии админ-мода в памяти (не персистентно).
 * При рестарте сервера сессии сбрасываются — это нормально.
 */
public class SessionManager {

    /** Данные сессии одного игрока */
    public static class Session {
        public final String worldKey;   // идентификатор мира
        public final BlockPos position; // позиция при включении
        public final ItemStack[] inventory; // инвентарь при включении (36 слотов + броня + offhand)
        public final List<String> grantedGroups; // группы LuckPerms которые были выданы

        public Session(String worldKey, BlockPos position, ItemStack[] inventory, List<String> grantedGroups) {
            this.worldKey = worldKey;
            this.position = position;
            this.inventory = inventory;
            this.grantedGroups = grantedGroups;
        }
    }

    // UUID -> Session
    private final Map<UUID, Session> activeSessions = new HashMap<>();

    public boolean isActive(UUID uuid) {
        return activeSessions.containsKey(uuid);
    }

    public void startSession(UUID uuid, Session session) {
        activeSessions.put(uuid, session);
    }

    public Session getSession(UUID uuid) {
        return activeSessions.get(uuid);
    }

    public void endSession(UUID uuid) {
        activeSessions.remove(uuid);
    }

    /**
     * Снимает копию инвентаря игрока (36 слотов хотбара+основной + 4 брони + offhand = 41 слот).
     */
    public static ItemStack[] captureInventory(ServerPlayerEntity player) {
        int size = player.getInventory().size(); // обычно 41
        ItemStack[] copy = new ItemStack[size];
        for (int i = 0; i < size; i++) {
            copy[i] = player.getInventory().getStack(i).copy();
        }
        return copy;
    }

    /**
     * Восстанавливает инвентарь игрока из сохранённой копии
     * и принудительно синхронизирует его с клиентом.
     */
    public static void restoreInventory(ServerPlayerEntity player, ItemStack[] saved) {
        player.getInventory().clear();
        int size = Math.min(saved.length, player.getInventory().size());
        for (int i = 0; i < size; i++) {
            player.getInventory().setStack(i, saved[i].copy());
        }

        // Принудительная полная синхронизация инвентаря с клиентом.
        // syncState() отправляет пакет со всеми слотами — без него клиент
        // видит старое состояние до следующего события (подбор предмета и т.п.)
        player.playerScreenHandler.syncState();
    }
}
