package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.model.RarityTier;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public final class GuiTheme {
    private static final int[] DEFAULT_CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final JavaPlugin plugin;
    private final MessageService messages;
    private final GuiManager guiManager;
    private FileConfiguration guiConfig;

    public GuiTheme(JavaPlugin plugin, MessageService messages, GuiManager guiManager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.guiManager = Objects.requireNonNull(guiManager, "guiManager");
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "gui.yml");
        if (!file.exists()) {
            plugin.saveResource("gui.yml", false);
        }
        this.guiConfig = YamlConfiguration.loadConfiguration(file);
    }

    public FileConfiguration config() {
        return guiConfig;
    }

    public MessageService messages() {
        return messages;
    }

    public GuiManager guiManager() {
        return guiManager;
    }

    public int rows(String section) {
        int size = guiConfig.getInt(section + ".size", 54);
        return Math.max(1, Math.min(6, (size + 8) / 9));
    }

    public int slot(String path, int fallback) {
        return guiConfig.getInt(path, fallback);
    }

    public int[] contentSlots(String section) {
        List<Integer> raw = guiConfig.getIntegerList(section + ".content-slots");
        if (raw.isEmpty()) {
            return DEFAULT_CONTENT_SLOTS.clone();
        }
        return raw.stream().mapToInt(Integer::intValue).toArray();
    }

    public String str(String path, String fallback) {
        String val = guiConfig.getString(path);
        return val == null ? fallback : val;
    }

    public List<String> strList(String path) {
        return guiConfig.getStringList(path);
    }

    public Material material(String path, Material fallback) {
        Material m = Material.matchMaterial(guiConfig.getString(path, ""));
        return m == null || m.isAir() ? fallback : m;
    }

    public GuiSpec.Builder newScreen(String rawTitle, int rows, boolean animatedBorder) {
        Component title = nonItalic(messages.parse(rawTitle == null ? "" : rawTitle));
        return GuiSpec.builder(title, rows)
                .clickCooldown(100L)
                .background(staticItem("common.filler", Material.BLACK_STAINED_GLASS_PANE))
                .border(staticItem("common.border", Material.GRAY_STAINED_GLASS_PANE))
                .animatedBorder(animatedBorder);
    }

    public ItemStack staticItem(String section, Material fallbackMat) {
        Material mat = material(section + ".material", fallbackMat);
        String name = str(section + ".name", " ");
        List<String> lore = strList(section + ".lore");
        return renderCustomItem(mat, name, lore, Map.of(), Map.of());
    }

    public ItemStack confirmItem(String section, Material fallbackMat) {
        Material mat = material(section + ".material", fallbackMat);
        String name = str(section + ".confirm-name", messages.getRaw("editor.confirm-click", ""));
        ItemStack stack = renderCustomItem(mat, name, List.of(), Map.of(), Map.of());
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public ItemStack renderItem(String section, Map<String, String> texts, Map<String, Component> comps) {
        Material mat = material(section + ".material", Material.PAPER);
        String rawName = str(section + ".name", " ");
        List<String> rawLore = strList(section + ".lore");
        return renderCustomItem(mat, rawName, rawLore, texts, comps);
    }

    public ItemStack renderCustomItem(
            Material mat,
            String rawName,
            List<String> rawLore,
            Map<String, String> texts,
            Map<String, Component> comps
    ) {
        ItemStack stack = new ItemStack(mat == null || mat.isAir() ? Material.PAPER : mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(nonItalic(messages.parse(rawName == null ? " " : rawName, texts, comps)));
            if (rawLore != null && !rawLore.isEmpty()) {
                meta.lore(parseLines(rawLore, texts, comps));
            }
            meta.addItemFlags(ItemFlag.values());
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public List<Component> parseLines(
            List<String> rawLines,
            Map<String, String> texts,
            Map<String, Component> comps
    ) {
        List<Component> out = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            out.add(nonItalic(messages.parse(line, texts, comps)));
        }
        return out;
    }

    public void appendLore(ItemStack stack, List<Component> extraLines) {
        if (stack == null || extraLines == null || extraLines.isEmpty()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return;
        }
        List<Component> existing = meta.lore();
        List<Component> combined = new ArrayList<>();
        if (existing != null) {
            combined.addAll(existing);
            if (!existing.isEmpty()) {
                combined.add(Component.empty());
            }
        }
        for (Component line : extraLines) {
            combined.add(nonItalic(line));
        }
        meta.lore(combined);
        stack.setItemMeta(meta);
    }

    public void addCloseButton(GuiSpec.Builder spec, String section, int fallbackSlot) {
        spec.slot(slot(section + ".close.slot", fallbackSlot),
                staticItem(section + ".close", Material.BARRIER),
                click -> click.player().closeInventory());
    }

    public void addPagination(
            GuiSpec.Builder spec,
            String section,
            int currentPage,
            int totalPages,
            IntConsumer navigatePage
    ) {
        if (currentPage > 1) {
            spec.dynamic(slot(section + ".previous.slot", 45),
                    s -> renderItem(section + ".previous", Map.of(), Map.of()),
                    click -> navigatePage.accept(currentPage - 1));
        }
        if (currentPage < totalPages) {
            spec.dynamic(slot(section + ".next.slot", 53),
                    s -> renderItem(section + ".next", Map.of(), Map.of()),
                    click -> navigatePage.accept(currentPage + 1));
        }
    }

    public void addBackButton(GuiSpec.Builder spec, String section, int fallbackSlot, Consumer<Player> onBack) {
        spec.dynamic(slot(section + ".back.slot", fallbackSlot),
                s -> renderItem(section + ".back", Map.of(), Map.of()),
                click -> onBack.accept(click.player()));
    }

    public String toggleRaw(boolean enabled) {
        return messages.getRaw(enabled ? "editor.toggle-on" : "editor.toggle-off", "");
    }

    public Component toggleComponent(boolean enabled) {
        return messages.parse(toggleRaw(enabled));
    }

    public String rarityRaw(RarityTier tier) {
        String key = "rarity." + tier.name().toLowerCase(Locale.ROOT);
        String raw = messages.getRaw(key, "");
        return raw.isBlank() ? tier.defaultBadge() : raw;
    }

    public Component rarityComponent(RarityTier tier) {
        return messages.parse(rarityRaw(tier));
    }

    public String formatTitle(String path, Map<String, String> vars) {
        String title = str(path, "");
        if (vars != null) {
            for (Map.Entry<String, String> e : vars.entrySet()) {
                title = title.replace("{" + e.getKey() + "}", Objects.requireNonNullElse(e.getValue(), ""));
            }
        }
        return title;
    }

    public static int totalPages(int itemCount, int pageSize) {
        if (pageSize <= 0 || itemCount <= 0) {
            return 1;
        }
        return (itemCount + pageSize - 1) / pageSize;
    }

    public static Component nonItalic(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String plainText(String miniMessage) {
        return miniMessage == null ? "" : miniMessage.replaceAll("<[^>]*>", "").trim();
    }
}
