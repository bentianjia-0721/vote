package com.github.bentianjia.vote.service;

import com.github.bentianjia.vote.model.VoteRecord;
import com.github.bentianjia.vote.storage.VoteStore;
import com.github.bentianjia.vote.util.VoteException;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class RemovalService {
    private static final long CONFIRM_WINDOW_MILLIS = 30_000L;

    private final VoteStore store;
    private final LanguageService languageService;
    private final Map<String, PendingRemoval> pending = new HashMap<>();

    public RemovalService(VoteStore store, LanguageService languageService) {
        this.store = store;
        this.languageService = languageService;
    }

    public void request(CommandSender sender, VoteRecord record) {
        pending.put(senderKey(sender), new PendingRemoval(record.id(), System.currentTimeMillis() + CONFIRM_WINDOW_MILLIS));
        languageService.send(sender, "removal.request", "summary", record.summary());
    }

    public VoteRecord confirm(CommandSender sender) {
        String key = senderKey(sender);
        PendingRemoval removal = pending.remove(key);
        if (removal == null) {
            throw new VoteException("error.no-pending-removal");
        }
        if (System.currentTimeMillis() > removal.expiresAt()) {
            throw new VoteException("error.removal-timeout");
        }
        VoteRecord record = store.byId(removal.voteId())
                .orElseThrow(() -> new VoteException("error.delete-missing"));
        store.remove(record.id());
        store.save();
        return record;
    }

    private String senderKey(CommandSender sender) {
        if (sender instanceof Player player) {
            UUID uuid = player.getUniqueId();
            return uuid.toString();
        }
        return "sender:" + sender.getName().toLowerCase();
    }

    private record PendingRemoval(String voteId, long expiresAt) {
    }
}
