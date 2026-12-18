package org.kennji.wanderingtrader.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.util.Permissions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class TraderCommandTree implements CommandExecutor, TabCompleter {
    private final MessageService messages;
    private final PlayerCommandNodes playerNodes;
    private final Map<String, SubCommand> primary = new LinkedHashMap<>();
    private final Map<String, SubCommand> dispatch = new LinkedHashMap<>();

    public TraderCommandTree(
            MessageService messages,
            PlayerCommandNodes playerNodes,
            AdminTemplateCommands templateNodes,
            AdminWorldCommands worldNodes
    ) {
        this.messages = Objects.requireNonNull(messages, "messages");
        this.playerNodes = Objects.requireNonNull(playerNodes, "playerNodes");
        playerNodes.registerInto(primary, dispatch);
        templateNodes.registerInto(primary, dispatch);
        worldNodes.registerInto(primary, dispatch);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.USE)) {
            messages.send(sender, "common.no-permission");
            return true;
        }
        if (args.length == 0) {
            playerNodes.sendHelp(sender);
            return true;
        }
        String key = args[0].toLowerCase(Locale.ROOT);
        SubCommand sub = dispatch.get(key);
        if (sub == null) {
            playerNodes.sendHelp(sender);
            return true;
        }
        if (sub.permission() != null && !sub.permission().isBlank() && !sender.hasPermission(sub.permission())) {
            messages.send(sender, "common.no-permission");
            return true;
        }
        if (sub.playerOnly() && !(sender instanceof Player)) {
            messages.send(sender, "common.player-only");
            return true;
        }
        String[] subArgs = new String[args.length - 1];
        System.arraycopy(args, 1, subArgs, 0, subArgs.length);
        sub.execute(sender, subArgs);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.USE)) {
            return List.of();
        }
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Map.Entry<String, SubCommand> entry : primary.entrySet()) {
                SubCommand sub = entry.getValue();
                if (sub.permission() != null && !sub.permission().isBlank() && !sender.hasPermission(sub.permission())) {
                    continue;
                }
                if (entry.getKey().startsWith(prefix)) {
                    out.add(entry.getKey());
                }
            }
            return out;
        }
        SubCommand sub = dispatch.get(args[0].toLowerCase(Locale.ROOT));
        if (sub == null) {
            return List.of();
        }
        if (sub.permission() != null && !sub.permission().isBlank() && !sender.hasPermission(sub.permission())) {
            return List.of();
        }
        String[] subArgs = new String[args.length - 1];
        System.arraycopy(args, 1, subArgs, 0, subArgs.length);
        return sub.tabComplete(sender, subArgs);
    }
}
