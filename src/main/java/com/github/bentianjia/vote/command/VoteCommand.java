package com.github.bentianjia.vote.command;

import com.github.bentianjia.vote.gui.VoteMenu;
import com.github.bentianjia.vote.model.VoteChoice;
import com.github.bentianjia.vote.model.VoteRecord;
import com.github.bentianjia.vote.service.LanguageService;
import com.github.bentianjia.vote.service.PermissionService;
import com.github.bentianjia.vote.service.RemovalService;
import com.github.bentianjia.vote.service.VoteService;
import com.github.bentianjia.vote.storage.VoteStore;
import com.github.bentianjia.vote.util.CommandParsers;
import com.github.bentianjia.vote.util.Text;
import com.github.bentianjia.vote.util.VoteException;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class VoteCommand implements CommandExecutor, TabCompleter {
    private final VoteStore store;
    private final VoteService voteService;
    private final VoteMenu voteMenu;
    private final PermissionService permissionService;
    private final RemovalService removalService;
    private final LanguageService languageService;

    public VoteCommand(VoteStore store, VoteService voteService, VoteMenu voteMenu,
                       PermissionService permissionService, RemovalService removalService,
                       LanguageService languageService) {
        this.store = store;
        this.voteService = voteService;
        this.voteMenu = voteMenu;
        this.permissionService = permissionService;
        this.removalService = removalService;
        this.languageService = languageService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                languageService.send(sender, "error.console-use-list");
                return true;
            }
            if (!permissionService.canVote(player)) {
                languageService.send(player, "error.no-vote-permission");
                return true;
            }
            voteMenu.openList(player, 0);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "create" -> create(sender, args);
            case "edit" -> edit(sender, args);
            case "remove" -> remove(sender, args);
            case "confirm" -> confirm(sender);
            case "list" -> list(sender);
            case "accept", "yes", "agree", "support", "approve", "赞成", "同意", "接受" ->
                    castByCommand(sender, args, VoteChoice.SUPPORT);
            case "reject", "no", "deny", "oppose", "refuse", "反对", "拒绝", "否决" ->
                    castByCommand(sender, args, VoteChoice.OPPOSE);
            default -> {
                languageService.send(sender, "error.unknown-subcommand");
                yield true;
            }
        };
    }

    private boolean castByCommand(CommandSender sender, String[] args, VoteChoice choice) {
        if (!(sender instanceof Player player)) {
            languageService.send(sender, "error.console-cannot-vote");
            return true;
        }
        boolean allowed = choice == VoteChoice.SUPPORT
                ? permissionService.canAccept(player)
                : permissionService.canReject(player);
        if (!allowed) {
            String permission = choice == VoteChoice.SUPPORT ? "vote.accept" : "vote.reject";
            languageService.send(player, "error.action-permission", "permission", permission);
            return true;
        }
        try {
            VoteRecord record = resolveVoteTarget(args, 1);
            voteService.castVote(player, record, choice);
            languageService.send(player, choice == VoteChoice.SUPPORT ? "command.cast.support" : "command.cast.oppose",
                    "summary", record.summary());
        } catch (IllegalArgumentException ex) {
            languageService.sendError(player, ex);
        }
        return true;
    }

    private boolean create(CommandSender sender, String[] args) {
        if (!ensureAdmin(sender)) {
            return true;
        }
        try {
            CommandParsers.CreateVoteInput input = CommandParsers.parseCreate(args);
            VoteRecord record = voteService.createVote(sender, input);
            languageService.send(sender, "command.created", "summary", record.summary(), "id", record.shortId());
        } catch (IllegalArgumentException ex) {
            languageService.sendError(sender, ex);
        }
        return true;
    }

    private boolean edit(CommandSender sender, String[] args) {
        if (!ensureAdmin(sender)) {
            return true;
        }
        try {
            CommandParsers.EditVoteInput input = CommandParsers.parseEdit(args);
            if (input.isEmpty()) {
                throw new VoteException("error.edit-empty");
            }
            VoteRecord record = findVote(input.target());
            voteService.editVote(record, input);
            languageService.send(sender, "command.edited", "summary", record.summary());
        } catch (IllegalArgumentException ex) {
            languageService.sendError(sender, ex);
        }
        return true;
    }

    private boolean remove(CommandSender sender, String[] args) {
        if (!ensureAdmin(sender)) {
            return true;
        }
        if (args.length < 2) {
            languageService.send(sender, "error.remove-usage");
            return true;
        }
        String target = Text.join(args, 1, args.length);
        try {
            removalService.request(sender, findVote(target));
        } catch (IllegalArgumentException ex) {
            languageService.sendError(sender, ex);
        }
        return true;
    }

    private boolean confirm(CommandSender sender) {
        if (!ensureAdmin(sender)) {
            return true;
        }
        try {
            VoteRecord removed = removalService.confirm(sender);
            languageService.send(sender, "command.removed", "summary", removed.summary());
        } catch (IllegalArgumentException ex) {
            languageService.sendError(sender, ex);
        }
        return true;
    }

    private boolean list(CommandSender sender) {
        if (!ensureAdmin(sender)) {
            return true;
        }
        List<VoteRecord> votes = store.allVotes();
        languageService.send(sender, "command.list.header", "count", votes.size());
        for (VoteRecord record : votes) {
            int required = voteService.requiredVotes(record);
            sender.sendMessage(languageService.text(sender, "command.list.item", "id", record.shortId(),
                    "summary", record.summary(), "status", voteService.statusText(sender, record),
                    "support", record.supportCount(), "required", required, "oppose", record.opposeCount(),
                    "threshold", record.threshold().display()));
            if (!record.commands().isEmpty()) {
                sender.sendMessage(languageService.text(sender, "command.list.command", "commands",
                        String.join(" ; ", record.commands())));
            }
        }
        return true;
    }

    private VoteRecord findVote(String target) {
        Optional<VoteRecord> record = store.find(target);
        return record.orElseThrow(() -> new VoteException("error.find-unique", "target", target));
    }

    private VoteRecord resolveVoteTarget(String[] args, int start) {
        if (args.length > start) {
            return findVote(Text.join(args, start, args.length));
        }
        List<VoteRecord> activeVotes = new ArrayList<>();
        for (VoteRecord record : store.allVotes()) {
            if (record.isActive()) {
                activeVotes.add(record);
            }
        }
        if (activeVotes.isEmpty()) {
            throw new VoteException("error.no-active-votes");
        }
        if (activeVotes.size() > 1) {
            throw new VoteException("error.multiple-active-votes");
        }
        return activeVotes.get(0);
    }

    private boolean ensureAdmin(CommandSender sender) {
        if (permissionService.canAdmin(sender)) {
            return true;
        }
        languageService.send(sender, "error.admin-required");
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> suggestions = new ArrayList<>();
        if (args.length == 1) {
            if (permissionService.canAccept(sender)) {
                addMatching(suggestions, args[0], "accept", "yes", "support");
            }
            if (permissionService.canReject(sender)) {
                addMatching(suggestions, args[0], "reject", "no", "oppose");
            }
            if (permissionService.canAdmin(sender)) {
                addMatching(suggestions, args[0], "create", "edit", "remove", "confirm", "list");
            }
            return suggestions;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (isAcceptSubCommand(sub) || isRejectSubCommand(sub)) {
            if ((isAcceptSubCommand(sub) && !permissionService.canAccept(sender))
                    || (isRejectSubCommand(sub) && !permissionService.canReject(sender))) {
                return suggestions;
            }
            for (VoteRecord record : store.allVotes()) {
                if (record.isActive()) {
                    addMatching(suggestions, args[args.length - 1], record.summary(), record.shortId());
                }
            }
            return suggestions;
        }
        if (!permissionService.canAdmin(sender)) {
            return suggestions;
        }
        if ("create".equals(sub)) {
            addMatching(suggestions, args[args.length - 1], "summary:", "details:", "command:", "timeout:", "amount:", "all", "1/2", "2/3", "10p");
        } else if ("edit".equals(sub)) {
            if (args.length == 2) {
                for (VoteRecord record : store.allVotes()) {
                    addMatching(suggestions, args[1], record.summary(), record.shortId());
                }
            } else {
                addMatching(suggestions, args[args.length - 1], "summary:", "details:", "command:", "timeout:", "amount:", "none");
            }
        } else if ("remove".equals(sub) && args.length == 2) {
            for (VoteRecord record : store.allVotes()) {
                addMatching(suggestions, args[1], record.summary(), record.shortId());
            }
        }
        return suggestions;
    }

    private boolean isAcceptSubCommand(String sub) {
        return switch (sub) {
            case "accept", "yes", "agree", "support", "approve", "赞成", "同意", "接受" -> true;
            default -> false;
        };
    }

    private boolean isRejectSubCommand(String sub) {
        return switch (sub) {
            case "reject", "no", "deny", "oppose", "refuse", "反对", "拒绝", "否决" -> true;
            default -> false;
        };
    }

    private void addMatching(List<String> target, String prefix, String... values) {
        String normalized = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(normalized)) {
                target.add(value);
            }
        }
    }
}
