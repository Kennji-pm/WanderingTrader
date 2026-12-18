package org.kennji.wanderingtrader.economy;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.text.DecimalFormat;
import java.util.Collection;
import java.util.function.Supplier;

public final class SoftEconomyBridge implements EconomyGateway {
    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.##");

    private final Supplier<String> defaultCurrency;
    private final Supplier<Boolean> preferExcellent;

    public SoftEconomyBridge(Supplier<String> defaultCurrency, Supplier<Boolean> preferExcellent) {
        this.defaultCurrency = defaultCurrency;
        this.preferExcellent = preferExcellent;
    }

    @Override
    public boolean isMoneyAvailable() {
        return isExcellentLoaded() || isVaultLoaded();
    }

    @Override
    public boolean isPointsAvailable() {
        return getPlayerPointsApi() != null;
    }

    @Override
    public double getMoneyBalance(Player player, String currencyId) {
        if (player == null) return 0.0;
        String currency = resolveCurrency(currencyId);
        if (useExcellent()) {
            return ExcellentHook.balance(player, currency);
        }
        if (isVaultLoaded()) {
            return VaultHook.balance(player);
        }
        return 0.0;
    }

    @Override
    public boolean hasMoney(Player player, double amount, String currencyId) {
        if (amount <= 0.0) return true;
        if (player == null) return false;
        String currency = resolveCurrency(currencyId);
        if (useExcellent()) {
            return ExcellentHook.balance(player, currency) >= amount;
        }
        if (isVaultLoaded()) {
            return VaultHook.has(player, amount);
        }
        return false;
    }

    @Override
    public boolean withdrawMoney(Player player, double amount, String currencyId) {
        if (amount <= 0.0) return true;
        if (player == null) return false;
        String currency = resolveCurrency(currencyId);
        if (useExcellent()) {
            return ExcellentHook.withdraw(player, currency, amount);
        }
        if (isVaultLoaded()) {
            return VaultHook.withdraw(player, amount);
        }
        return false;
    }

    @Override
    public boolean depositMoney(Player player, double amount, String currencyId) {
        if (amount <= 0.0) return true;
        if (player == null) return false;
        String currency = resolveCurrency(currencyId);
        if (useExcellent()) {
            return ExcellentHook.deposit(player, currency, amount);
        }
        if (isVaultLoaded()) {
            return VaultHook.deposit(player, amount);
        }
        return false;
    }

    @Override
    public int getPointsBalance(Player player) {
        if (player == null) return 0;
        Object api = getPlayerPointsApi();
        if (api == null) return 0;
        try {
            Method look = api.getClass().getMethod("look", java.util.UUID.class);
            Object res = look.invoke(api, player.getUniqueId());
            return res instanceof Number n ? n.intValue() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    @Override
    public boolean hasPoints(Player player, int amount) {
        return amount <= 0 || getPointsBalance(player) >= amount;
    }

    @Override
    public boolean withdrawPoints(Player player, int amount) {
        if (amount <= 0) return true;
        if (player == null) return false;
        Object api = getPlayerPointsApi();
        if (api == null) return false;
        try {
            Method take = api.getClass().getMethod("take", java.util.UUID.class, int.class);
            Object res = take.invoke(api, player.getUniqueId(), amount);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean depositPoints(Player player, int amount) {
        if (amount <= 0) return true;
        if (player == null) return false;
        Object api = getPlayerPointsApi();
        if (api == null) return false;
        try {
            Method give = api.getClass().getMethod("give", java.util.UUID.class, int.class);
            Object res = give.invoke(api, player.getUniqueId(), amount);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public String moneySymbol(String currencyId) {
        String c = resolveCurrency(currencyId);
        if (useExcellent()) {
            String resolved = ExcellentHook.symbolOrPrefix(c);
            if (resolved != null && !resolved.isBlank()) {
                return resolved;
            }
        }
        if (isVaultLoaded()) {
            String vaultName = VaultHook.currencyName();
            if (vaultName != null && !vaultName.isBlank()) {
                return vaultName;
            }
            return "$";
        }
        if (c == null || c.isBlank() || c.equalsIgnoreCase("default") || c.equalsIgnoreCase("vault")) {
            return "$";
        }
        return c;
    }

    @Override
    public String formatMoney(double amount, String currencyId) {
        String c = resolveCurrency(currencyId);
        if (useExcellent()) {
            String formatted = ExcellentHook.format(c, amount);
            if (formatted != null && !formatted.isBlank()) {
                return formatted;
            }
        }
        if (isVaultLoaded()) {
            String formatted = VaultHook.format(amount);
            if (formatted != null && !formatted.isBlank()) {
                return formatted;
            }
        }
        String symbol = moneySymbol(c);
        if ("$".equals(symbol)) {
            return "$" + MONEY_FMT.format(amount);
        }
        return MONEY_FMT.format(amount) + " " + symbol;
    }

    @Override
    public String providerSummary() {
        String money = useExcellent()
                ? "ExcellentEconomy (" + resolveCurrency(null) + ")"
                : (isVaultLoaded() ? "Vault" : "None");
        String points = isPointsAvailable() ? "PlayerPoints" : "None";
        return "Money=" + money + ", Points=" + points;
    }

    private boolean useExcellent() {
        if (Boolean.TRUE.equals(preferExcellent.get()) && isExcellentLoaded()) {
            return true;
        }
        return !isVaultLoaded() && isExcellentLoaded();
    }

    private String resolveCurrency(String override) {
        if (override != null && !override.isBlank()) return override.trim();
        String def = defaultCurrency.get();
        return def == null ? "vault" : def.trim();
    }

    private static boolean isVaultLoaded() {
        Plugin p = Bukkit.getPluginManager().getPlugin("Vault");
        return p != null && p.isEnabled() && VaultHook.provider() != null;
    }

    private static boolean isExcellentLoaded() {
        Plugin p = Bukkit.getPluginManager().getPlugin("ExcellentEconomy");
        return p != null && p.isEnabled() && ExcellentHook.api() != null;
    }

    private static Object getPlayerPointsApi() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
        if (plugin == null || !plugin.isEnabled()) return null;
        try {
            Method getApi = plugin.getClass().getMethod("getAPI");
            return getApi.invoke(plugin);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class VaultHook {
        private static Economy provider() {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            return rsp == null ? null : rsp.getProvider();
        }

        private static double balance(Player p) {
            Economy eco = provider();
            return eco == null ? 0.0 : eco.getBalance(p);
        }

        private static boolean has(Player p, double amount) {
            Economy eco = provider();
            return eco != null && eco.has(p, amount);
        }

        private static boolean withdraw(Player p, double amount) {
            Economy eco = provider();
            return eco != null && eco.withdrawPlayer(p, amount).transactionSuccess();
        }

        private static boolean deposit(Player p, double amount) {
            Economy eco = provider();
            return eco != null && eco.depositPlayer(p, amount).transactionSuccess();
        }

        private static String currencyName() {
            Economy eco = provider();
            if (eco == null) return null;
            String plural = eco.currencyNamePlural();
            if (plural != null && !plural.isBlank()) return plural.trim();
            String singular = eco.currencyNameSingular();
            return singular == null || singular.isBlank() ? null : singular.trim();
        }

        private static String format(double amount) {
            Economy eco = provider();
            return eco == null ? null : eco.format(amount);
        }
    }

    private static final class ExcellentHook {
        private static final String API_CLASS = "su.nightexpress.excellenteconomy.api.ExcellentEconomyAPI";

        private static Object api() {
            try {
                Class<?> apiClass = Class.forName(API_CLASS);
                RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(apiClass);
                return rsp == null ? null : rsp.getProvider();
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static Object resolveCurrencyObject(Object api, String currencyId) {
            if (api == null) return null;
            try {
                if (currencyId != null && !currencyId.isBlank()) {
                    Method getCurrency = api.getClass().getMethod("getCurrency", String.class);
                    Object found = getCurrency.invoke(api, currencyId);
                    if (found != null) return found;
                }
                Method getCurrencies = api.getClass().getMethod("getCurrencies");
                Object all = getCurrencies.invoke(api);
                if (all instanceof Collection<?> currencies) {
                    for (Object candidate : currencies) {
                        if (candidate == null) continue;
                        Method isPrimary = candidate.getClass().getMethod("isPrimary");
                        if (Boolean.TRUE.equals(isPrimary.invoke(candidate))) {
                            return candidate;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        private static String symbolOrPrefix(String currencyId) {
            Object api = api();
            Object currency = resolveCurrencyObject(api, currencyId);
            if (currency == null) return null;
            String symbol = invokeString(currency, "getSymbol");
            if (symbol != null && !symbol.isBlank()) return symbol;
            String prefix = invokeString(currency, "getPrefix");
            if (prefix != null && !prefix.isBlank()) return prefix;
            String name = invokeString(currency, "getName");
            return name != null && !name.isBlank() ? name : null;
        }

        private static String format(String currencyId, double amount) {
            Object api = api();
            Object currency = resolveCurrencyObject(api, currencyId);
            if (currency == null) return null;
            try {
                Method format = currency.getClass().getMethod("format", double.class);
                Object res = format.invoke(currency, amount);
                return res instanceof String s && !s.isBlank() ? s : null;
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static String invokeString(Object target, String methodName) {
            try {
                Method m = target.getClass().getMethod(methodName);
                Object res = m.invoke(target);
                return res instanceof String s ? s : null;
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static double balance(Player p, String currency) {
            Object api = api();
            if (api == null) return 0.0;
            try {
                Method m = api.getClass().getMethod("getBalance", Player.class, String.class);
                Object res = m.invoke(api, p, currency);
                return res instanceof Number n ? n.doubleValue() : 0.0;
            } catch (Throwable ignored) {
                return 0.0;
            }
        }

        private static boolean withdraw(Player p, String currency, double amount) {
            Object api = api();
            if (api == null) return false;
            try {
                Method m = api.getClass().getMethod("withdraw", Player.class, String.class, double.class);
                Object res = m.invoke(api, p, currency, amount);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static boolean deposit(Player p, String currency, double amount) {
            Object api = api();
            if (api == null) return false;
            try {
                Method m = api.getClass().getMethod("deposit", Player.class, String.class, double.class);
                Object res = m.invoke(api, p, currency, amount);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
                return false;
            }
        }
    }
}
