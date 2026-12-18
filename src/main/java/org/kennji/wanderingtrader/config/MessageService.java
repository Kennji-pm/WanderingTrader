package org.kennji.wanderingtrader.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class MessageService {
    private final JavaPlugin plugin;
    private final MiniMessage miniMessage;
    private volatile YamlConfiguration config;

    public MessageService(JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.miniMessage = MiniMessage.miniMessage();
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        try (InputStream in = plugin.getResource("messages.yml")) {
            if (in != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
                loaded.setDefaults(defaults);
            }
        } catch (Exception ignored) {
        }
        this.config = loaded;
    }

    public Component parse(String miniMessageText) {
        return parse(miniMessageText, Map.of(), Map.of());
    }

    public Component parse(String miniMessageText, Map<String, String> strArgs, Map<String, Component> compArgs) {
        if (miniMessageText == null || miniMessageText.isEmpty()) {
            return Component.empty();
        }
        String text = miniMessageText;
        if (strArgs != null && !strArgs.isEmpty()) {
            for (Map.Entry<String, String> entry : strArgs.entrySet()) {
                String k = entry.getKey();
                if (k == null) continue;
                String v = Objects.requireNonNullElse(entry.getValue(), "");
                text = text.replace("{" + k + "}", v);
            }
        }
        if (compArgs == null || compArgs.isEmpty()) {
            return miniMessage.deserialize(text);
        }
        List<TagResolver> resolvers = new ArrayList<>(compArgs.size());
        int idx = 0;
        for (Map.Entry<String, Component> entry : compArgs.entrySet()) {
            String k = entry.getKey();
            if (k == null) continue;
            String tagName = "wt_comp_" + idx++;
            text = text.replace("{" + k + "}", "<" + tagName + ">");
            Component comp = Objects.requireNonNullElse(entry.getValue(), Component.empty());
            resolvers.add(Placeholder.component(tagName, comp));
        }
        return miniMessage.deserialize(text, TagResolver.resolver(resolvers));
    }

    public String getRaw(String key) {
        return getRaw(key, "");
    }

    public String getRaw(String key, String def) {
        YamlConfiguration cfg = this.config;
        if (cfg == null || key == null) return def;
        return cfg.getString(key, def);
    }

    public List<String> getRawList(String key) {
        YamlConfiguration cfg = this.config;
        if (cfg == null || key == null) return List.of();
        return List.copyOf(cfg.getStringList(key));
    }

    public Component getMessage(String key) {
        return getMessage(key, Map.of(), Map.of());
    }

    public Component getMessage(String key, Map<String, String> strArgs) {
        return getMessage(key, strArgs, Map.of());
    }

    public Component getMessage(String key, Map<String, String> strArgs, Map<String, Component> compArgs) {
        String raw = getRaw(key, key);
        return parse(raw, strArgs, compArgs);
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of(), Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> strArgs) {
        send(sender, key, strArgs, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> strArgs, Map<String, Component> compArgs) {
        if (sender == null) return;
        String prefixRaw = getRaw("prefix", "");
        Component body = getMessage(key, strArgs, compArgs);
        if (prefixRaw == null || prefixRaw.isEmpty()) {
            sender.sendMessage(body);
            return;
        }
        Component prefix = parse(prefixRaw);
        sender.sendMessage(prefix.append(body));
    }
}
