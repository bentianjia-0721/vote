package com.github.bentianjia.vote.service;

import com.github.bentianjia.vote.model.VoteRecord;
import com.github.bentianjia.vote.model.VoteThreshold;
import com.github.bentianjia.vote.storage.VoteStore;
import com.github.bentianjia.vote.util.CommandParsers;
import com.github.bentianjia.vote.util.DurationParser;
import com.github.bentianjia.vote.util.VoteException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ChatWizard implements Listener {
    private final JavaPlugin plugin;
    private final VoteService voteService;
    private final VoteStore voteStore;
    private final LanguageService languageService;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public ChatWizard(JavaPlugin plugin, VoteService voteService, VoteStore voteStore,
                      LanguageService languageService) {
        this.plugin = plugin;
        this.voteService = voteService;
        this.voteStore = voteStore;
        this.languageService = languageService;
    }

    public void startCreate(Player player) {
        player.closeInventory();
        Session session = Session.create();
        sessions.put(player.getUniqueId(), session);
        languageService.send(player, "wizard.create.start");
        promptCreate(player, session);
    }

    public void startEdit(Player player, VoteRecord record, EditField field) {
        player.closeInventory();
        sessions.put(player.getUniqueId(), Session.edit(record.id(), field));
        String label = switch (field) {
            case SUMMARY -> languageService.plain(player, "wizard.edit.summary");
            case DETAILS -> languageService.plain(player, "wizard.edit.details");
            case COMMANDS -> languageService.plain(player, "wizard.edit.commands");
        };
        languageService.send(player, "wizard.edit.prompt", "label", label);
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (!sessions.containsKey(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String message = event.getMessage();
        plugin.getServer().getScheduler().runTask(plugin, () -> handle(player, message));
    }

    private void handle(Player player, String message) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        String trimmed = message.trim();
        if (trimmed.equalsIgnoreCase("cancel") || trimmed.equalsIgnoreCase("取消")) {
            sessions.remove(player.getUniqueId());
            languageService.send(player, "wizard.cancelled");
            return;
        }
        try {
            if (session.mode == Mode.CREATE) {
                handleCreate(player, session, trimmed);
            } else {
                handleEdit(player, session, trimmed);
            }
        } catch (IllegalArgumentException ex) {
            languageService.sendError(player, ex);
            if (session.mode == Mode.CREATE) {
                promptCreate(player, session);
            }
        }
    }

    private void handleCreate(Player player, Session session, String message) {
        switch (session.createStep) {
            case SUMMARY -> {
                if (message.isBlank()) {
                    throw new VoteException("error.summary-empty");
                }
                session.summary = message;
                session.createStep = CreateStep.DETAILS;
                promptCreate(player, session);
            }
            case DETAILS -> {
                if (message.isBlank()) {
                    throw new VoteException("error.details-empty");
                }
                session.details = message;
                session.createStep = CreateStep.COMMANDS;
                promptCreate(player, session);
            }
            case COMMANDS -> {
                session.commands = CommandParsers.parseCommandList(message);
                session.createStep = CreateStep.TIMEOUT;
                promptCreate(player, session);
            }
            case TIMEOUT -> {
                if (message.equalsIgnoreCase("none") || message.equalsIgnoreCase("无")) {
                    session.timeout = null;
                } else {
                    session.timeout = DurationParser.parse(message);
                }
                session.createStep = CreateStep.THRESHOLD;
                promptCreate(player, session);
            }
            case THRESHOLD -> {
                VoteThreshold threshold = VoteThreshold.parse(message);
                CommandParsers.CreateVoteInput input = new CommandParsers.CreateVoteInput(
                        session.summary, session.details, session.commands, session.timeout, threshold);
                VoteRecord record = voteService.createVote(player, input);
                sessions.remove(player.getUniqueId());
                languageService.send(player, "wizard.create.done", "summary", record.summary());
            }
        }
    }

    private void handleEdit(Player player, Session session, String message) {
        VoteRecord record = voteStore.byId(session.voteId)
                .orElseThrow(() -> new VoteException("error.vote-missing"));
        CommandParsers.EditVoteInput input = switch (session.editField) {
            case SUMMARY -> new CommandParsers.EditVoteInput(record.id(), message, null, null, false, null, null);
            case DETAILS -> new CommandParsers.EditVoteInput(record.id(), null, message, null, false, null, null);
            case COMMANDS -> new CommandParsers.EditVoteInput(record.id(), null, null,
                    CommandParsers.parseCommandList(message), false, null, null);
        };
        voteService.editVote(record, input);
        sessions.remove(player.getUniqueId());
        languageService.send(player, "wizard.edit.done", "summary", record.summary());
    }

    private void promptCreate(Player player, Session session) {
        String key = switch (session.createStep) {
            case SUMMARY -> "wizard.prompt.summary";
            case DETAILS -> "wizard.prompt.details";
            case COMMANDS -> "wizard.prompt.commands";
            case TIMEOUT -> "wizard.prompt.timeout";
            case THRESHOLD -> "wizard.prompt.threshold";
        };
        languageService.send(player, key);
    }

    public enum EditField {
        SUMMARY,
        DETAILS,
        COMMANDS
    }

    private enum Mode {
        CREATE,
        EDIT
    }

    private enum CreateStep {
        SUMMARY,
        DETAILS,
        COMMANDS,
        TIMEOUT,
        THRESHOLD
    }

    private static final class Session {
        private final Mode mode;
        private CreateStep createStep;
        private String voteId;
        private EditField editField;
        private String summary;
        private String details;
        private List<String> commands = List.of();
        private Duration timeout;

        private Session(Mode mode) {
            this.mode = mode;
        }

        private static Session create() {
            Session session = new Session(Mode.CREATE);
            session.createStep = CreateStep.SUMMARY;
            return session;
        }

        private static Session edit(String voteId, EditField field) {
            Session session = new Session(Mode.EDIT);
            session.voteId = voteId;
            session.editField = field;
            return session;
        }
    }
}
