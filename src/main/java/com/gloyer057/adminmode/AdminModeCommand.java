package com.gloyer057.adminmode;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.item.ItemStack;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.*;
import java.util.concurrent.CompletableFuture;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class AdminModeCommand {

    // ─── Tab Completion для должностей ────────────────────────────────────────
    private static final SuggestionProvider<ServerCommandSource> POSITION_SUGGESTIONS =
            (ctx, builder) -> {
                for (String pos : AdminModeMod.DATA_MANAGER.getPositions()) {
                    builder.suggest(pos);
                }
                return builder.buildFuture();
            };

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(
            literal("adminmode")
                .requires(src -> src.isExecutedByPlayer() &&
                        hasAnyAdminModePermission(src))

                // /adminmode enable
                .then(literal("enable")
                    .requires(src -> src.isExecutedByPlayer() &&
                            hasEnablePermission(src))
                    .executes(AdminModeCommand::executeEnable)
                )

                // /adminmode disable
                .then(literal("disable")
                    .requires(src -> src.isExecutedByPlayer() &&
                            hasDisablePermission(src))
                    .executes(AdminModeCommand::executeDisable)
                )

                // /adminmode add <ник> <должность>
                .then(literal("add")
                    .requires(src -> src.isExecutedByPlayer() &&
                            hasAnyAddPermission(src))
                    .then(argument("player", EntityArgumentType.player())
                        .then(argument("position", StringArgumentType.word())
                            .suggests(POSITION_SUGGESTIONS)
                            .executes(AdminModeCommand::executeAdd)
                        )
                    )
                )

                // /adminmode remove <ник> <должность>
                .then(literal("remove")
                    .requires(src -> src.isExecutedByPlayer() &&
                            hasAnyRemovePermission(src))
                    .then(argument("player", EntityArgumentType.player())
                        .then(argument("position", StringArgumentType.word())
                            .suggests(POSITION_SUGGESTIONS)
                            .executes(AdminModeCommand::executeRemove)
                        )
                    )
                )

                // /adminmode create <название>
                .then(literal("create")
                    .requires(src -> src.isExecutedByPlayer() &&
                            checkPerm(src, "adminmode.create"))
                    .then(argument("name", StringArgumentType.word())
                        .executes(AdminModeCommand::executeCreate)
                    )
                )

                // /adminmode delete <должность>
                .then(literal("delete")
                    .requires(src -> src.isExecutedByPlayer() &&
                            checkPerm(src, "adminmode.delete"))
                    .then(argument("position", StringArgumentType.word())
                        .suggests(POSITION_SUGGESTIONS)
                        .executes(AdminModeCommand::executeDelete)
                    )
                )

                // /adminmode log
                .then(literal("log")
                    .requires(src -> src.isExecutedByPlayer() &&
                            checkPerm(src, "adminmode.log"))
                    .executes(AdminModeCommand::executeLog)
                )

                // /adminmode list
                .then(literal("list")
                    .requires(src -> src.isExecutedByPlayer() &&
                            checkPerm(src, "adminmode.use"))
                    .executes(AdminModeCommand::executeList)
                )
        );
    }

    // ─── /adminmode enable ────────────────────────────────────────────────────

    private static int executeEnable(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = ctx.getSource().getPlayer();
        if (player == null) return 0;

        UUID uuid = player.getUuid();
        DataManager dm = AdminModeMod.DATA_MANAGER;
        SessionManager sm = AdminModeMod.SESSION_MANAGER;

        if (sm.isActive(uuid)) {
            player.sendMessage(Text.literal("§c[AdminMode] Админ-мод уже включён."), false);
            return 0;
        }

        Set<String> positions = dm.getPlayerPositions(uuid.toString());
        if (positions.isEmpty()) {
            player.sendMessage(Text.literal("§c[AdminMode] У вас нет ни одной должности."), false);
            return 0;
        }

        // Сохраняем позицию и инвентарь
        BlockPos pos = player.getBlockPos();
        ItemStack[] inv = SessionManager.captureInventory(player);
        List<String> grantedGroups = new ArrayList<>(positions);

        SessionManager.Session session = new SessionManager.Session(
                player.getWorld().getRegistryKey().getValue().toString(),
                pos,
                inv,
                grantedGroups
        );
        sm.startSession(uuid, session);

        // Выдаём LuckPerms группы
        for (String groupName : grantedGroups) {
            AdminModeMod.addGroupToPlayer(uuid, groupName);
        }

        // Запрещаем взаимодействие (обрабатывается в PlayerEventListener)
        // bypass-игроки не ограничиваются

        LogManager.logEnable(player.getName().getString(), uuid.toString(), grantedGroups);

        player.sendMessage(Text.literal("§a[AdminMode] Админ-мод включён. Должности: §e"
                + String.join(", ", grantedGroups)), false);
        return 1;
    }

    // ─── /adminmode disable ───────────────────────────────────────────────────

    private static int executeDisable(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = ctx.getSource().getPlayer();
        if (player == null) return 0;

        UUID uuid = player.getUuid();
        SessionManager sm = AdminModeMod.SESSION_MANAGER;

        if (!sm.isActive(uuid)) {
            player.sendMessage(Text.literal("§c[AdminMode] Админ-мод не включён."), false);
            return 0;
        }

        SessionManager.Session session = sm.getSession(uuid);

        // 1. Забираем LuckPerms группы
        for (String groupName : session.grantedGroups) {
            AdminModeMod.removeGroupFromPlayer(uuid, groupName);
        }

        // 2. Ставим gamemode survival
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(),
                "gamemode survival " + player.getName().getString()
        );

        // 3. Выключаем god, fly, vanish
        String name = player.getName().getString();
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(),
                "god disable " + name
        );
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(),
                "fly disable " + name
        );
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(),
                "vanish disable " + name
        );

        // 4. Восстанавливаем инвентарь
        SessionManager.restoreInventory(player, session.inventory);

        // 5. Телепортируем на позицию включения
        player.teleport(
                player.getServer().getWorld(
                        net.minecraft.registry.RegistryKey.of(
                                net.minecraft.registry.RegistryKeys.WORLD,
                                new net.minecraft.util.Identifier(session.worldKey)
                        )
                ),
                session.position.getX() + 0.5,
                session.position.getY(),
                session.position.getZ() + 0.5,
                player.getYaw(),
                player.getPitch()
        );

        // 6. Завершаем сессию (снимает ограничения)
        sm.endSession(uuid);

        LogManager.logDisable(player.getName().getString(), uuid.toString(), session.grantedGroups);

        player.sendMessage(Text.literal("§a[AdminMode] Админ-мод выключен. Вы возвращены на исходную позицию."), false);
        return 1;
    }

    // ─── /adminmode add <ник> <должность> ────────────────────────────────────

    private static int executeAdd(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity source = ctx.getSource().getPlayer();
        if (source == null) return 0;

        String positionName = StringArgumentType.getString(ctx, "position").toLowerCase();
        ServerPlayerEntity target;
        try {
            target = EntityArgumentType.getPlayer(ctx, "player");
        } catch (Exception e) {
            source.sendMessage(Text.literal("§c[AdminMode] Игрок не найден."), false);
            return 0;
        }

        // Проверяем пермишон adminmode.add.<должность>
        if (!checkPerm(ctx.getSource(), "adminmode.add." + positionName)) {
            source.sendMessage(Text.literal("§c[AdminMode] У вас нет права выдавать должность §e"
                    + positionName + "§c."), false);
            return 0;
        }

        DataManager dm = AdminModeMod.DATA_MANAGER;

        if (!dm.positionExists(positionName)) {
            source.sendMessage(Text.literal("§c[AdminMode] Должность §e" + positionName
                    + "§c не существует."), false);
            return 0;
        }

        boolean added = dm.addPlayerPosition(target.getUuid().toString(), positionName);
        if (!added) {
            source.sendMessage(Text.literal("§c[AdminMode] У игрока §e" + target.getName().getString()
                    + "§c уже есть должность §e" + positionName + "§c."), false);
            return 0;
        }

        // Выдаём пермишоны: adminmode.use + adminmode.<должность>
        AdminModeMod.grantPositionPermissions(target.getUuid(), positionName);

        source.sendMessage(Text.literal("§a[AdminMode] Игроку §e" + target.getName().getString()
                + "§a выдана должность §e" + positionName + "§a."), false);
        target.sendMessage(Text.literal("§a[AdminMode] Вам выдана должность §e" + positionName
                + "§a. Используйте §e/adminmode enable§a для входа в админ-мод."), false);
        return 1;
    }

    // ─── /adminmode remove <ник> <должность> ─────────────────────────────────

    private static int executeRemove(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity source = ctx.getSource().getPlayer();
        if (source == null) return 0;

        String positionName = StringArgumentType.getString(ctx, "position").toLowerCase();
        ServerPlayerEntity target;
        try {
            target = EntityArgumentType.getPlayer(ctx, "player");
        } catch (Exception e) {
            source.sendMessage(Text.literal("§c[AdminMode] Игрок не найден."), false);
            return 0;
        }

        // Проверяем пермишон adminmode.remove.<должность>
        if (!checkPerm(ctx.getSource(), "adminmode.remove." + positionName)) {
            source.sendMessage(Text.literal("§c[AdminMode] У вас нет права снимать должность §e"
                    + positionName + "§c."), false);
            return 0;
        }

        DataManager dm = AdminModeMod.DATA_MANAGER;

        boolean removed = dm.removePlayerPosition(target.getUuid().toString(), positionName);
        if (!removed) {
            source.sendMessage(Text.literal("§c[AdminMode] У игрока §e" + target.getName().getString()
                    + "§c нет должности §e" + positionName + "§c."), false);
            return 0;
        }

        // Забираем пермишоны. Если должностей больше нет — забираем и adminmode.use
        boolean hasOtherPositions = !dm.getPlayerPositions(target.getUuid().toString()).isEmpty();
        AdminModeMod.revokePositionPermissions(target.getUuid(), positionName, hasOtherPositions);

        // Если цель сейчас в админ-моде — принудительно выключаем
        SessionManager sm = AdminModeMod.SESSION_MANAGER;
        if (sm.isActive(target.getUuid())) {
            forceDisable(ctx, target);
            target.sendMessage(Text.literal("§c[AdminMode] Ваш админ-мод был принудительно выключен."), false);
        }

        source.sendMessage(Text.literal("§a[AdminMode] У игрока §e" + target.getName().getString()
                + "§a снята должность §e" + positionName + "§a."), false);
        target.sendMessage(Text.literal("§c[AdminMode] У вас снята должность §e" + positionName + "§c."), false);
        return 1;
    }

    // ─── /adminmode create <название> ────────────────────────────────────────

    private static int executeCreate(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = ctx.getSource().getPlayer();
        if (player == null) return 0;

        String name = StringArgumentType.getString(ctx, "name").toLowerCase();

        // Валидация: только буквы, цифры, подчёркивание
        if (!name.matches("[a-z0-9_]+")) {
            player.sendMessage(Text.literal("§c[AdminMode] Название должности может содержать только латинские буквы, цифры и '_'."), false);
            return 0;
        }

        DataManager dm = AdminModeMod.DATA_MANAGER;

        if (dm.positionExists(name)) {
            player.sendMessage(Text.literal("§c[AdminMode] Должность §e" + name + "§c уже существует."), false);
            return 0;
        }

        dm.createPosition(name);

        // Создаём группу в LuckPerms
        AdminModeMod.createLuckPermsGroup(name);

        player.sendMessage(Text.literal("§a[AdminMode] Должность §e" + name + "§a создана."), false);
        return 1;
    }

    // ─── /adminmode delete <должность> ───────────────────────────────────────

    private static int executeDelete(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = ctx.getSource().getPlayer();
        if (player == null) return 0;

        String name = StringArgumentType.getString(ctx, "position").toLowerCase();
        DataManager dm = AdminModeMod.DATA_MANAGER;

        if (!dm.positionExists(name)) {
            player.sendMessage(Text.literal("§c[AdminMode] Должность §e" + name + "§c не существует."), false);
            return 0;
        }

        dm.deletePosition(name);

        // Удаляем группу из LuckPerms
        AdminModeMod.deleteLuckPermsGroup(name);

        player.sendMessage(Text.literal("§a[AdminMode] Должность §e" + name + "§a удалена."), false);
        return 1;
    }

    // ─── /adminmode list ──────────────────────────────────────────────────────

    private static int executeList(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = ctx.getSource().getPlayer();
        if (player == null) return 0;

        DataManager dm = AdminModeMod.DATA_MANAGER;
        Set<String> positions = dm.getPositions();

        if (positions.isEmpty()) {
            player.sendMessage(Text.literal("§e[AdminMode] Должностей пока нет."), false);
            return 1;
        }

        player.sendMessage(Text.literal("§6[AdminMode] ══ Список должностей ══"), false);
        for (String pos : positions) {
            player.sendMessage(Text.literal("§e  • " + pos), false);
        }

        // Игроки с должностями
        Map<String, Set<String>> allPlayers = dm.getAllPlayerPositions();
        if (!allPlayers.isEmpty()) {
            player.sendMessage(Text.literal("§6[AdminMode] ══ Игроки с должностями ══"), false);
            for (Map.Entry<String, Set<String>> entry : allPlayers.entrySet()) {
                String uuidStr = entry.getKey();
                Set<String> playerPositions = entry.getValue();
                if (playerPositions.isEmpty()) continue;

                // Пытаемся получить ник по UUID
                String displayName = uuidStr;
                try {
                    ServerPlayerEntity online = ctx.getSource().getServer()
                            .getPlayerManager().getPlayer(UUID.fromString(uuidStr));
                    if (online != null) {
                        displayName = online.getName().getString();
                    } else {
                        // Оффлайн — пробуем через UserCache
                        var profile = ctx.getSource().getServer()
                                .getUserCache()
                                .getByUuid(UUID.fromString(uuidStr));
                        if (profile.isPresent()) {
                            displayName = profile.get().getName();
                        }
                    }
                } catch (Exception ignored) {}

                player.sendMessage(Text.literal("§b  " + displayName + " §7— §e"
                        + String.join(", ", playerPositions)), false);
            }
        }

        return 1;
    }

    // ─── /adminmode log ───────────────────────────────────────────────────────

    private static int executeLog(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = ctx.getSource().getPlayer();
        if (player == null) return 0;

        java.util.List<String> logs = LogManager.getRecentLogs(6);

        if (logs.isEmpty()) {
            player.sendMessage(Text.literal("§e[AdminMode] За последние 6 часов событий не было."), false);
            return 1;
        }

        player.sendMessage(Text.literal("§6[AdminMode] ══ Лог за последние 6 часов ══"), false);
        for (String line : logs) {
            // Раскрашиваем по типу события
            if (line.contains("ENABLE")) {
                player.sendMessage(Text.literal("§a" + line), false);
            } else if (line.contains("DISABLE")) {
                player.sendMessage(Text.literal("§c" + line), false);
            } else {
                player.sendMessage(Text.literal("§7" + line), false);
            }
        }
        return 1;
    }

    // ─── Вспомогательный принудительный disable ───────────────────────────────

    /**
     * Принудительно выключает админ-мод у игрока (используется при remove).
     * Повторяет логику executeDisable без проверки активности сессии.
     */
    private static void forceDisable(CommandContext<ServerCommandSource> ctx, ServerPlayerEntity player) {
        UUID uuid = player.getUuid();
        SessionManager sm = AdminModeMod.SESSION_MANAGER;
        SessionManager.Session session = sm.getSession(uuid);
        if (session == null) return;

        // Забираем LuckPerms группы
        for (String groupName : session.grantedGroups) {
            AdminModeMod.removeGroupFromPlayer(uuid, groupName);
        }

        // Gamemode survival
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(),
                "gamemode survival " + player.getName().getString()
        );

        String name = player.getName().getString();
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(), "god disable " + name);
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(), "fly disable " + name);
        ctx.getSource().getServer().getCommandManager().executeWithPrefix(
                ctx.getSource().getServer().getCommandSource(), "vanish disable " + name);

        // Восстанавливаем инвентарь
        SessionManager.restoreInventory(player, session.inventory);

        // Телепортируем на позицию включения
        player.teleport(
                player.getServer().getWorld(
                        net.minecraft.registry.RegistryKey.of(
                                net.minecraft.registry.RegistryKeys.WORLD,
                                new net.minecraft.util.Identifier(session.worldKey)
                        )
                ),
                session.position.getX() + 0.5,
                session.position.getY(),
                session.position.getZ() + 0.5,
                player.getYaw(),
                player.getPitch()
        );

        sm.endSession(uuid);
        LogManager.logDisable(player.getName().getString(), uuid.toString(), session.grantedGroups);
    }

    // ─── Проверки пермишонов ──────────────────────────────────────────────────

    private static boolean checkPerm(ServerCommandSource source, String permission) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) return false;
        return AdminModeMod.hasPermission(player, permission);
    }

    /** Есть ли хоть какой-то пермишон adminmode.* */
    private static boolean hasAnyAdminModePermission(ServerCommandSource source) {
        return checkPerm(source, "adminmode.use");
    }

    /** Пермишон на enable: adminmode.<любая должность игрока> */
    private static boolean hasEnablePermission(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) return false;
        // Проверяем что у игрока есть хоть одна должность И пермишон adminmode.<должность>
        Set<String> positions = AdminModeMod.DATA_MANAGER.getPlayerPositions(player.getUuid().toString());
        if (positions.isEmpty()) return false;
        for (String pos : positions) {
            if (AdminModeMod.hasPermission(player, "adminmode." + pos)) return true;
        }
        return false;
    }

    /** Пермишон на disable: adminmode.<любая должность игрока> */
    private static boolean hasDisablePermission(ServerCommandSource source) {
        return hasEnablePermission(source); // те же условия
    }

    /** Есть ли хоть один пермишон adminmode.add.* */
    private static boolean hasAnyAddPermission(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) return false;
        for (String pos : AdminModeMod.DATA_MANAGER.getPositions()) {
            if (AdminModeMod.hasPermission(player, "adminmode.add." + pos)) return true;
        }
        return false;
    }

    /** Есть ли хоть один пермишон adminmode.remove.* */
    private static boolean hasAnyRemovePermission(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) return false;
        for (String pos : AdminModeMod.DATA_MANAGER.getPositions()) {
            if (AdminModeMod.hasPermission(player, "adminmode.remove." + pos)) return true;
        }
        return false;
    }
}
