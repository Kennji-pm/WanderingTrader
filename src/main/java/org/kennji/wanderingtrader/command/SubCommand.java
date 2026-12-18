package org.kennji.wanderingtrader.command;

import org.bukkit.command.CommandSender;

import java.util.List;

public interface SubCommand {
    String permission();

    boolean playerOnly();

    void execute(CommandSender sender, String[] args);

    default List<String> tabComplete(CommandSender sender, String[] args) {
        return List.of();
    }
}
