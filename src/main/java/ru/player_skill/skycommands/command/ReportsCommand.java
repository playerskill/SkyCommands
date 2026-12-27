package ru.player_skill.skycommands.command;

import org.bukkit.Bukkit;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import ru.player_skill.skycommands.SkyCommandsPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Команда /rep — алиас команд TigerReports.
 *
 * /rep block <player> <time>    -> выполняет commands.rep.block-command,
 *                                  затем commands.rep.block-command-2 (если задана)
 * /rep unblock <player> [time]  -> выполняет commands.rep.unblock-command,
 *                                  затем commands.rep.unblock-command-2 (если задана)
 *
 * <time> принимает форматы: 1m, 2h, 1d, 3w, 1y, 30s или просто число (секунды).
 * Перед подстановкой в конфиг-команды время переводится в секунды.
 *
 * В block время обязательно, в unblock — необязательно:
 *  - если время в unblock указано, оно проверяется тем же парсером;
 *  - если не указано, %time% в командах заменяется пустой строкой.
 *
 * Строгость аргументов:
 *  - block: ровно 3 аргумента, лишние или недостающие — ошибка invalid-usage;
 *  - unblock: достаточно ника, третий аргумент (время) опционален,
 *    аргументы после третьего игнорируются.
 *
 * Первая команда из конфига выполняется ОТ ИМЕНИ ИГРОКА —
 * чтобы TigerReports показал ник заглушившего в чате.
 *
 * Вторая команда (block-command-2 / unblock-command-2) выполняется
 * ОТ ИМЕНИ КОНСОЛИ — служебные команды вроде LuckPerms выполняются
 * с полными правами независимо от того, кто вызвал /rep.
 * Если второй команды нет в конфиге или она пустая — выполняется только первая.
 * Для основной команды отсутствие строки в конфиге — ошибка (warning в лог).
 *
 * Своих сообщений об успехе нет — ответ игроку отдаёт TigerReports.
 * Тумблер enabled, права и permission-required обрабатывает CommandRegistry
 * через базовый SkyCommand — здесь только разбор аргументов.
 */
public class ReportsCommand extends SkyCommand implements TabCompleter {

    /** Число + опциональная единица времени. Абракадабра отсекается этим паттерном. */
    private static final Pattern TIME_PATTERN = Pattern.compile("^(\\d+)([smhdwy])?$", Pattern.CASE_INSENSITIVE);

    /** Подсказки времени для третьего аргумента block и unblock. */
    private static final String[] TIME_SUGGESTIONS = {
            "30s", "10m", "1h", "1d", "1w", "1y"
    };

    private static final String SECTION = "commands.rep";

    private final SkyCommandsPlugin plugin;

    public ReportsCommand(SkyCommandsPlugin plugin) {
        super(plugin, "rep");
        this.plugin = plugin;
    }

    /**
     * Обновление настроек команды при /skycommands reload.
     * /rep читает конфиг напрямую при каждом вызове, поэтому
     * кэшировать здесь нечего — оставляем пустым.
     */
    @Override
    public void reloadCustom() {
    }

    /**
     * Право по умолчанию, если в конфиге не задано commands.rep.permission.
     */
    @Override
    public String defaultPermission() {
        return "skycommands.rep";
    }

    @Override
    public void execute(Player sender, String[] args) {
        // Чистим аргументы: реестр режет ввод по одному пробелу, и
        // лишний пробел в конце или двойные пробелы дают пустые элементы.
        // Без этой очистки "/rep unblock Nick " ломается на 3 аргумента.
        List<String> clean = new ArrayList<String>();
        for (String arg : args) {
            if (arg != null && !arg.trim().isEmpty()) {
                clean.add(arg.trim());
            }
        }
        args = clean.toArray(new String[clean.size()]);

        FileConfiguration config = plugin.getConfig();

        if (args.length == 0) {
            sendUsage(sender);
            return;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("block")) {
            // Строгий режим: ровно 3 аргумента
            if (args.length != 3) {
                sendUsage(sender);
                return;
            }

            long seconds = parseTimeToSeconds(args[2]);
            if (seconds <= 0L) {
                // Абракадабра вместо 1m/2d/1y — выводим сообщение с тем, что ввёл игрок
                String msg = config.getString(SECTION + ".invalid-time", "&cНеверное время: %input%.")
                        .replace("%input%", args[2]);
                sender.sendMessage(plugin.format(msg));
                return;
            }

            dispatchConfigCommands(sender,
                    new String[] { SECTION + ".block-command", SECTION + ".block-command-2" },
                    args[1], String.valueOf(seconds));
            return;
        }

        if (sub.equals("unblock")) {
            // Терпимый режим: нужен ник, время опционально, лишнее игнорируем
            if (args.length < 2) {
                sendUsage(sender);
                return;
            }

            String timeSeconds = null;

            // Время указано явно — проверяем его тем же парсером.
            // Если игрок написал время с ошибкой, сообщаем об этом
            // и команду не выполняем: подставлять мусор в конфиг-команды нельзя.
            if (args.length >= 3) {
                long seconds = parseTimeToSeconds(args[2]);
                if (seconds <= 0L) {
                    String msg = config.getString(SECTION + ".invalid-time", "&cНеверное время: %input%.")
                            .replace("%input%", args[2]);
                    sender.sendMessage(plugin.format(msg));
                    return;
                }
                timeSeconds = String.valueOf(seconds);
            }

            dispatchConfigCommands(sender,
                    new String[] { SECTION + ".unblock-command", SECTION + ".unblock-command-2" },
                    args[1], timeSeconds);
            return;
        }

        // Неизвестная подкоманда — тоже неправильное написание команды
        sendUsage(sender);
    }

    /**
     * Таб-комплитер:
     * 1-й аргумент  -> block / unblock
     * 2-й аргумент  -> ники игроков онлайн
     * 3-й аргумент  -> подсказки времени (для block и для unblock)
     * 4-й и дальше  -> ничего не предлагаем
     */
    @Override
    public List<String> onTabComplete(org.bukkit.command.CommandSender sender,
                                      org.bukkit.command.Command command,
                                      String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase();
            List<String> result = new ArrayList<String>();
            if ("block".startsWith(prefix)) {
                result.add("block");
            }
            if ("unblock".startsWith(prefix)) {
                result.add("unblock");
            }
            return result;
        }

        if (args.length == 2) {
            // Игроки онлайн, подходящие под введённый префикс
            String prefix = args[1].toLowerCase();
            List<String> result = new ArrayList<String>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase().startsWith(prefix)) {
                    result.add(online.getName());
                }
            }
            return result;
        }

        if (args.length == 3 && (args[0].equalsIgnoreCase("block") || args[0].equalsIgnoreCase("unblock"))) {
            String prefix = args[2].toLowerCase();
            List<String> result = new ArrayList<String>();
            for (String suggestion : TIME_SUGGESTIONS) {
                if (suggestion.startsWith(prefix)) {
                    result.add(suggestion);
                }
            }
            return result;
        }

        // Четвёртый аргумент и дальше — подсказок нет
        return new ArrayList<String>();
    }

    private void sendUsage(Player sender) {
        sender.sendMessage(plugin.format(
                plugin.getConfig().getString(SECTION + ".invalid-usage", "&cНеправильно написана команда.")));
    }

    /**
     * Переводит строку вида "2d", "1h", "1m", "1y", "1w", "30s" или просто "90" в секунды.
     * Возвращает -1, если строка не подходит под формат (буквы не из списка, число с мусором).
     */
    private long parseTimeToSeconds(String input) {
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
     * Подставляет %player% и %time% в команды из конфига и выполняет их по очереди:
     *  - configPaths[0] — от имени игрока (TigerReports проверит права
     *    и напишет в чат ник заглушившего);
     *  - configPaths[1] — от имени консоли (LuckPerms и прочие служебные
     *    команды не зависят от прав вызвавшего).
     *
     * timeSeconds может быть null (unblock без времени) — тогда %time%
     * заменяется пустой строкой, чтобы сырой плейсхолдер не уехал в команду.
     *
     * configPaths[0] — основная команда: если её нет в конфиге, пишем warning в лог,
     * игроку ничего не выводится.
     * configPaths[1] — дополнительная команда: если её нет или она пустая,
     * молча пропускаем — это нормальная ситуация для старых конфигов.
     */
    private void dispatchConfigCommands(Player sender, String[] configPaths, String player, String timeSeconds) {
        Logger log = plugin.getLogger();

        for (int i = 0; i < configPaths.length; i++) {
            String path = configPaths[i];
            String template = plugin.getConfig().getString(path);

            // Дополнительная команда необязательна: нет в конфиге или пустая — пропускаем
            if (i > 0 && (template == null || template.trim().isEmpty())) {
                continue;
            }

            if (template == null || template.trim().isEmpty()) {
                log.warning("Не задана команда в конфиге: " + path);
                continue;
            }

            String cmd = template.replace("%player%", player);
            cmd = cmd.replace("%time%", timeSeconds == null ? "" : timeSeconds);

            if (cmd.startsWith("/")) {
                cmd = cmd.substring(1);
            }

            if (i == 0) {
                // Основная команда — от имени игрока: TigerReports проверит его права
                // и напишет в чат ник заглушившего
                sender.performCommand(cmd);
            } else {
                // Вторая команда — от имени консоли
                runAsConsole(cmd);
            }
        }
    }

    /**
     * Выполняет команду от имени консоли сервера.
     * dispatchCommand нельзя звать из асинхронного потока, поэтому,
     * если мы не в основном потоке, переносим выполнение в него.
     */
    private void runAsConsole(final String cmd) {
        if (Bukkit.isPrimaryThread()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        } else {
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                }
            });
        }
    }
}
