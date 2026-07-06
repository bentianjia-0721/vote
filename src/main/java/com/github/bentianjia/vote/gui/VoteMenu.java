package com.github.bentianjia.vote.gui;

import com.github.bentianjia.vote.model.VoteChoice;
import com.github.bentianjia.vote.model.VoteRecord;
import com.github.bentianjia.vote.service.ChatWizard;
import com.github.bentianjia.vote.service.LanguageService;
import com.github.bentianjia.vote.service.PermissionService;
import com.github.bentianjia.vote.service.RemovalService;
import com.github.bentianjia.vote.service.VoteService;
import com.github.bentianjia.vote.storage.VoteStore;
import com.github.bentianjia.vote.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class VoteMenu implements Listener {
    private static final int[] LIST_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final VoteStore store;
    private final VoteService voteService;
    private final PermissionService permissionService;
    private final ChatWizard chatWizard;
    private final RemovalService removalService;
    private final LanguageService languageService;

    public VoteMenu(VoteStore store, VoteService voteService, PermissionService permissionService,
                    ChatWizard chatWizard, RemovalService removalService, LanguageService languageService) {
        this.store = store;
        this.voteService = voteService;
        this.permissionService = permissionService;
        this.chatWizard = chatWizard;
        this.removalService = removalService;
        this.languageService = languageService;
    }

    public void openList(Player player, int page) {
        if (!permissionService.canVote(player)) {
            languageService.send(player, "error.no-vote-permission");
            return;
        }
        boolean admin = permissionService.canAdmin(player);
        List<VoteRecord> votes = store.allVotes();
        int maxPage = Math.max(0, (votes.size() - 1) / LIST_SLOTS.length);
        int safePage = Math.max(0, Math.min(page, maxPage));
        ListHolder holder = new ListHolder(safePage);
        Inventory inventory = Bukkit.createInventory(holder, 54, languageService.text(player, "menu.title.list"));
        holder.inventory = inventory;

        fillFrame(inventory);
        int start = safePage * LIST_SLOTS.length;
        for (int i = 0; i < LIST_SLOTS.length; i++) {
            int voteIndex = start + i;
            if (voteIndex >= votes.size()) {
                break;
            }
            VoteRecord record = votes.get(voteIndex);
            holder.voteSlots.put(LIST_SLOTS[i], record.id());
            inventory.setItem(LIST_SLOTS[i], voteItem(player, record, admin));
        }
        if (votes.isEmpty()) {
            inventory.setItem(22, item(Material.PAPER, languageService.text(player, "menu.no-votes.name"),
                    List.of(languageService.text(player, "menu.no-votes.lore"))));
        }

        if (safePage > 0) {
            inventory.setItem(45, item(Material.ARROW, languageService.text(player, "menu.previous.name"),
                    List.of(languageService.text(player, "menu.previous.lore", "page", safePage))));
        }
        if (safePage < maxPage) {
            inventory.setItem(53, item(Material.ARROW, languageService.text(player, "menu.next.name"),
                    List.of(languageService.text(player, "menu.next.lore", "page", safePage + 2))));
        }
        if (admin) {
            inventory.setItem(46, item(Material.ANVIL, languageService.text(player, "menu.create.name"),
                    List.of(languageService.text(player, "menu.create.lore"))));
            inventory.setItem(47, item(Material.COMMAND_BLOCK, languageService.text(player, "menu.admin.name"),
                    List.of(languageService.text(player, "menu.admin.lore"))));
        }
        inventory.setItem(49, item(Material.BARRIER, languageService.text(player, "menu.close.name"), List.of()));
        inventory.setItem(52, item(Material.CLOCK, languageService.text(player, "menu.online.name"),
                List.of(languageService.text(player, "menu.online.lore", "count", voteService.realOnlinePlayers()))));

        player.openInventory(inventory);
    }

    public void openDetail(Player player, VoteRecord record) {
        if (!permissionService.canVote(player)) {
            languageService.send(player, "error.no-vote-permission");
            return;
        }
        boolean admin = permissionService.canAdmin(player);
        DetailHolder holder = new DetailHolder(record.id());
        Inventory inventory = Bukkit.createInventory(holder, 54, languageService.text(player, "menu.title.detail"));
        holder.inventory = inventory;
        fillFrame(inventory);

        inventory.setItem(4, statusItem(player, record));
        inventory.setItem(22, detailItem(player, record, admin));
        inventory.setItem(39, item(Material.LIME_CONCRETE, languageService.text(player, "menu.support.name"),
                voteButtonLore(player, record, VoteChoice.SUPPORT)));
        inventory.setItem(41, item(Material.RED_CONCRETE, languageService.text(player, "menu.oppose.name"),
                voteButtonLore(player, record, VoteChoice.OPPOSE)));
        inventory.setItem(49, item(Material.ARROW, languageService.text(player, "menu.back.name"), List.of()));

        if (admin) {
            inventory.setItem(29, item(Material.NAME_TAG, languageService.text(player, "menu.edit-summary.name"),
                    List.of(languageService.text(player, "menu.edit-summary.lore"))));
            inventory.setItem(31, item(Material.OAK_SIGN, languageService.text(player, "menu.edit-details.name"),
                    List.of(languageService.text(player, "menu.edit-details.lore"))));
            inventory.setItem(33, item(Material.COMMAND_BLOCK, languageService.text(player, "menu.edit-commands.name"),
                    List.of(languageService.text(player, "menu.edit-commands.lore"))));
            inventory.setItem(45, item(Material.BARRIER, languageService.text(player, "menu.delete.name"),
                    List.of(languageService.text(player, "menu.delete.lore"))));
        }
        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof ListHolder) && !(holder instanceof DetailHolder)) {
            return;
        }
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= top.getSize()) {
            return;
        }
        if (holder instanceof ListHolder listHolder) {
            handleListClick(player, listHolder, event.getRawSlot());
        } else if (holder instanceof DetailHolder detailHolder) {
            handleDetailClick(player, detailHolder, event.getRawSlot());
        }
    }

    private void handleListClick(Player player, ListHolder holder, int slot) {
        if (slot == 49) {
            player.closeInventory();
            return;
        }
        if (slot == 45 && holder.page > 0) {
            openList(player, holder.page - 1);
            return;
        }
        if (slot == 53) {
            openList(player, holder.page + 1);
            return;
        }
        if (slot == 46 && permissionService.canAdmin(player)) {
            chatWizard.startCreate(player);
            return;
        }
        String voteId = holder.voteSlots.get(slot);
        if (voteId == null) {
            return;
        }
        store.byId(voteId).ifPresent(record -> openDetail(player, record));
    }

    private void handleDetailClick(Player player, DetailHolder holder, int slot) {
        VoteRecord record = store.byId(holder.voteId).orElse(null);
        if (record == null) {
            player.closeInventory();
            languageService.send(player, "error.vote-missing");
            return;
        }
        if (slot == 49) {
            openList(player, 0);
            return;
        }
        if (slot == 22) {
            sendDetails(player, record);
            return;
        }
        if (slot == 39 || slot == 41) {
            VoteChoice choice = slot == 39 ? VoteChoice.SUPPORT : VoteChoice.OPPOSE;
            boolean allowed = choice == VoteChoice.SUPPORT
                    ? permissionService.canAccept(player)
                    : permissionService.canReject(player);
            if (!allowed) {
                String permission = choice == VoteChoice.SUPPORT ? "vote.accept" : "vote.reject";
                languageService.send(player, "error.action-permission", "permission", permission);
                return;
            }
            try {
                voteService.castVote(player, record, choice);
                languageService.send(player,
                        choice == VoteChoice.SUPPORT ? "command.cast.support" : "command.cast.oppose",
                        "summary", record.summary());
                openDetail(player, record);
            } catch (IllegalArgumentException ex) {
                languageService.sendError(player, ex);
                openDetail(player, record);
            }
            return;
        }
        if (!permissionService.canAdmin(player)) {
            return;
        }
        switch (slot) {
            case 29 -> chatWizard.startEdit(player, record, ChatWizard.EditField.SUMMARY);
            case 31 -> chatWizard.startEdit(player, record, ChatWizard.EditField.DETAILS);
            case 33 -> chatWizard.startEdit(player, record, ChatWizard.EditField.COMMANDS);
            case 45 -> {
                player.closeInventory();
                removalService.request(player, record);
            }
            default -> {
            }
        }
    }

    private ItemStack voteItem(Player player, VoteRecord record, boolean admin) {
        Material material = switch (record.status()) {
            case ACTIVE -> Material.WRITABLE_BOOK;
            case PASSED -> Material.EMERALD_BLOCK;
            case EXPIRED -> Material.CLOCK;
        };
        List<String> lore = new ArrayList<>();
        lore.add(languageService.text(player, "menu.vote-item.status", "status", voteService.statusText(player, record)));
        lore.add(languageService.text(player, "menu.vote-item.id", "id", record.shortId()));
        lore.add(languageService.text(player, "menu.vote-item.support", "support", record.supportCount(),
                "required", voteService.requiredVotes(record)));
        lore.add(languageService.text(player, "menu.vote-item.oppose", "oppose", record.opposeCount()));
        lore.add(languageService.text(player, "menu.vote-item.threshold", "threshold", record.threshold().display()));
        lore.add(languageService.text(player, "menu.vote-item.remaining", "remaining",
                languageService.remaining(player, record.expiresAt())));
        lore.add(languageService.text(player, "menu.vote-item.click"));
        if (admin && !record.commands().isEmpty()) {
            lore.add(languageService.text(player, "menu.vote-item.commands", "commands",
                    String.join(" ; ", record.commands())));
        }
        return item(material, languageService.render(player, "&b" + record.summary()), lore);
    }

    private ItemStack statusItem(Player player, VoteRecord record) {
        List<String> lore = new ArrayList<>();
        lore.add(languageService.text(player, "menu.status.creator", "creator", record.creatorName()));
        lore.add(languageService.text(player, "menu.status.created", "time", Text.formatMillis(record.createdAt())));
        lore.add(languageService.text(player, "menu.status.expires", "time",
                record.expiresAt() == null ? languageService.plain(player, "common.none") : Text.formatMillis(record.expiresAt())));
        lore.add(languageService.text(player, "menu.vote-item.threshold", "threshold", record.threshold().display()));
        lore.add(languageService.text(player, "menu.vote-item.support", "support", record.supportCount(),
                "required", voteService.requiredVotes(record)));
        lore.add(languageService.text(player, "menu.vote-item.oppose", "oppose", record.opposeCount()));
        return item(record.isActive() ? Material.ENDER_EYE : Material.BOOK,
                languageService.render(player, "&e" + voteService.statusText(player, record)), lore);
    }

    private ItemStack detailItem(Player player, VoteRecord record, boolean admin) {
        List<String> lore = new ArrayList<>();
        lore.add(languageService.text(player, "menu.detail.hover"));
        lore.add("");
        lore.addAll(languageService.wrap(player, record.details(), 28, "&f"));
        if (admin) {
            lore.add("");
            lore.add(languageService.text(player, "menu.detail.commands-header"));
            if (record.commands().isEmpty()) {
                lore.add(languageService.render(player, "&7" + languageService.plain(player, "common.none")));
            } else {
                for (String command : record.commands()) {
                    lore.addAll(languageService.wrap(player, command, 28, "&7"));
                }
            }
        }
        return item(Material.BOOK, languageService.render(player, "&f" + record.summary()), lore);
    }

    private List<String> voteButtonLore(Player player, VoteRecord record, VoteChoice target) {
        List<String> lore = new ArrayList<>();
        if (!record.isActive()) {
            lore.add(languageService.text(player, "menu.vote-ended"));
            return lore;
        }
        boolean allowed = target == VoteChoice.SUPPORT
                ? permissionService.canAccept(player)
                : permissionService.canReject(player);
        if (!allowed) {
            lore.add(languageService.text(player, "menu.vote-denied"));
            return lore;
        }
        VoteChoice current = record.voteOf(player.getUniqueId());
        lore.add(languageService.text(player, "menu.vote-click", "choice",
                languageService.plain(player, target == VoteChoice.SUPPORT ? "choice.support" : "choice.oppose")));
        if (current == target) {
            lore.add(languageService.text(player, "menu.vote-current"));
        } else if (current != null) {
            lore.add(languageService.text(player, "menu.vote-overwrite"));
        }
        return lore;
    }

    private void sendDetails(Player player, VoteRecord record) {
        player.sendMessage(languageService.message(player, "detail.chat.title", "summary", record.summary()));
        player.sendMessage(languageService.text(player, "detail.chat.stats", "status", voteService.statusText(player, record),
                "support", record.supportCount(), "required", voteService.requiredVotes(record),
                "oppose", record.opposeCount()));
        for (String line : languageService.wrap(player, record.details(), 80, "&f")) {
            player.sendMessage(line);
        }
        if (permissionService.canAdmin(player) && !record.commands().isEmpty()) {
            player.sendMessage(languageService.text(player, "detail.chat.commands", "commands",
                    String.join(" ; ", record.commands())));
        }
    }

    private void fillFrame(Inventory inventory) {
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            int row = slot / 9;
            int col = slot % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inventory.setItem(slot, filler);
            }
        }
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack itemStack = new ItemStack(material);
        ItemMeta meta = itemStack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(Text.color(name));
            List<String> coloredLore = new ArrayList<>(lore.size());
            for (String line : lore) {
                coloredLore.add(line == null || line.isEmpty() ? "" : Text.color(line));
            }
            meta.setLore(coloredLore);
            itemStack.setItemMeta(meta);
        }
        return itemStack;
    }

    private static final class ListHolder implements InventoryHolder {
        private final int page;
        private final Map<Integer, String> voteSlots = new HashMap<>();
        private Inventory inventory;

        private ListHolder(int page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class DetailHolder implements InventoryHolder {
        private final String voteId;
        private Inventory inventory;

        private DetailHolder(String voteId) {
            this.voteId = voteId;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
