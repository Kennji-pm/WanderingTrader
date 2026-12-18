package org.kennji.wanderingtrader.model;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class TradeOffer {
    private final UUID offerId;
    private final ItemStack ingredientOne;
    private final ItemStack ingredientTwo;
    private final ItemStack result;
    private final String coreItemResult;
    private final double costMoney;
    private final String currencyId;
    private final int costPoints;
    private final double weight;
    private final int maxUses;
    private final int playerMaxUses;
    private final int cooldownSeconds;
    private final boolean experienceReward;
    private final float priceMultiplier;
    private final double minPriceFactor;
    private final double maxPriceFactor;
    private final String requiredPermission;
    private final List<String> commands;

    public TradeOffer(
            UUID offerId,
            ItemStack ingredientOne,
            ItemStack ingredientTwo,
            ItemStack result,
            String coreItemResult,
            double costMoney,
            String currencyId,
            int costPoints,
            double weight,
            int maxUses,
            int playerMaxUses,
            int cooldownSeconds,
            boolean experienceReward,
            float priceMultiplier,
            double minPriceFactor,
            double maxPriceFactor,
            String requiredPermission,
            List<String> commands
    ) {
        this.offerId = Objects.requireNonNullElseGet(offerId, UUID::randomUUID);
        this.ingredientOne = ingredientOne == null || ingredientOne.getType().isAir() ? null : ingredientOne.clone();
        this.ingredientTwo = ingredientTwo == null || ingredientTwo.getType().isAir() ? null : ingredientTwo.clone();
        if (result == null || result.getType().isAir()) {
            throw new IllegalArgumentException("result cannot be empty");
        }
        this.result = result.clone();
        this.coreItemResult = normalizeBlank(coreItemResult);
        if (!Double.isFinite(costMoney) || costMoney < 0.0) {
            throw new IllegalArgumentException("costMoney must be finite and >= 0");
        }
        this.costMoney = costMoney;
        this.currencyId = normalizeBlank(currencyId);
        if (costPoints < 0) {
            throw new IllegalArgumentException("costPoints must be >= 0");
        }
        this.costPoints = costPoints;
        if (this.ingredientOne == null && this.costMoney <= 0.0 && this.costPoints <= 0) {
            throw new IllegalArgumentException("Offer requires an ingredient, money cost, or points cost");
        }
        if (!Double.isFinite(weight) || weight <= 0.0) {
            throw new IllegalArgumentException("weight must be finite and > 0");
        }
        this.weight = weight;
        if (maxUses < 1) {
            throw new IllegalArgumentException("maxUses must be >= 1");
        }
        this.maxUses = maxUses;
        this.playerMaxUses = Math.max(0, playerMaxUses);
        this.cooldownSeconds = Math.max(0, cooldownSeconds);
        this.experienceReward = experienceReward;
        if (!Float.isFinite(priceMultiplier) || priceMultiplier < 0.0f) {
            throw new IllegalArgumentException("priceMultiplier must be finite and >= 0");
        }
        this.priceMultiplier = priceMultiplier;
        double minF = Double.isFinite(minPriceFactor) ? Math.max(0.1, minPriceFactor) : 0.5;
        double maxF = Double.isFinite(maxPriceFactor) ? Math.max(minF, maxPriceFactor) : 3.0;
        this.minPriceFactor = minF;
        this.maxPriceFactor = maxF;
        this.requiredPermission = normalizeBlank(requiredPermission);
        this.commands = commands == null ? List.of() : List.copyOf(commands);
    }

    public UUID offerId() { return offerId; }
    public ItemStack ingredientOne() { return ingredientOne == null ? null : ingredientOne.clone(); }
    public ItemStack ingredientTwo() { return ingredientTwo == null ? null : ingredientTwo.clone(); }
    public ItemStack result() { return result.clone(); }
    public String coreItemResult() { return coreItemResult; }
    public double costMoney() { return costMoney; }
    public String currencyId() { return currencyId; }
    public int costPoints() { return costPoints; }
    public double weight() { return weight; }
    public int maxUses() { return maxUses; }
    public int playerMaxUses() { return playerMaxUses; }
    public int cooldownSeconds() { return cooldownSeconds; }
    public boolean experienceReward() { return experienceReward; }
    public float priceMultiplier() { return priceMultiplier; }
    public double minPriceFactor() { return minPriceFactor; }
    public double maxPriceFactor() { return maxPriceFactor; }
    public String requiredPermission() { return requiredPermission; }
    public List<String> commands() { return commands; }

    public boolean supportsVanillaRecipe() {
        return ingredientOne != null && costMoney <= 0.0 && costPoints <= 0 && cooldownSeconds == 0 && requiredPermission == null;
    }

    public double effectiveMoneyPrice(double demandFactor, boolean dynamicPricing) {
        if (costMoney <= 0.0) return 0.0;
        if (!dynamicPricing || priceMultiplier <= 0.0f) return costMoney;
        double factor = clampFactor(1.0 + demandFactor * priceMultiplier);
        return Math.round(costMoney * factor * 100.0) / 100.0;
    }

    public int effectivePointsPrice(double demandFactor, boolean dynamicPricing) {
        if (costPoints <= 0) return 0;
        if (!dynamicPricing || priceMultiplier <= 0.0f) return costPoints;
        double factor = clampFactor(1.0 + demandFactor * priceMultiplier);
        return Math.max(1, (int) Math.round(costPoints * factor));
    }

    private double clampFactor(double factor) {
        return Math.max(minPriceFactor, Math.min(maxPriceFactor, factor));
    }

    public MerchantRecipe toRecipe(int villagerExperience, ItemStack resolvedResult) {
        if (ingredientOne == null) {
            throw new IllegalStateException("Cannot build vanilla MerchantRecipe without ingredientOne");
        }
        ItemStack out = resolvedResult == null || resolvedResult.getType().isAir() ? result() : resolvedResult.clone();
        MerchantRecipe recipe = new MerchantRecipe(out, 0, maxUses, experienceReward,
                Math.max(0, villagerExperience), priceMultiplier);
        List<ItemStack> ingredients = new ArrayList<>(2);
        ingredients.add(ingredientOne());
        if (ingredientTwo != null) {
            ingredients.add(ingredientTwo());
        }
        recipe.setIngredients(ingredients);
        return recipe;
    }

    public TradeOffer withOfferId(UUID newId) {
        return new TradeOffer(newId, ingredientOne, ingredientTwo, result, coreItemResult, costMoney,
                currencyId, costPoints, weight, maxUses, playerMaxUses, cooldownSeconds, experienceReward,
                priceMultiplier, minPriceFactor, maxPriceFactor, requiredPermission, commands);
    }

    public TradeOffer copy() {
        return new TradeOffer(offerId, ingredientOne, ingredientTwo, result, coreItemResult, costMoney,
                currencyId, costPoints, weight, maxUses, playerMaxUses, cooldownSeconds, experienceReward,
                priceMultiplier, minPriceFactor, maxPriceFactor, requiredPermission, commands);
    }

    private static String normalizeBlank(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
