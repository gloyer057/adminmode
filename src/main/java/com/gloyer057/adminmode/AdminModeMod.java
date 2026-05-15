package com.gloyer057.adminmode;

import com.gloyer057.adminmode.listeners.PlayerEventListener;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.util.Tristate;
import net.minecraft.server.network.ServerPlayerEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Серверная точка входа мода AdminMode.
 * Загружается ТОЛЬКО на выделенном сервере — клиент не трогает LuckPerms классы.
 */
public class AdminModeMod implements DedicatedServerModInitializer {

    public static final String MOD_ID = "adminmode";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final DataManager DATA_MANAGER = new DataManager();
    public static final SessionManager SESSION_MANAGER = new SessionManager();

    @Override
    public void onInitializeServer() {
        LOGGER.info("[AdminMode] Инициализация мода AdminMode");

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                AdminModeCommand.register(dispatcher)
        );

        PlayerEventListener.register();

        // Слушатель выхода: если игрок вышел в админ-моде — завершаем сессию
        // чтобы при заходе обратно ограничения не висели
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> {
                    java.util.UUID uuid = handler.player.getUuid();
                    if (SESSION_MANAGER.isActive(uuid)) {
                        SessionManager.Session session = SESSION_MANAGER.getSession(uuid);
                        // Забираем LuckPerms группы
                        for (String groupName : session.grantedGroups) {
                            removeGroupFromPlayer(uuid, groupName);
                        }
                        SESSION_MANAGER.endSession(uuid);
                        LOGGER.info("[AdminMode] Игрок {} вышел в админ-моде — сессия завершена.", handler.player.getName().getString());
                    }
                }
        );

        // Слушатель входа: принудительно обновляем кэш LuckPerms чтобы не было задержки
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> {
                    java.util.UUID uuid = handler.player.getUuid();
                    // Если сессия каким-то образом осталась — чистим
                    if (SESSION_MANAGER.isActive(uuid)) {
                        SESSION_MANAGER.endSession(uuid);
                    }
                    // Принудительно обновляем кэш LuckPerms для этого игрока
                    try {
                        net.luckperms.api.LuckPerms lp = net.luckperms.api.LuckPermsProvider.get();
                        lp.getUserManager().loadUser(uuid).thenAcceptAsync(user -> {
                            if (user != null) {
                                lp.getUserManager().saveUser(user);
                            }
                        });
                    } catch (Exception e) {
                        LOGGER.warn("[AdminMode] Не удалось обновить кэш LuckPerms при входе {}: {}", uuid, e.getMessage());
                    }
                }
        );

        LOGGER.info("[AdminMode] Мод успешно загружен.");
    }

    // ─── LuckPerms утилиты ────────────────────────────────────────────────────

    /**
     * Проверяет пермишон. Возвращает true ТОЛЬКО если пермишон явно выдан (Tristate.TRUE).
     * UNDEFINED и FALSE = false. Wildcard не даёт bypass.
     */
    public static boolean hasPermission(ServerPlayerEntity player, String permission) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            User user = lp.getUserManager().getUser(player.getUuid());
            if (user == null) return false;
            Tristate result = user.getCachedData().getPermissionData().checkPermission(permission);
            return result == Tristate.TRUE;
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] LuckPerms недоступен при проверке '{}': {}", permission, e.getMessage());
            return false;
        }
    }

    /**
     * Выдаёт игроку пермишоны при /adminmode add [ник] [должность]:
     * - adminmode.use
     * - adminmode.<должность>
     */
    public static CompletableFuture<Void> grantPositionPermissions(UUID uuid, String positionName) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            return lp.getUserManager().loadUser(uuid).thenAcceptAsync(user -> {
                if (user == null) return;
                user.data().add(Node.builder("adminmode.use").build());
                user.data().add(Node.builder("adminmode." + positionName).build());
                lp.getUserManager().saveUser(user);
            });
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] Ошибка выдачи пермишонов для '{}' игроку {}: {}", positionName, uuid, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    /**
     * Забирает у игрока пермишоны при /adminmode remove [ник] [должность].
     * Если у игрока больше нет ни одной должности — забирает и adminmode.use.
     */
    public static CompletableFuture<Void> revokePositionPermissions(UUID uuid, String positionName, boolean hasOtherPositions) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            return lp.getUserManager().loadUser(uuid).thenAcceptAsync(user -> {
                if (user == null) return;
                user.data().remove(Node.builder("adminmode." + positionName).build());
                if (!hasOtherPositions) {
                    user.data().remove(Node.builder("adminmode.use").build());
                }
                lp.getUserManager().saveUser(user);
            });
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] Ошибка снятия пермишонов для '{}' у игрока {}: {}", positionName, uuid, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    /** Добавляет игрока в LuckPerms группу (при enable). */
    public static CompletableFuture<Void> addGroupToPlayer(UUID uuid, String groupName) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            return lp.getUserManager().loadUser(uuid).thenAcceptAsync(user -> {
                if (user == null) return;
                user.data().add(InheritanceNode.builder(groupName).build());
                lp.getUserManager().saveUser(user);
            });
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] Ошибка добавления группы '{}' игроку {}: {}", groupName, uuid, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    /** Убирает у игрока LuckPerms группу (при disable). */
    public static CompletableFuture<Void> removeGroupFromPlayer(UUID uuid, String groupName) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            return lp.getUserManager().loadUser(uuid).thenAcceptAsync(user -> {
                if (user == null) return;
                user.data().remove(InheritanceNode.builder(groupName).build());
                lp.getUserManager().saveUser(user);
            });
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] Ошибка удаления группы '{}' у игрока {}: {}", groupName, uuid, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    /** Создаёт группу в LuckPerms (при create). */
    public static CompletableFuture<Void> createLuckPermsGroup(String groupName) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            return lp.getGroupManager().createAndLoadGroup(groupName).thenAccept(group ->
                    lp.getGroupManager().saveGroup(group)
            );
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] Ошибка создания группы '{}' в LuckPerms: {}", groupName, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    /** Удаляет группу из LuckPerms (при delete). */
    public static CompletableFuture<Void> deleteLuckPermsGroup(String groupName) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            Group group = lp.getGroupManager().getGroup(groupName);
            if (group != null) {
                return lp.getGroupManager().deleteGroup(group);
            }
            return CompletableFuture.completedFuture(null);
        } catch (Exception e) {
            LOGGER.warn("[AdminMode] Ошибка удаления группы '{}' из LuckPerms: {}", groupName, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }
}
