package ru.player_skill.skycommands.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

import ru.player_skill.skycommands.SkyCommandsPlugin;

import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Команда /rep — алиас команд TigerReports.
 *
 * /rep block <player> <time>   -> выполняет commands.rep.block-command
 * /rep unblock <player>        -> выполняет commands.rep.unblock-command
 *
 * <time> пишется как <число><единица>: s, m, h, d, w, y (регистр не важен).
 * Перед подстановкой в конфиг-команду переводится в секунды.
 * Единицу можно опустить — тогда число считается секундами.
 *
 * Своих сообщений об успехе нет — ответ игроку отдаёт сама команда из конфига.
 */
public class ReportsCommand implements CommandExecutor {

    /** Число + опциональная единица времени. Абракадабра отсекается этим паттерном. */
    private static final Pattern TIME_PATTERN = Pattern.compile("^(\\d+)([smhdwy])?$", Pattern.CASE_INSENSITIVE);

    private static final String SECTION = "commands.rep";

    private final SkyCommandsPlugin plugin;

    public ReportsCommand(SkyCommandsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        FileConfiguration config = plugin.getConfig();

        // Тумблер: если выключено — не перехватываем (команда "не существует" для нас)
        if (!config.getBoolean(SECTION + ".enabled", false)) {
            return false;
        }

        // Права: своё сообщение или общее из messages.no-permission
        if (!sender.hasPermission(config.getString(SECTION + ".permission", "skycommands.rep"))) {
            String msg = config.getString(SECTION + ".permission-required", "");
            if (msg == null || msg.trim().isEmpty()) {
                msg = config.getString("messages.no-permission", "%prefix% &cУ вас нет прав.");
            }
            sender.sendMessage(color(msg));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(color(config.getString(SECTION + ".invalid-usage", "§cНеправильно написана команда.")));
            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("block")) {
            if (args.length != 3) {
                sender.sendMessage(color(config.getString(SECTION + ".invalid-usage", "§cНеправильно написана команда.")));
                return true;
            }

            long seconds = parseTimeToSeconds(args[2]);
            if (seconds <= 0L) {
                // Абракадабра вместо 1m/2d/1y — выводим сообщение с тем, что ввёл игрок
                String msg = config.getString(SECTION + ".invalid-time", "§cНеверное время: %input%.")
                        .replace("%input%", args[2]);
                sender.sendMessage(color(msg));
                return true;
            }

            dispatchConfigCommand(SECTION + ".block-command", args[1], String.valueOf(seconds));
            return true;
        }

        if (sub.equals("unblock")) {
            if (args.length != 2) {
                sender.sendMessage(color(config.getString(SECTION + ".invalid-usage", "§cНеправильно написана команда.")));
                return true;
            }

            dispatchConfigCommand(SECTION + ".unblock-command", args[1], null);
            return true;
        }

        // Неизвестная подкоманда — тоже неправильное написание команды
        sender.sendMessage(color(config.getString(SECTION + ".invalid-usage", "§cНеправильно написана команда.")));
        return true;
    }

    /**
     * Переводит строку вида "2d", "1h", "1m", "1y", "1w", "30s" или просто "90" в секунды.
     * Возвращает -1, если строка не подходит под формат (буквы не из списка, число с мусором).
     */
    public long parseTimeToSeconds(String input) {
        Matcher matcher = TIME_PATTERN.matcher(input.trim());
        if (!matcher.matches()) {
            return -1L;
        }

        long value;
        try {
            value = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ex) {
            return -1L;
        }

        if (value <= 0L) {
            return -1L;
        }

        String unit = matcher.group(2);
        if (unit == null) {
            return value; // без единицы — считаем секундами
        }

        switch (unit.toLowerCase()) {
            case "s": return value;
            case "m": return value * 60L;
            case "h": return value * 3600L;
            case "d": return value * 86400L;
            case "w": return value * 604800L;
            case "y": return value * 31536000L; // 365 дней
            default:  return -1L;
        }
    }

    /**
     * Подставляет %player% и %time% в команду из конфига и выполняет её от консоли.
     * timeSeconds может быть null (для unblock — там %time% не нужен).
     * Если строки в конфиге нет — пишет только в лог, игроку ничего не выводится.
     */
    private void dispatchConfigCommand(String configPath, String player, String timeSeconds) {
        String template = plugin.getConfig().getString(configPath);
        if (template == null || template.trim().isEmpty()) {
            Logger log = plugin.getLogger();
            log.warning("Не задана команда в конфиге: " + configPath);
            return;
        }

        String cmd = template.replace("%player%", player);
        if (timeSeconds != null) {
            cmd = cmd.replace("%time%", timeSeconds);
        }

        if (cmd.startsWith("/")) {
            cmd = cmd.substring(1);
        }

        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    /** Переводит &-коды в §-коды и заменяет %prefix%. */
    private String color(String raw) {
        if (raw == null) {
            return "";
        }
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        return raw.replace("%prefix%", prefix).replace('&', '§');
    }
}
