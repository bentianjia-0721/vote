package com.github.bentianjia.vote.service;

import com.github.bentianjia.vote.model.VoteChoice;
import com.github.bentianjia.vote.model.VoteRecord;
import com.github.bentianjia.vote.model.VoteStatus;
import com.github.bentianjia.vote.storage.VoteStore;
import com.github.bentianjia.vote.util.CommandParsers;
import com.github.bentianjia.vote.util.VoteException;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public final class VoteService {
    private final VoteStore store;
    private final FakePlayerDetector fakePlayerDetector;
    private final LanguageService languageService;
    private final PlaceholderService placeholderService;

    public VoteService(VoteStore store, FakePlayerDetector fakePlayerDetector, LanguageService languageService,
                       PlaceholderService placeholderService) {
        this.store = store;
        this.fakePlayerDetector = fakePlayerDetector;
        this.languageService = languageService;
        this.placeholderService = placeholderService;
    }

    public VoteRecord createVote(CommandSender sender, CommandParsers.CreateVoteInput input) {
        if (store.activeTitleExists(input.summary())) {
            throw new VoteException("error.active-title-exists", "summary", input.summary());
        }
        UUID creatorUuid = sender instanceof Player player ? player.getUniqueId() : null;
        String creatorName = sender.getName();
        long now = System.currentTimeMillis();
        Long expiresAt = input.timeout() == null ? null : now + input.timeout().toMillis();
        VoteRecord record = new VoteRecord(UUID.randomUUID().toString(), input.summary(), input.details(),
                input.commands(), creatorUuid, creatorName, now, expiresAt, input.threshold(),
                VoteStatus.ACTIVE, false, null);
        store.put(record);
        store.save();
        languageService.broadcast("broadcast.vote-created", "creator", creatorName, "summary", record.summary());
        return record;
    }

    public void editVote(VoteRecord record, CommandParsers.EditVoteInput input) {
        if (input.summary() != null && !record.summary().equalsIgnoreCase(input.summary())
                && record.isActive()
                && store.activeTitleExists(input.summary(), record.id())) {
            throw new VoteException("error.active-title-exists", "summary", input.summary());
        }
        if (input.summary() != null) {
            record.summary(input.summary());
        }
        if (input.details() != null) {
            record.details(input.details());
        }
        if (input.commands() != null) {
            record.commands(input.commands());
        }
        if (input.timeoutProvided()) {
            record.expiresAt(input.timeout() == null ? null : System.currentTimeMillis() + input.timeout().toMillis());
        }
        if (input.threshold() != null) {
            record.threshold(input.threshold());
        }
        store.save();
    }

    public VoteChoice castVote(Player player, VoteRecord record, VoteChoice choice) {
        if (!record.isActive()) {
            throw new VoteException("error.vote-ended");
        }
        if (record.isExpired(System.currentTimeMillis())) {
            expire(record);
            store.save();
            throw new VoteException("error.vote-expired");
        }
        record.setVote(player.getUniqueId(), player.getName(), choice);
        checkPass(record);
        store.save();
        return choice;
    }

    public void tickVotes() {
        boolean changed = false;
        for (VoteRecord record : store.allVotes()) {
            if (!record.isActive()) {
                continue;
            }
            if (checkPass(record)) {
                changed = true;
                continue;
            }
            if (record.isExpired(System.currentTimeMillis())) {
                expire(record);
                changed = true;
            }
        }
        if (changed) {
            store.save();
        }
    }

    public boolean checkPass(VoteRecord record) {
        if (!record.isActive()) {
            return false;
        }
        int online = realOnlinePlayers();
        int required = record.threshold().requiredVotes(online);
        if (record.supportCount() < required) {
            return false;
        }
        record.status(VoteStatus.PASSED);
        record.closedAt(System.currentTimeMillis());
        languageService.broadcast("broadcast.vote-passed", "summary", record.summary(), "support",
                record.supportCount(), "required", required);
        executeCommands(record);
        return true;
    }

    public void expire(VoteRecord record) {
        if (!record.isActive()) {
            return;
        }
        record.status(VoteStatus.EXPIRED);
        record.closedAt(System.currentTimeMillis());
        languageService.broadcast("broadcast.vote-expired", "summary", record.summary());
    }

    public int realOnlinePlayers() {
        int count = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!fakePlayerDetector.isFake(player)) {
                count++;
            }
        }
        return count;
    }

    public int requiredVotes(VoteRecord record) {
        return record.threshold().requiredVotes(realOnlinePlayers());
    }

    public String statusText(CommandSender sender, VoteRecord record) {
        return languageService.status(sender, record.status());
    }

    public List<String> commandPreview(VoteRecord record) {
        return record.commands();
    }

    private void executeCommands(VoteRecord record) {
        if (record.commandsExecuted()) {
            return;
        }
        OfflinePlayer placeholderPlayer = record.creatorUuid() == null
                ? null
                : Bukkit.getOfflinePlayer(record.creatorUuid());
        for (String command : record.commands()) {
            String prepared = command
                    .replace("{id}", record.id())
                    .replace("{summary}", record.summary())
                    .replace("{creator}", record.creatorName());
            prepared = placeholderService.apply(placeholderPlayer, prepared);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), prepared);
        }
        record.commandsExecuted(true);
    }
}
