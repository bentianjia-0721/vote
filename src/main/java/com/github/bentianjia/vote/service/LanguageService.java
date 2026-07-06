package com.github.bentianjia.vote.service;

import com.github.bentianjia.vote.model.VoteStatus;
import com.github.bentianjia.vote.util.Text;
import com.github.bentianjia.vote.util.VoteException;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class LanguageService {
    private static final String FALLBACK_LANGUAGE = "en_us";

    private final PlaceholderService placeholderService;
    private final Map<String, Map<String, String>> messages = new HashMap<>();
    private final String defaultLanguage;
    private final boolean autoDetect;

    public LanguageService(JavaPlugin plugin, PlaceholderService placeholderService) {
        this.placeholderService = placeholderService;
        registerBuiltIns();
        this.defaultLanguage = resolveLanguage(plugin.getConfig().getString("language.default", "zh_cn"));
        this.autoDetect = plugin.getConfig().getBoolean("language.auto-detect", true);
    }

    public String text(CommandSender sender, String key, Object... replacements) {
        Player player = sender instanceof Player p ? p : null;
        return Text.color(placeholderService.apply(player, plain(sender, key, replacements)));
    }

    public String message(CommandSender sender, String key, Object... replacements) {
        return Text.prefix() + text(sender, key, replacements);
    }

    public void send(CommandSender sender, String key, Object... replacements) {
        sender.sendMessage(message(sender, key, replacements));
    }

    public void sendError(CommandSender sender, IllegalArgumentException ex) {
        if (ex instanceof VoteException voteException) {
            send(sender, voteException.key(), voteException.replacements());
            return;
        }
        Player player = sender instanceof Player p ? p : null;
        sender.sendMessage(Text.prefix() + Text.color("&c" + placeholderService.apply(player, ex.getMessage())));
    }

    public void broadcast(String key, Object... replacements) {
        Bukkit.getConsoleSender().sendMessage(message(Bukkit.getConsoleSender(), key, replacements));
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(message(player, key, replacements));
        }
    }

    public String plain(CommandSender sender, String key, Object... replacements) {
        return applyReplacements(lookup(languageFor(sender), key), replacements);
    }

    public String render(Player player, String text) {
        return Text.color(placeholderService.apply(player, text));
    }

    public List<String> wrap(Player player, String text, int maxChars, String colorPrefix) {
        List<String> lines = new ArrayList<>();
        String resolved = placeholderService.apply(player, text == null ? "" : text).replace("\r", "");
        if (resolved.isBlank()) {
            lines.add(Text.color(colorPrefix + plain(player, "common.none")));
            return lines;
        }
        for (String paragraph : resolved.split("\n")) {
            String rest = paragraph.trim();
            if (rest.isEmpty()) {
                lines.add("");
                continue;
            }
            while (rest.length() > maxChars) {
                lines.add(Text.color(colorPrefix + rest.substring(0, maxChars)));
                rest = rest.substring(maxChars);
            }
            lines.add(Text.color(colorPrefix + rest));
        }
        return lines;
    }

    public String status(CommandSender sender, VoteStatus status) {
        return switch (status) {
            case ACTIVE -> text(sender, "status.active");
            case PASSED -> text(sender, "status.passed");
            case EXPIRED -> text(sender, "status.expired");
        };
    }

    public String remaining(CommandSender sender, Long targetMillis) {
        if (targetMillis == null) {
            return plain(sender, "common.permanent");
        }
        long seconds = Math.max(0L, Duration.between(Instant.now(), Instant.ofEpochMilli(targetMillis)).getSeconds());
        long days = seconds / 86400;
        seconds %= 86400;
        long hours = seconds / 3600;
        seconds %= 3600;
        long minutes = seconds / 60;
        seconds %= 60;
        if (days > 0) {
            return plain(sender, "time.days-hours", "days", days, "hours", hours);
        }
        if (hours > 0) {
            return plain(sender, "time.hours-minutes", "hours", hours, "minutes", minutes);
        }
        if (minutes > 0) {
            return plain(sender, "time.minutes-seconds", "minutes", minutes, "seconds", seconds);
        }
        return plain(sender, "time.seconds", "seconds", seconds);
    }

    private String languageFor(CommandSender sender) {
        if (autoDetect && sender instanceof Player player) {
            return resolveLanguage(player.getLocale());
        }
        return defaultLanguage;
    }

    private String resolveLanguage(String raw) {
        String normalized = raw == null ? "" : raw.toLowerCase(Locale.ROOT).replace('-', '_');
        if (messages.containsKey(normalized)) {
            return normalized;
        }
        String root = normalized.contains("_") ? normalized.substring(0, normalized.indexOf('_')) : normalized;
        return switch (root) {
            case "zh" -> "zh_cn";
            case "es" -> "es_es";
            case "fr" -> "fr_fr";
            case "ru" -> "ru_ru";
            case "ar" -> "ar_sa";
            case "en" -> "en_us";
            default -> messages.containsKey(defaultLanguage) ? defaultLanguage : FALLBACK_LANGUAGE;
        };
    }

    private String lookup(String language, String key) {
        Map<String, String> selected = messages.get(language);
        if (selected != null && selected.containsKey(key)) {
            return selected.get(key);
        }
        Map<String, String> fallback = messages.get(FALLBACK_LANGUAGE);
        return fallback == null ? key : fallback.getOrDefault(key, key);
    }

    private String applyReplacements(String text, Object... replacements) {
        String result = text;
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            result = result.replace("{" + replacements[i] + "}", String.valueOf(replacements[i + 1]));
        }
        return result;
    }

    private void register(String language, String[][] entries) {
        Map<String, String> map = new HashMap<>();
        for (String[] entry : entries) {
            map.put(entry[0], entry[1]);
        }
        messages.put(language, map);
    }

    private void registerBuiltIns() {
        register("en_us", new String[][]{
                {"common.none", "None"},
                {"common.permanent", "Permanent"},
                {"status.active", "Active"},
                {"status.passed", "Passed"},
                {"status.expired", "Expired"},
                {"choice.support", "support"},
                {"choice.oppose", "oppose"},
                {"time.days-hours", "{days}d {hours}h"},
                {"time.hours-minutes", "{hours}h {minutes}m"},
                {"time.minutes-seconds", "{minutes}m {seconds}s"},
                {"time.seconds", "{seconds}s"},
                {"error.no-vote-permission", "&cYou do not have permission to vote."},
                {"error.unknown-subcommand", "&cUnknown subcommand. Use &f/vote &cto open the menu, or &f/vote accept/reject <title-or-id>&c."},
                {"error.console-use-list", "&cConsole should use /vote list."},
                {"error.console-cannot-vote", "&cConsole cannot cast votes."},
                {"error.action-permission", "&cYou do not have this vote action permission: &f{permission}"},
                {"error.admin-required", "&cThis action requires OP level >= 2 or vote.admin."},
                {"error.vote-missing", "&cThis vote no longer exists."},
                {"error.find-unique", "&cCould not find a unique vote: &f{target}&c. Use &f/vote list &cto view IDs."},
                {"error.no-active-votes", "&cThere are no active votes."},
                {"error.multiple-active-votes", "&cThere are multiple active votes. Use /vote accept <title-or-id> or /vote reject <title-or-id>."},
                {"error.active-title-exists", "&cAn active vote with this title already exists: &f{summary}"},
                {"error.vote-ended", "&cThis vote has ended and can no longer be voted on."},
                {"error.vote-expired", "&cThis vote has already expired."},
                {"error.edit-empty", "&cPlease edit at least one field: summary, details, command, timeout, or amount."},
                {"error.remove-usage", "&cUsage: /vote remove <title-or-id>"},
                {"error.no-pending-removal", "&cThere is no pending removal to confirm."},
                {"error.removal-timeout", "&cThe removal confirmation timed out. Run /vote remove again."},
                {"error.delete-missing", "&cThe vote to delete no longer exists."},
                {"error.summary-empty", "&cTitle cannot be empty."},
                {"error.details-empty", "&cDetails cannot be empty."},
                {"usage.create", "&cUsage: /vote create summary:<title> details:<details> [command:<command;command>] [timeout:<time|none>] amount:<ratio|countp|all>"},
                {"usage.edit", "&cUsage: /vote edit <title-or-id> [summary:<new-title>] [details:<new-details>] [command:<command;command|none>] [timeout:<time|none>] [amount:<ratio|countp|all>]"},
                {"error.edit-fields-required", "&cPlease specify fields to edit, such as summary:new title or command:none."},
                {"error.edit-target-missing", "&cMissing title or ID to edit."},
                {"error.duplicate-field", "&cDuplicate field: &f{field}"},
                {"error.field-marker-missing", "&cMissing field marker. Use summary:, details:, command:, timeout:, or amount:."},
                {"error.field-value-empty", "&cThe content after {field} cannot be empty."},
                {"error.required-field", "&cMissing required field: &f{field}"},
                {"error.threshold-positive-fraction", "&cNumerator and denominator must be greater than 0."},
                {"error.threshold-proper-fraction", "&cThe ratio must be a proper fraction, such as 1/2 or 2/3. Use all for everyone."},
                {"error.threshold-count-positive", "&cFixed vote count must be greater than 0."},
                {"error.threshold-missing", "&cMissing approval condition."},
                {"error.threshold-count-format", "&cFixed vote count example: 10p."},
                {"error.threshold-format", "&cApproval condition must be a proper fraction like 1/2, a fixed count like 10p, or all."},
                {"error.threshold-numbers", "&cRatio numerator and denominator must be integers, such as 1/2."},
                {"error.timeout-missing", "&cMissing timeout value."},
                {"error.timeout-unrecognized", "&cCould not parse timeout: &f{value}"},
                {"error.timeout-positive", "&cTimeout must be greater than 0."},
                {"error.timeout-format", "&cTimeout examples: 30m, 1.5h, 2d, 1mo."},
                {"error.timeout-unit", "&cUnknown time unit: &f{unit}"},
                {"command.cast.support", "&aSupport vote cast: &f{summary}"},
                {"command.cast.oppose", "&cOppose vote cast: &f{summary}"},
                {"command.created", "&aVote created: &f{summary} &7ID: {id}"},
                {"command.edited", "&aVote updated: &f{summary}"},
                {"command.removed", "&aVote removed: &f{summary}"},
                {"command.list.header", "&eVote list, &f{count} &eitems:"},
                {"command.list.item", "&7- &b{id} &f{summary} &8[{status}&8] &aSupport {support}/{required} &cOppose {oppose} &7Condition {threshold}"},
                {"command.list.command", "  &8Commands: &7{commands}"},
                {"removal.request", "&eConfirm deleting vote &f{summary}&e by running &b/vote confirm &ewithin 30 seconds."},
                {"wizard.create.start", "&eStarted vote creation. Type &ccancel &eor &c取消 &eto exit."},
                {"wizard.edit.prompt", "&eEnter {label}. Type &ccancel &eor &c取消 &eto exit."},
                {"wizard.edit.summary", "new title"},
                {"wizard.edit.details", "new details"},
                {"wizard.edit.commands", "new pass commands, without /, separated by ;, or none to clear"},
                {"wizard.cancelled", "&7Cancelled."},
                {"wizard.create.done", "&aCreated: &f{summary}"},
                {"wizard.edit.done", "&aUpdated vote: &f{summary}"},
                {"wizard.prompt.summary", "&eEnter vote title/topic:"},
                {"wizard.prompt.details", "&eEnter details:"},
                {"wizard.prompt.commands", "&eEnter console commands after passing, without &f/&e, separated by &f; &e; enter &fnone &eto skip:"},
                {"wizard.prompt.timeout", "&eEnter timeout, such as &f30m&e, &f1.5h&e, &f2d&e; enter &fnone &efor no automatic expiry:"},
                {"wizard.prompt.threshold", "&eEnter amount condition, such as &f1/2&e, &f10p&e, or &fall&e:"},
                {"broadcast.vote-created", "&eOperator &f{creator} &epublished vote &b{summary}&e. Open /vote to view it."},
                {"broadcast.vote-passed", "&aVote passed: &f{summary} &7({support}/{required})"},
                {"broadcast.vote-expired", "&7Vote expired: &f{summary}"},
                {"menu.title.list", "&8Vote &7List"},
                {"menu.title.detail", "&8Vote &7Details"},
                {"menu.no-votes.name", "&eNo votes"},
                {"menu.no-votes.lore", "&7Admins can click the anvil below to create one."},
                {"menu.previous.name", "&aPrevious page"},
                {"menu.previous.lore", "&7Page {page}"},
                {"menu.next.name", "&aNext page"},
                {"menu.next.lore", "&7Page {page}"},
                {"menu.create.name", "&bCreate vote"},
                {"menu.create.lore", "&7Click and fill the content in chat."},
                {"menu.admin.name", "&eAdmin view"},
                {"menu.admin.lore", "&7Vote details show pass commands."},
                {"menu.close.name", "&cClose"},
                {"menu.online.name", "&fReal online players"},
                {"menu.online.lore", "&7Currently counted: {count}"},
                {"menu.support.name", "&aSupport"},
                {"menu.oppose.name", "&cOppose"},
                {"menu.back.name", "&eBack to list"},
                {"menu.edit-summary.name", "&bEdit title"},
                {"menu.edit-summary.lore", "&7Click and type a new title in chat."},
                {"menu.edit-details.name", "&bEdit details"},
                {"menu.edit-details.lore", "&7Click and type new details in chat."},
                {"menu.edit-commands.name", "&bEdit commands"},
                {"menu.edit-commands.lore", "&7Click and type new commands in chat."},
                {"menu.delete.name", "&cDelete vote"},
                {"menu.delete.lore", "&7Clicking still requires /vote confirm."},
                {"menu.vote-item.status", "&7Status: &f{status}"},
                {"menu.vote-item.id", "&7ID: &8{id}"},
                {"menu.vote-item.support", "&aSupport: &f{support}&7/&f{required}"},
                {"menu.vote-item.oppose", "&cOppose: &f{oppose}"},
                {"menu.vote-item.threshold", "&7Condition: &f{threshold}"},
                {"menu.vote-item.remaining", "&7Remaining: &f{remaining}"},
                {"menu.vote-item.click", "&8Click to view details"},
                {"menu.vote-item.commands", "&8Pass commands: &7{commands}"},
                {"menu.status.creator", "&7Creator: &f{creator}"},
                {"menu.status.created", "&7Created: &f{time}"},
                {"menu.status.expires", "&7Expires: &f{time}"},
                {"menu.detail.hover", "&8Hover to read, click to send to your chat."},
                {"menu.detail.commands-header", "&8Commands after passing:"},
                {"menu.vote-ended", "&7Vote has ended."},
                {"menu.vote-denied", "&cYou do not have this action permission."},
                {"menu.vote-click", "&7Click to cast a {choice} vote."},
                {"menu.vote-current", "&eYou currently selected this option."},
                {"menu.vote-overwrite", "&7Clicking will replace your previous choice."},
                {"detail.chat.title", "&eVote: &f{summary}"},
                {"detail.chat.stats", "&7Status: &f{status} &7Support: &a{support}&7/&f{required} &7Oppose: &c{oppose}"},
                {"detail.chat.commands", "&8Pass commands: &7{commands}"}
        });
        register("zh_cn", new String[][]{
                {"common.none", "无"},
                {"common.permanent", "永久"},
                {"status.active", "进行中"},
                {"status.passed", "已通过"},
                {"status.expired", "已截止"},
                {"choice.support", "赞成"},
                {"choice.oppose", "反对"},
                {"time.days-hours", "{days}天 {hours}小时"},
                {"time.hours-minutes", "{hours}小时 {minutes}分钟"},
                {"time.minutes-seconds", "{minutes}分钟 {seconds}秒"},
                {"time.seconds", "{seconds}秒"},
                {"error.no-vote-permission", "&c你没有投票权限。"},
                {"error.unknown-subcommand", "&c未知子命令。输入 &f/vote &c打开菜单，或使用 &f/vote accept/reject <标题或ID>&c。"},
                {"error.console-use-list", "&c控制台请使用 /vote list。"},
                {"error.console-cannot-vote", "&c控制台不能参与投票。"},
                {"error.action-permission", "&c你没有这个投票操作权限：&f{permission}"},
                {"error.admin-required", "&c这个操作需要 OP 等级 >= 2 或 vote.admin 权限。"},
                {"error.vote-missing", "&c这个投票已经不存在。"},
                {"error.find-unique", "&c找不到唯一投票：&f{target}&c。请使用 &f/vote list &c查看 ID。"},
                {"error.no-active-votes", "&c当前没有进行中的投票。"},
                {"error.multiple-active-votes", "&c当前有多个投票，请使用 /vote accept <标题或ID> 或 /vote reject <标题或ID>。"},
                {"error.active-title-exists", "&c已经存在同名进行中投票：&f{summary}"},
                {"error.vote-ended", "&c这个投票已经结束，不能继续投票。"},
                {"error.vote-expired", "&c这个投票已经超时截止。"},
                {"error.edit-empty", "&c请至少修改 summary、details、command、timeout 或 amount 一项。"},
                {"error.remove-usage", "&c用法：/vote remove <标题或ID>"},
                {"error.no-pending-removal", "&c没有待确认的删除操作。"},
                {"error.removal-timeout", "&c删除确认已超时，请重新输入 /vote remove。"},
                {"error.delete-missing", "&c待删除的投票已经不存在。"},
                {"error.summary-empty", "&c标题不能为空。"},
                {"error.details-empty", "&c详细内容不能为空。"},
                {"usage.create", "&c用法：/vote create summary:<标题> details:<详细内容> [command:<命令;命令>] [timeout:<时间|none>] amount:<比例|票数p|all>"},
                {"usage.edit", "&c用法：/vote edit <标题或ID> [summary:<新标题>] [details:<新内容>] [command:<命令;命令|none>] [timeout:<时间|none>] [amount:<比例|票数p|all>]"},
                {"error.edit-fields-required", "&c请指定要编辑的字段，例如 summary:新标题、command:none。"},
                {"error.edit-target-missing", "&c缺少要编辑的标题或 ID。"},
                {"error.duplicate-field", "&c字段重复：&f{field}"},
                {"error.field-marker-missing", "&c缺少字段引导。请使用 summary:、details:、command:、timeout:、amount:。"},
                {"error.field-value-empty", "&c{field} 后面的内容不能为空。"},
                {"error.required-field", "&c缺少必填字段：&f{field}"},
                {"error.threshold-positive-fraction", "&c分子和分母必须大于 0。"},
                {"error.threshold-proper-fraction", "&c比例必须是真分数，例如 1/2、2/3；全部通过请写 all。"},
                {"error.threshold-count-positive", "&c固定票数必须大于 0。"},
                {"error.threshold-missing", "&c缺少通过条件。"},
                {"error.threshold-count-format", "&c固定票数格式示例：10p。"},
                {"error.threshold-format", "&c通过条件必须写成真分数 1/2、固定票数 10p，或 all。"},
                {"error.threshold-numbers", "&c比例只能包含整数分子和分母，例如 1/2。"},
                {"error.timeout-missing", "&c缺少超时时间。"},
                {"error.timeout-unrecognized", "&c无法识别超时时间：&f{value}"},
                {"error.timeout-positive", "&c超时时间必须大于 0。"},
                {"error.timeout-format", "&c超时时间格式示例：30m、1.5h、2d、1mo。"},
                {"error.timeout-unit", "&c未知时间单位：&f{unit}"},
                {"command.cast.support", "&a已投赞成：&f{summary}"},
                {"command.cast.oppose", "&c已投反对：&f{summary}"},
                {"command.created", "&a已创建投票：&f{summary} &7ID: {id}"},
                {"command.edited", "&a已编辑投票：&f{summary}"},
                {"command.removed", "&a已删除投票：&f{summary}"},
                {"command.list.header", "&e投票列表，共 &f{count} &e项："},
                {"command.list.item", "&7- &b{id} &f{summary} &8[{status}&8] &a赞成 {support}/{required} &c反对 {oppose} &7条件 {threshold}"},
                {"command.list.command", "  &8命令: &7{commands}"},
                {"removal.request", "&e确认删除投票 &f{summary}&e？请在 30 秒内输入 &b/vote confirm&e。"},
                {"wizard.create.start", "&e开始创建投票。输入 &ccancel &e或 &c取消 &e可退出。"},
                {"wizard.edit.prompt", "&e请输入{label}。输入 &ccancel &e或 &c取消 &e可退出。"},
                {"wizard.edit.summary", "新标题"},
                {"wizard.edit.details", "新详细内容"},
                {"wizard.edit.commands", "新通过命令，不用加 /，用 ; 分隔，输入 none 清空"},
                {"wizard.cancelled", "&7已取消。"},
                {"wizard.create.done", "&a创建完成：&f{summary}"},
                {"wizard.edit.done", "&a已更新投票：&f{summary}"},
                {"wizard.prompt.summary", "&e请输入投票标题/主题："},
                {"wizard.prompt.details", "&e请输入详细内容："},
                {"wizard.prompt.commands", "&e请输入通过后由控制台执行的命令，不用加 &f/&e，用 &f; &e分隔；输入 &fnone &e跳过："},
                {"wizard.prompt.timeout", "&e请输入截止时间，例如 &f30m&e、&f1.5h&e、&f2d&e；输入 &fnone &e表示不自动截止："},
                {"wizard.prompt.threshold", "&e请输入 amount 通过条件，例如 &f1/2&e、&f10p&e，或 &fall&e："},
                {"broadcast.vote-created", "&e操作员 &f{creator} &e发布了投票：&b{summary}&e，请打开 /vote 菜单查看。"},
                {"broadcast.vote-passed", "&a投票已通过：&f{summary} &7({support}/{required})"},
                {"broadcast.vote-expired", "&7投票已截止：&f{summary}"},
                {"menu.title.list", "&8投票 &7列表"},
                {"menu.title.detail", "&8投票 &7详情"},
                {"menu.no-votes.name", "&e暂无投票"},
                {"menu.no-votes.lore", "&7管理员可点击下方铁砧新建。"},
                {"menu.previous.name", "&a上一页"},
                {"menu.previous.lore", "&7第 {page} 页"},
                {"menu.next.name", "&a下一页"},
                {"menu.next.lore", "&7第 {page} 页"},
                {"menu.create.name", "&b新建投票"},
                {"menu.create.lore", "&7点击后在聊天中填写内容。"},
                {"menu.admin.name", "&e管理员视图"},
                {"menu.admin.lore", "&7投票详情中会显示通过命令。"},
                {"menu.close.name", "&c关闭"},
                {"menu.online.name", "&f在线真实玩家"},
                {"menu.online.lore", "&7当前计入人数: {count}"},
                {"menu.support.name", "&a赞成"},
                {"menu.oppose.name", "&c反对"},
                {"menu.back.name", "&e返回列表"},
                {"menu.edit-summary.name", "&b编辑标题"},
                {"menu.edit-summary.lore", "&7点击后在聊天输入新标题。"},
                {"menu.edit-details.name", "&b编辑详情"},
                {"menu.edit-details.lore", "&7点击后在聊天输入新内容。"},
                {"menu.edit-commands.name", "&b编辑命令"},
                {"menu.edit-commands.lore", "&7点击后在聊天输入新命令。"},
                {"menu.delete.name", "&c删除投票"},
                {"menu.delete.lore", "&7点击后仍需 /vote confirm 确认。"},
                {"menu.vote-item.status", "&7状态: &f{status}"},
                {"menu.vote-item.id", "&7ID: &8{id}"},
                {"menu.vote-item.support", "&a赞成: &f{support}&7/&f{required}"},
                {"menu.vote-item.oppose", "&c反对: &f{oppose}"},
                {"menu.vote-item.threshold", "&7条件: &f{threshold}"},
                {"menu.vote-item.remaining", "&7剩余: &f{remaining}"},
                {"menu.vote-item.click", "&8点击查看详情"},
                {"menu.vote-item.commands", "&8通过命令: &7{commands}"},
                {"menu.status.creator", "&7创建者: &f{creator}"},
                {"menu.status.created", "&7创建时间: &f{time}"},
                {"menu.status.expires", "&7截止: &f{time}"},
                {"menu.detail.hover", "&8悬浮查看，点击发送到你的聊天栏。"},
                {"menu.detail.commands-header", "&8通过后执行命令："},
                {"menu.vote-ended", "&7投票已结束。"},
                {"menu.vote-denied", "&c你没有这个操作权限。"},
                {"menu.vote-click", "&7点击投{choice}票。"},
                {"menu.vote-current", "&e你当前选择了这一项。"},
                {"menu.vote-overwrite", "&7点击后会覆盖你之前的选择。"},
                {"detail.chat.title", "&e投票：&f{summary}"},
                {"detail.chat.stats", "&7状态: &f{status} &7赞成: &a{support}&7/&f{required} &7反对: &c{oppose}"},
                {"detail.chat.commands", "&8通过命令: &7{commands}"}
        });
        copyLanguage("en_us", "es_es", new String[][]{
                {"common.none", "Ninguno"}, {"common.permanent", "Permanente"}, {"status.active", "En curso"}, {"status.passed", "Aprobada"}, {"status.expired", "Cerrada"}, {"choice.support", "a favor"}, {"choice.oppose", "en contra"},
                {"error.no-vote-permission", "&cNo tienes permiso para votar."}, {"error.console-use-list", "&cLa consola debe usar /vote list."}, {"error.console-cannot-vote", "&cLa consola no puede votar."}, {"error.admin-required", "&cEsta acción requiere OP nivel >= 2 o vote.admin."},
                {"broadcast.vote-created", "&eEl operador &f{creator} &epublicó la votación &b{summary}&e. Abre /vote para verla."}, {"broadcast.vote-passed", "&aVotación aprobada: &f{summary} &7({support}/{required})"}, {"broadcast.vote-expired", "&7Votación cerrada: &f{summary}"},
                {"menu.title.list", "&8Votación &7Lista"}, {"menu.title.detail", "&8Votación &7Detalles"}, {"menu.no-votes.name", "&eNo hay votaciones"}, {"menu.no-votes.lore", "&7Los admins pueden crear una con el yunque."}, {"menu.previous.name", "&aPágina anterior"}, {"menu.next.name", "&aPágina siguiente"}, {"menu.create.name", "&bCrear votación"}, {"menu.admin.name", "&eVista de admin"}, {"menu.close.name", "&cCerrar"}, {"menu.online.name", "&fJugadores reales en línea"}, {"menu.support.name", "&aA favor"}, {"menu.oppose.name", "&cEn contra"}, {"menu.back.name", "&eVolver a la lista"},
                {"menu.vote-item.status", "&7Estado: &f{status}"}, {"menu.vote-item.support", "&aA favor: &f{support}&7/&f{required}"}, {"menu.vote-item.oppose", "&cEn contra: &f{oppose}"}, {"menu.vote-item.threshold", "&7Condición: &f{threshold}"}, {"menu.vote-item.remaining", "&7Restante: &f{remaining}"}, {"menu.vote-item.click", "&8Clic para ver detalles"}, {"menu.vote-ended", "&7La votación terminó."}, {"menu.vote-denied", "&cNo tienes permiso para esta acción."}, {"menu.vote-click", "&7Clic para votar {choice}."},
                {"command.cast.support", "&aVoto a favor registrado: &f{summary}"}, {"command.cast.oppose", "&cVoto en contra registrado: &f{summary}"}, {"command.created", "&aVotación creada: &f{summary} &7ID: {id}"}, {"command.edited", "&aVotación actualizada: &f{summary}"}, {"command.removed", "&aVotación eliminada: &f{summary}"}, {"command.list.header", "&eLista de votaciones, &f{count} &eelementos:"},
                {"wizard.cancelled", "&7Cancelado."}, {"wizard.create.done", "&aCreada: &f{summary}"}, {"wizard.edit.done", "&aVotación actualizada: &f{summary}"}
        });
        copyLanguage("en_us", "fr_fr", new String[][]{
                {"common.none", "Aucun"}, {"common.permanent", "Permanent"}, {"status.active", "En cours"}, {"status.passed", "Accepté"}, {"status.expired", "Clôturé"}, {"choice.support", "pour"}, {"choice.oppose", "contre"},
                {"error.no-vote-permission", "&cVous n'avez pas la permission de voter."}, {"error.console-use-list", "&cLa console doit utiliser /vote list."}, {"error.console-cannot-vote", "&cLa console ne peut pas voter."}, {"error.admin-required", "&cCette action nécessite OP niveau >= 2 ou vote.admin."},
                {"broadcast.vote-created", "&eL'opérateur &f{creator} &ea publié le vote &b{summary}&e. Ouvrez /vote pour le voir."}, {"broadcast.vote-passed", "&aVote accepté : &f{summary} &7({support}/{required})"}, {"broadcast.vote-expired", "&7Vote clôturé : &f{summary}"},
                {"menu.title.list", "&8Vote &7Liste"}, {"menu.title.detail", "&8Vote &7Détails"}, {"menu.no-votes.name", "&eAucun vote"}, {"menu.no-votes.lore", "&7Les admins peuvent en créer un avec l'enclume."}, {"menu.previous.name", "&aPage précédente"}, {"menu.next.name", "&aPage suivante"}, {"menu.create.name", "&bCréer un vote"}, {"menu.admin.name", "&eVue admin"}, {"menu.close.name", "&cFermer"}, {"menu.online.name", "&fVrais joueurs en ligne"}, {"menu.support.name", "&aPour"}, {"menu.oppose.name", "&cContre"}, {"menu.back.name", "&eRetour à la liste"},
                {"menu.vote-item.status", "&7État : &f{status}"}, {"menu.vote-item.support", "&aPour : &f{support}&7/&f{required}"}, {"menu.vote-item.oppose", "&cContre : &f{oppose}"}, {"menu.vote-item.threshold", "&7Condition : &f{threshold}"}, {"menu.vote-item.remaining", "&7Restant : &f{remaining}"}, {"menu.vote-item.click", "&8Cliquez pour voir les détails"}, {"menu.vote-ended", "&7Le vote est terminé."}, {"menu.vote-denied", "&cVous n'avez pas cette permission."}, {"menu.vote-click", "&7Cliquez pour voter {choice}."},
                {"command.cast.support", "&aVote pour enregistré : &f{summary}"}, {"command.cast.oppose", "&cVote contre enregistré : &f{summary}"}, {"command.created", "&aVote créé : &f{summary} &7ID : {id}"}, {"command.edited", "&aVote mis à jour : &f{summary}"}, {"command.removed", "&aVote supprimé : &f{summary}"}, {"command.list.header", "&eListe des votes, &f{count} &eéléments :"},
                {"wizard.cancelled", "&7Annulé."}, {"wizard.create.done", "&aCréé : &f{summary}"}, {"wizard.edit.done", "&aVote mis à jour : &f{summary}"}
        });
        copyLanguage("en_us", "ru_ru", new String[][]{
                {"common.none", "Нет"}, {"common.permanent", "Навсегда"}, {"status.active", "Идет"}, {"status.passed", "Принято"}, {"status.expired", "Закрыто"}, {"choice.support", "за"}, {"choice.oppose", "против"},
                {"error.no-vote-permission", "&cУ вас нет права голосовать."}, {"error.console-use-list", "&cКонсоли следует использовать /vote list."}, {"error.console-cannot-vote", "&cКонсоль не может голосовать."}, {"error.admin-required", "&cДля этого нужен OP уровень >= 2 или vote.admin."},
                {"broadcast.vote-created", "&eОператор &f{creator} &eсоздал голосование &b{summary}&e. Откройте /vote."}, {"broadcast.vote-passed", "&aГолосование принято: &f{summary} &7({support}/{required})"}, {"broadcast.vote-expired", "&7Голосование закрыто: &f{summary}"},
                {"menu.title.list", "&8Голосования &7Список"}, {"menu.title.detail", "&8Голосование &7Детали"}, {"menu.no-votes.name", "&eНет голосований"}, {"menu.no-votes.lore", "&7Администраторы могут создать через наковальню."}, {"menu.previous.name", "&aПредыдущая страница"}, {"menu.next.name", "&aСледующая страница"}, {"menu.create.name", "&bСоздать голосование"}, {"menu.admin.name", "&eВид администратора"}, {"menu.close.name", "&cЗакрыть"}, {"menu.online.name", "&fРеальные игроки онлайн"}, {"menu.support.name", "&aЗа"}, {"menu.oppose.name", "&cПротив"}, {"menu.back.name", "&eНазад к списку"},
                {"menu.vote-item.status", "&7Статус: &f{status}"}, {"menu.vote-item.support", "&aЗа: &f{support}&7/&f{required}"}, {"menu.vote-item.oppose", "&cПротив: &f{oppose}"}, {"menu.vote-item.threshold", "&7Условие: &f{threshold}"}, {"menu.vote-item.remaining", "&7Осталось: &f{remaining}"}, {"menu.vote-item.click", "&8Нажмите для деталей"}, {"menu.vote-ended", "&7Голосование завершено."}, {"menu.vote-denied", "&cУ вас нет права на это действие."}, {"menu.vote-click", "&7Нажмите, чтобы проголосовать {choice}."},
                {"command.cast.support", "&aГолос за принят: &f{summary}"}, {"command.cast.oppose", "&cГолос против принят: &f{summary}"}, {"command.created", "&aГолосование создано: &f{summary} &7ID: {id}"}, {"command.edited", "&aГолосование обновлено: &f{summary}"}, {"command.removed", "&aГолосование удалено: &f{summary}"}, {"command.list.header", "&eСписок голосований, &f{count} &eшт.:"},
                {"wizard.cancelled", "&7Отменено."}, {"wizard.create.done", "&aСоздано: &f{summary}"}, {"wizard.edit.done", "&aГолосование обновлено: &f{summary}"}
        });
        copyLanguage("en_us", "ar_sa", new String[][]{
                {"common.none", "لا يوجد"}, {"common.permanent", "دائم"}, {"status.active", "نشط"}, {"status.passed", "تم القبول"}, {"status.expired", "منتهي"}, {"choice.support", "موافق"}, {"choice.oppose", "رافض"},
                {"error.no-vote-permission", "&cليس لديك صلاحية التصويت."}, {"error.console-use-list", "&cعلى الكونسول استخدام /vote list."}, {"error.console-cannot-vote", "&cلا يمكن للكونسول التصويت."}, {"error.admin-required", "&cيتطلب هذا الإجراء OP مستوى >= 2 أو vote.admin."},
                {"broadcast.vote-created", "&eالمشغل &f{creator} &eنشر التصويت &b{summary}&e. افتح /vote لعرضه."}, {"broadcast.vote-passed", "&aتم قبول التصويت: &f{summary} &7({support}/{required})"}, {"broadcast.vote-expired", "&7انتهى التصويت: &f{summary}"},
                {"menu.title.list", "&8التصويت &7القائمة"}, {"menu.title.detail", "&8التصويت &7التفاصيل"}, {"menu.no-votes.name", "&eلا توجد تصويتات"}, {"menu.no-votes.lore", "&7يمكن للمشرفين الإنشاء من السندان."}, {"menu.previous.name", "&aالصفحة السابقة"}, {"menu.next.name", "&aالصفحة التالية"}, {"menu.create.name", "&bإنشاء تصويت"}, {"menu.admin.name", "&eعرض المشرف"}, {"menu.close.name", "&cإغلاق"}, {"menu.online.name", "&fاللاعبون الحقيقيون المتصلون"}, {"menu.support.name", "&aموافق"}, {"menu.oppose.name", "&cرافض"}, {"menu.back.name", "&eرجوع للقائمة"},
                {"menu.vote-item.status", "&7الحالة: &f{status}"}, {"menu.vote-item.support", "&aموافق: &f{support}&7/&f{required}"}, {"menu.vote-item.oppose", "&cرافض: &f{oppose}"}, {"menu.vote-item.threshold", "&7الشرط: &f{threshold}"}, {"menu.vote-item.remaining", "&7المتبقي: &f{remaining}"}, {"menu.vote-item.click", "&8انقر لعرض التفاصيل"}, {"menu.vote-ended", "&7انتهى التصويت."}, {"menu.vote-denied", "&cليس لديك صلاحية هذا الإجراء."}, {"menu.vote-click", "&7انقر للتصويت {choice}."},
                {"command.cast.support", "&aتم تسجيل صوت موافق: &f{summary}"}, {"command.cast.oppose", "&cتم تسجيل صوت رافض: &f{summary}"}, {"command.created", "&aتم إنشاء التصويت: &f{summary} &7ID: {id}"}, {"command.edited", "&aتم تحديث التصويت: &f{summary}"}, {"command.removed", "&aتم حذف التصويت: &f{summary}"}, {"command.list.header", "&eقائمة التصويت، &f{count} &eعنصر:"},
                {"wizard.cancelled", "&7تم الإلغاء."}, {"wizard.create.done", "&aتم الإنشاء: &f{summary}"}, {"wizard.edit.done", "&aتم تحديث التصويت: &f{summary}"}
        });
    }

    private void copyLanguage(String baseLanguage, String language, String[][] overrides) {
        Map<String, String> map = new HashMap<>(messages.get(baseLanguage));
        for (String[] override : overrides) {
            map.put(override[0], override[1]);
        }
        messages.put(language, map);
    }
}
