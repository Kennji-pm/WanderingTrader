package org.kennji.wanderingtrader.service;

import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.random.RandomGenerator;

public final class OfferPoolSelector {
    public List<UUID> selectActiveOfferIds(TraderTemplate template, RandomGenerator random) {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(random, "random");
        List<TradeOffer> offers = template.offers();
        if (offers.isEmpty()) {
            return List.of();
        }
        int poolSize = template.offerPoolSize();
        if (template.offerPoolMode() == OfferPoolMode.FIXED || poolSize <= 0 || poolSize >= offers.size()) {
            return offers.stream().map(TradeOffer::offerId).toList();
        }
        List<TradeOffer> pool = new ArrayList<>(offers);
        List<UUID> selected = new ArrayList<>(poolSize);
        for (int i = 0; i < poolSize && !pool.isEmpty(); i++) {
            TradeOffer chosen = pickWeighted(pool, random);
            selected.add(chosen.offerId());
        }
        return List.copyOf(selected);
    }

    public List<TradeOffer> resolveActiveOffers(TraderTemplate template, TraderInstance instance) {
        Objects.requireNonNull(template, "template");
        List<TradeOffer> all = template.offers();
        if (all.isEmpty()) {
            return List.of();
        }
        if (instance == null || instance.activeOfferIds().isEmpty()) {
            return defaultSlice(template, all);
        }
        Map<UUID, TradeOffer> byId = new LinkedHashMap<>(all.size() * 2);
        for (TradeOffer offer : all) {
            byId.put(offer.offerId(), offer);
        }
        List<TradeOffer> active = new ArrayList<>(instance.activeOfferIds().size());
        for (UUID offerId : instance.activeOfferIds()) {
            TradeOffer match = byId.get(offerId);
            if (match != null) {
                active.add(match);
            }
        }
        return active.isEmpty() ? defaultSlice(template, all) : List.copyOf(active);
    }

    public double effectiveDemand(InstanceOfferStock stock, double decayPerMinute, long nowMillis) {
        if (stock == null || stock.currentDemand() <= 0.0) {
            return 0.0;
        }
        long elapsedMillis = Math.max(0L, nowMillis - stock.lastTradedAt());
        double elapsedMinutes = elapsedMillis / 60_000.0;
        double decayed = stock.currentDemand() - elapsedMinutes * Math.max(0.0, decayPerMinute);
        return Math.max(0.0, decayed);
    }

    public double effectiveMoneyPrice(
            TradeOffer offer,
            TraderTemplate template,
            InstanceOfferStock stock,
            double decayPerMinute,
            long nowMillis
    ) {
        double demand = effectiveDemand(stock, decayPerMinute, nowMillis);
        return offer.effectiveMoneyPrice(demand, template.dynamicPricingEnabled());
    }

    public int effectivePointsPrice(
            TradeOffer offer,
            TraderTemplate template,
            InstanceOfferStock stock,
            double decayPerMinute,
            long nowMillis
    ) {
        double demand = effectiveDemand(stock, decayPerMinute, nowMillis);
        return offer.effectivePointsPrice(demand, template.dynamicPricingEnabled());
    }

    private List<TradeOffer> defaultSlice(TraderTemplate template, List<TradeOffer> all) {
        int poolSize = template.offerPoolSize();
        if (template.offerPoolMode() == OfferPoolMode.RANDOM_WEIGHTED && poolSize > 0 && poolSize < all.size()) {
            return List.copyOf(all.subList(0, poolSize));
        }
        return all;
    }

    private TradeOffer pickWeighted(List<TradeOffer> pool, RandomGenerator random) {
        double totalWeight = 0.0;
        for (TradeOffer offer : pool) {
            totalWeight += Math.max(0.0001, offer.weight());
        }
        double roll = random.nextDouble() * totalWeight;
        double acc = 0.0;
        for (int i = 0; i < pool.size(); i++) {
            acc += Math.max(0.0001, pool.get(i).weight());
            if (acc >= roll) {
                return pool.remove(i);
            }
        }
        return pool.remove(pool.size() - 1);
    }
}
