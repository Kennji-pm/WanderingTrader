package org.kennji.wanderingtrader.gui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitTask;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class GuiManager implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final Map<UUID, Long> lastClickAt = new ConcurrentHashMap<>();
    private final Map<String, Long> slotCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, ChatPrompt> chatPrompts = new ConcurrentHashMap<>();
    private final Map<UUID, LiveSession> liveSessions = new ConcurrentHashMap<>();
    private BukkitTask refreshTask;
    private long activeTaskIntervalTicks;

    public GuiManager(MessageService messages, TaskScheduler scheduler) {
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    public void open(Player player, GuiSpec spec, Map<String, Object> data) {
        if (player == null || spec == null) {
            return;
        }
        if (spec.permission() != null && !spec.permission().isBlank() && !player.hasPermission(spec.permission())) {
            messages.send(player, "common.no-permission");
            return;
        }
        GuiSpec.Session session = new GuiSpec.Session(spec, data);
        Inventory inventory = Bukkit.createInventory(session, spec.size(), spec.title());
        session.bindInventory(inventory);
        session.refresh();
        if (spec.onTick() != null) {
            spec.onTick().accept(player, session);
        }
        player.openInventory(inventory);
        if (spec.refreshTicks() > 0L && spec.onTick() != null) {
            liveSessions.put(player.getUniqueId(), new LiveSession(player, session));
            ensureRefreshTask(spec.refreshTicks());
        } else {
            unregisterLiveSession(player.getUniqueId());
        }
    }

    public void shutdown() {
        liveSessions.clear();
        cancelRefreshTask();
    }

    public void close(Player player) {
        if (player != null) {
            player.closeInventory();
        }
    }

    public void promptChat(
            Player player,
            String promptKey,
            Map<String, String> args,
            Consumer<String> onInput,
            Runnable onCancel
    ) {
        if (player == null) {
            return;
        }
        player.closeInventory();
        chatPrompts.put(player.getUniqueId(), new ChatPrompt(onInput, onCancel));
        messages.send(player, promptKey, args == null ? Map.of() : args);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof GuiSpec.Session session)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        Consumer<GuiSpec.ClickContext> clickHandler = session.clickHandler(slot);
        if (clickHandler == null) {
            return;
        }
        GuiSpec.SlotEntry entry = session.spec().slots().get(slot);
        long now = System.currentTimeMillis();
        long globalCooldown = session.spec().clickCooldownMs();
        if (globalCooldown > 0) {
            Long prev = lastClickAt.get(player.getUniqueId());
            if (prev != null && now - prev < globalCooldown) {
                return;
            }
            lastClickAt.put(player.getUniqueId(), now);
        }
        if (entry != null && entry.permission() != null && !entry.permission().isBlank() && !player.hasPermission(entry.permission())) {
            messages.send(player, "common.no-permission");
            return;
        }
        if (entry != null && entry.cooldownMs() > 0) {
            String key = player.getUniqueId() + ":" + slot;
            Long prevSlot = slotCooldowns.get(key);
            if (prevSlot != null && now - prevSlot < entry.cooldownMs()) {
                return;
            }
            slotCooldowns.put(key, now);
        }
        clickHandler.accept(new GuiSpec.ClickContext(player, event.getClick(), slot, event.getCursor(), session));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof GuiSpec.Session) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof GuiSpec.Session session) {
            UUID id = event.getPlayer().getUniqueId();
            lastClickAt.remove(id);
            LiveSession live = liveSessions.get(id);
            if (live != null && live.session() == session) {
                unregisterLiveSession(id);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        ChatPrompt prompt = chatPrompts.remove(player.getUniqueId());
        if (prompt == null) {
            return;
        }
        event.setCancelled(true);
        String raw = PLAIN.serialize(event.message()).trim();
        String cancelWord = messages.getRaw("common.prompt-cancel-word", "cancel");
        scheduler.runSync(() -> {
            if (raw.equalsIgnoreCase(cancelWord)) {
                messages.send(player, "editor.chat-cancelled");
                if (prompt.onCancel() != null) {
                    prompt.onCancel().run();
                }
                return;
            }
            if (prompt.onInput() != null) {
                prompt.onInput().accept(raw);
            }
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastClickAt.remove(id);
        chatPrompts.remove(id);
        unregisterLiveSession(id);
    }

    private void ensureRefreshTask(long intervalTicks) {
        long clamped = Math.max(1L, intervalTicks);
        if (refreshTask != null && !refreshTask.isCancelled() && activeTaskIntervalTicks == clamped) {
            return;
        }
        cancelRefreshTask();
        activeTaskIntervalTicks = clamped;
        refreshTask = scheduler.runTimer(this::tickLiveSessions, clamped, clamped);
    }

    private void unregisterLiveSession(UUID playerId) {
        liveSessions.remove(playerId);
        if (liveSessions.isEmpty()) {
            cancelRefreshTask();
        }
    }

    private void cancelRefreshTask() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        activeTaskIntervalTicks = 0L;
    }

    private void tickLiveSessions() {
        if (liveSessions.isEmpty()) {
            cancelRefreshTask();
            return;
        }
        Iterator<Map.Entry<UUID, LiveSession>> it = liveSessions.entrySet().iterator();
        while (it.hasNext()) {
            LiveSession live = it.next().getValue();
            Player player = live.player();
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != live.session()) {
                it.remove();
                continue;
            }
            live.session().spec().onTick().accept(player, live.session());
        }
        if (liveSessions.isEmpty()) {
            cancelRefreshTask();
        }
    }

    private record LiveSession(Player player, GuiSpec.Session session) {
    }

    private record ChatPrompt(Consumer<String> onInput, Runnable onCancel) {
    }
}
