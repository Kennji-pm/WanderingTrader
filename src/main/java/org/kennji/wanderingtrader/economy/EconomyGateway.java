package org.kennji.wanderingtrader.economy;

import org.bukkit.entity.Player;

public interface EconomyGateway {
    boolean isMoneyAvailable();
    boolean isPointsAvailable();
    double getMoneyBalance(Player player, String currencyId);
    boolean hasMoney(Player player, double amount, String currencyId);
    boolean withdrawMoney(Player player, double amount, String currencyId);
    boolean depositMoney(Player player, double amount, String currencyId);
    int getPointsBalance(Player player);
    boolean hasPoints(Player player, int amount);
    boolean withdrawPoints(Player player, int amount);
    boolean depositPoints(Player player, int amount);
    String moneySymbol(String currencyId);
    String formatMoney(double amount, String currencyId);
    String providerSummary();

    default String moneySymbol() {
        return moneySymbol(null);
    }

    default String formatMoney(double amount) {
        return formatMoney(amount, null);
    }
}
