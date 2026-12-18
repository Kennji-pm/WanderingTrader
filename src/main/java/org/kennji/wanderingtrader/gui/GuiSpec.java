package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class GuiSpec {
    private final Component title;
    private final int rows;
    private final String permission;
    private final long clickCooldownMs;
    private final ItemStack background;
    private final ItemStack border;
    private final boolean animatedBorder;
    private final long refreshTicks;
    private final BiConsumer<Player, Session> onTick;
    private final Map<Integer, SlotEntry> slots;

    private GuiSpec(Builder builder) {
        this.title = builder.title;
        this.rows = builder.rows;
        this.permission = builder.permission;
        this.clickCooldownMs = builder.clickCooldownMs;
        this.background = builder.background;
        this.border = builder.border;
        this.animatedBorder = builder.animatedBorder;
        this.refreshTicks = builder.refreshTicks;
        this.onTick = builder.onTick;
        this.slots = Map.copyOf(builder.slots);
    }

    public static Builder builder(Component title, int rows) {
        return new Builder(title, rows);
    }

    public Component title() {
        return title;
    }

    public int rows() {
        return rows;
    }

    public int size() {
        return rows * 9;
    }

    public String permission() {
        return permission;
    }

    public long clickCooldownMs() {
        return clickCooldownMs;
    }

    public ItemStack background() {
        return background;
    }

    public ItemStack border() {
        return border;
    }

    public boolean animatedBorder() {
        return animatedBorder;
    }

    public long refreshTicks() {
        return refreshTicks;
    }

    public BiConsumer<Player, Session> onTick() {
        return onTick;
    }

    public Map<Integer, SlotEntry> slots() {
        return slots;
    }

    public record SlotEntry(Function<Session, ItemStack> renderer, Consumer<ClickContext> onClick, String permission, long cooldownMs) {
    }

    public record ClickContext(Player player, ClickType clickType, int slot, ItemStack cursor, Session session) {
        public boolean isShiftClick() {
            return clickType.isShiftClick();
        }

        public boolean isRightClick() {
            return clickType.isRightClick();
        }

        public boolean isLeftClick() {
            return clickType.isLeftClick();
        }
    }

    public static final class Session implements InventoryHolder {
        private final GuiSpec spec;
        private final Map<String, Object> data;
        private final Map<Integer, String> slotSignatures = new HashMap<>();
        private final Map<Integer, Consumer<ClickContext>> dynamicClicks = new HashMap<>();
        private Inventory inventory;

        public Session(GuiSpec spec, Map<String, Object> data) {
            this.spec = Objects.requireNonNull(spec, "spec");
            this.data = new HashMap<>(data == null ? Map.of() : data);
        }

        public GuiSpec spec() {
            return spec;
        }

        public Map<String, Object> data() {
            return data;
        }

        public int intOr(String key, int fallback) {
            Object val = data.get(key);
            return val instanceof Number n ? n.intValue() : fallback;
        }

        public String strOr(String key, String fallback) {
            Object val = data.get(key);
            return val instanceof String s ? s : fallback;
        }

        public boolean boolOr(String key, boolean fallback) {
            Object val = data.get(key);
            return val instanceof Boolean b ? b : fallback;
        }

        public void setData(String key, Object value) {
            data.put(key, value);
            refresh();
        }

        public void setDataRaw(String key, Object value) {
            data.put(key, value);
        }

        public void refreshSlot(int slot) {
            if (inventory == null || slot < 0 || slot >= spec.size()) {
                return;
            }
            SlotEntry entry = spec.slots().get(slot);
            if (entry != null) {
                inventory.setItem(slot, entry.renderer().apply(this));
            }
        }

        public boolean setSlotIfChanged(int slot, String signature, Supplier<ItemStack> itemSupplier) {
            if (inventory == null || slot < 0 || slot >= spec.size()) {
                return false;
            }
            if (Objects.equals(slotSignatures.get(slot), signature)) {
                return false;
            }
            slotSignatures.put(slot, signature);
            inventory.setItem(slot, itemSupplier.get());
            return true;
        }

        public void setClickHandler(int slot, Consumer<ClickContext> handler) {
            if (handler == null) {
                dynamicClicks.remove(slot);
            } else {
                dynamicClicks.put(slot, handler);
            }
        }

        public Consumer<ClickContext> clickHandler(int slot) {
            Consumer<ClickContext> dynamic = dynamicClicks.get(slot);
            if (dynamic != null) {
                return dynamic;
            }
            SlotEntry entry = spec.slots().get(slot);
            return entry != null ? entry.onClick() : null;
        }

        void bindInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        public void refresh() {
            if (inventory == null) {
                return;
            }
            int size = spec.size();
            if (spec.background() != null) {
                for (int i = 0; i < size; i++) {
                    inventory.setItem(i, spec.background().clone());
                }
            }
            if (spec.border() != null) {
                int r = spec.rows();
                for (int i = 0; i < size; i++) {
                    int row = i / 9;
                    int col = i % 9;
                    if (row == 0 || row == r - 1 || col == 0 || col == 8) {
                        inventory.setItem(i, spec.border().clone());
                    }
                }
            }
            for (Map.Entry<Integer, SlotEntry> entry : spec.slots().entrySet()) {
                int slot = entry.getKey();
                if (slot >= 0 && slot < size) {
                    ItemStack item = entry.getValue().renderer().apply(this);
                    inventory.setItem(slot, item);
                }
            }
        }
    }

    public static final class Builder {
        private final Component title;
        private final int rows;
        private String permission;
        private long clickCooldownMs = 100L;
        private ItemStack background;
        private ItemStack border;
        private boolean animatedBorder;
        private long refreshTicks;
        private BiConsumer<Player, Session> onTick;
        private final Map<Integer, SlotEntry> slots = new HashMap<>();

        private Builder(Component title, int rows) {
            this.title = Objects.requireNonNull(title, "title");
            this.rows = Math.max(1, Math.min(6, rows));
        }

        public Builder permission(String permission) {
            this.permission = permission;
            return this;
        }

        public Builder clickCooldown(long clickCooldownMs) {
            this.clickCooldownMs = Math.max(0L, clickCooldownMs);
            return this;
        }

        public Builder background(ItemStack background) {
            this.background = background;
            return this;
        }

        public Builder border(ItemStack border) {
            this.border = border;
            return this;
        }

        public Builder animatedBorder(boolean animatedBorder) {
            this.animatedBorder = animatedBorder;
            return this;
        }

        public Builder liveRefresh(long refreshTicks, BiConsumer<Player, Session> onTick) {
            this.refreshTicks = Math.max(0L, refreshTicks);
            this.onTick = onTick;
            return this;
        }

        public Builder slot(int slot, ItemStack item, Consumer<ClickContext> onClick) {
            return slot(slot, s -> item, onClick, null, 0L);
        }

        public Builder dynamic(int slot, Function<Session, ItemStack> renderer, Consumer<ClickContext> onClick) {
            return slot(slot, renderer, onClick, null, 0L);
        }

        public Builder slot(int slot, Function<Session, ItemStack> renderer, Consumer<ClickContext> onClick, String permission, long cooldownMs) {
            if (slot >= 0 && slot < rows * 9) {
                slots.put(slot, new SlotEntry(renderer, onClick, permission, cooldownMs));
            }
            return this;
        }

        public GuiSpec build() {
            return new GuiSpec(this);
        }
    }
}
