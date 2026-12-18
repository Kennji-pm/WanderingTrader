package org.kennji.wanderingtrader.service;

import org.kennji.wanderingtrader.database.StockUsageRepository;
import org.kennji.wanderingtrader.database.StockUsageRepository.StockKey;
import org.kennji.wanderingtrader.database.StockUsageRepository.UsageKey;
import org.kennji.wanderingtrader.database.StockUsageRepository.UsageRecord;
import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.TradeLedgerEntry;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderTemplate;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class StockUsageService {
    private final StockUsageRepository repository;
    private final Logger logger;
    private final ConcurrentHashMap<StockKey, InstanceOfferStock> stocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UsageKey, UsageRecord> usages = new ConcurrentHashMap<>();
    private final Object reservationLock = new Object();

    public StockUsageService(StockUsageRepository repository, Logger logger) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public void replaceCache(
            Map<StockKey, InstanceOfferStock> loadedStocks,
            Map<UsageKey, UsageRecord> loadedUsages
    ) {
        synchronized (reservationLock) {
            stocks.clear();
            if (loadedStocks != null) {
                stocks.putAll(loadedStocks);
            }
            usages.clear();
            if (loadedUsages != null) {
                usages.putAll(loadedUsages);
            }
        }
    }

    public InstanceOfferStock stock(UUID instanceId, UUID offerId) {
        if (instanceId == null || offerId == null) {
            return null;
        }
        return stocks.get(new StockKey(instanceId, offerId));
    }

    public int instanceOfferUsed(UUID instanceId, UUID offerId) {
        InstanceOfferStock s = stock(instanceId, offerId);
        return s == null ? 0 : s.globalUsed();
    }

    public int globalUses(UUID templateId) {
        return usageUses(templateId.toString(), StockUsageRepository.ALL_OFFERS_KEY, StockUsageRepository.GLOBAL_KEY);
    }

    public int playerUses(UUID templateId, UUID playerUuid) {
        return usageUses(templateId.toString(), StockUsageRepository.ALL_OFFERS_KEY, playerUuid.toString());
    }

    public int playerOfferUses(UUID templateId, UUID offerId, UUID playerUuid) {
        return usageUses(templateId.toString(), offerId.toString(), playerUuid.toString());
    }

    public int totalPlayerTrades(UUID playerUuid) {
        String pid = playerUuid.toString();
        int total = 0;
        for (Map.Entry<UsageKey, UsageRecord> entry : usages.entrySet()) {
            UsageKey key = entry.getKey();
            if (StockUsageRepository.ALL_OFFERS_KEY.equals(key.offerId()) && pid.equals(key.playerUuid())) {
                total = saturatedAdd(total, entry.getValue().uses());
            }
        }
        return total;
    }

    public long remainingCooldownSeconds(
            UUID templateId,
            UUID offerId,
            UUID playerUuid,
            int cooldownSeconds,
            long nowMillis
    ) {
        if (cooldownSeconds <= 0) {
            return 0L;
        }
        UsageRecord record = usages.get(new UsageKey(
                templateId.toString(),
                offerId.toString(),
                playerUuid.toString()
        ));
        if (record == null || record.lastTradeAt() <= 0L) {
            return 0L;
        }
        long unlockAt = record.lastTradeAt() + cooldownSeconds * 1000L;
        if (unlockAt <= nowMillis) {
            return 0L;
        }
        return (unlockAt - nowMillis + 999L) / 1000L;
    }

    public ReservationResult reserve(
            UUID instanceId,
            TraderTemplate template,
            TradeOffer offer,
            UUID playerUuid,
            String playerName,
            int quantity,
            double demandIncrement,
            long nowMillis
    ) {
        int safeQty = Math.max(1, quantity);
        synchronized (reservationLock) {
            if (template.globalMaxTrades() > 0 && globalUses(template.id()) + safeQty > template.globalMaxTrades()) {
                return ReservationResult.denied("trade.global-limit", 0L);
            }
            if (template.playerMaxTrades() > 0 && playerUses(template.id(), playerUuid) + safeQty > template.playerMaxTrades()) {
                return ReservationResult.denied("trade.player-limit", 0L);
            }
            InstanceOfferStock existingStock = stocks.get(new StockKey(instanceId, offer.offerId()));
            int currentOfferUsed = existingStock == null ? 0 : existingStock.globalUsed();
            if (currentOfferUsed + safeQty > offer.maxUses()) {
                return ReservationResult.denied("trade.offer-stock-out", 0L);
            }
            if (offer.playerMaxUses() > 0 && playerOfferUses(template.id(), offer.offerId(), playerUuid) + safeQty > offer.playerMaxUses()) {
                return ReservationResult.denied("trade.offer-player-limit", 0L);
            }
            long cooldownRemaining = remainingCooldownSeconds(template.id(), offer.offerId(), playerUuid, offer.cooldownSeconds(), nowMillis);
            if (cooldownRemaining > 0L) {
                return ReservationResult.denied("trade.offer-cooldown", cooldownRemaining);
            }

            String tid = template.id().toString();
            String oid = offer.offerId().toString();
            String pid = playerUuid.toString();

            UsageKey globalKey = new UsageKey(tid, StockUsageRepository.ALL_OFFERS_KEY, StockUsageRepository.GLOBAL_KEY);
            UsageKey playerTemplateKey = new UsageKey(tid, StockUsageRepository.ALL_OFFERS_KEY, pid);
            UsageKey playerOfferKey = new UsageKey(tid, oid, pid);
            StockKey stockKey = new StockKey(instanceId, offer.offerId());

            UsageRecord prevGlobal = usages.get(globalKey);
            UsageRecord prevPlayerTemplate = usages.get(playerTemplateKey);
            UsageRecord prevPlayerOffer = usages.get(playerOfferKey);

            double nextDemand = (existingStock == null ? 0.0 : existingStock.currentDemand()) + demandIncrement * safeQty;
            stocks.put(stockKey, new InstanceOfferStock(
                    instanceId,
                    offer.offerId(),
                    saturatedAdd(currentOfferUsed, safeQty),
                    nextDemand,
                    nowMillis
            ));
            incrementUsageRecord(globalKey, safeQty, nowMillis);
            incrementUsageRecord(playerTemplateKey, safeQty, nowMillis);
            incrementUsageRecord(playerOfferKey, safeQty, nowMillis);

            return ReservationResult.granted(new Reservation(
                    instanceId,
                    template.id(),
                    offer.offerId(),
                    playerUuid,
                    playerName,
                    safeQty,
                    demandIncrement,
                    nowMillis,
                    existingStock,
                    prevGlobal,
                    prevPlayerTemplate,
                    prevPlayerOffer
            ));
        }
    }

    public void release(Reservation reservation) {
        if (reservation == null) {
            return;
        }
        synchronized (reservationLock) {
            StockKey stockKey = new StockKey(reservation.instanceId(), reservation.offerId());
            if (reservation.previousStock() == null) {
                stocks.remove(stockKey);
            } else {
                stocks.put(stockKey, reservation.previousStock());
            }

            String tid = reservation.templateId().toString();
            String oid = reservation.offerId().toString();
            String pid = reservation.playerUuid().toString();

            restoreUsage(new UsageKey(tid, StockUsageRepository.ALL_OFFERS_KEY, StockUsageRepository.GLOBAL_KEY), reservation.previousGlobal());
            restoreUsage(new UsageKey(tid, StockUsageRepository.ALL_OFFERS_KEY, pid), reservation.previousPlayerTemplate());
            restoreUsage(new UsageKey(tid, oid, pid), reservation.previousPlayerOffer());
        }
    }

    public CompletableFuture<Void> commit(Reservation reservation, double moneySpent, int pointsSpent) {
        return repository.commitTrade(
                reservation.instanceId(),
                reservation.templateId(),
                reservation.offerId(),
                reservation.playerUuid(),
                reservation.playerName(),
                reservation.quantity(),
                moneySpent,
                pointsSpent,
                reservation.demandIncrement(),
                reservation.reservedAtMillis()
        ).whenComplete((ignored, err) -> {
            if (err != null) {
                logger.log(Level.SEVERE, "Failed to commit trade ledger/stock to database for offer " + reservation.offerId(), err);
            }
        });
    }

    public CompletableFuture<Void> resetInstanceStock(UUID instanceId) {
        synchronized (reservationLock) {
            stocks.keySet().removeIf(k -> k.instanceId().equals(instanceId));
        }
        return repository.resetInstanceStock(instanceId);
    }

    public CompletableFuture<Void> resetAllUsage(UUID templateId) {
        String tid = templateId.toString();
        synchronized (reservationLock) {
            usages.keySet().removeIf(k -> tid.equals(k.scopeId()));
        }
        return repository.clearTemplateUsage(templateId);
    }

    public CompletableFuture<Void> resetGlobalUsage(UUID templateId) {
        String tid = templateId.toString();
        synchronized (reservationLock) {
            usages.keySet().removeIf(k -> tid.equals(k.scopeId()) && StockUsageRepository.GLOBAL_KEY.equals(k.playerUuid()));
        }
        return repository.clearGlobalUsage(templateId);
    }

    public CompletableFuture<Void> resetPlayerUsage(UUID templateId, UUID playerUuid) {
        String tid = templateId.toString();
        String pid = playerUuid.toString();
        synchronized (reservationLock) {
            usages.keySet().removeIf(k -> tid.equals(k.scopeId()) && pid.equals(k.playerUuid()));
        }
        return repository.clearPlayerUsage(templateId, playerUuid);
    }

    public CompletableFuture<List<TradeLedgerEntry>> fetchPlayerHistory(UUID playerUuid, int page, int pageSize) {
        return repository.fetchPlayerHistory(playerUuid, page, pageSize);
    }

    private int usageUses(String scopeId, String offerId, String playerUuid) {
        UsageRecord record = usages.get(new UsageKey(scopeId, offerId, playerUuid));
        return record == null ? 0 : record.uses();
    }

    private void incrementUsageRecord(UsageKey key, int delta, long nowMillis) {
        UsageRecord prev = usages.get(key);
        int base = prev == null ? 0 : prev.uses();
        usages.put(key, new UsageRecord(saturatedAdd(base, delta), nowMillis));
    }

    private void restoreUsage(UsageKey key, UsageRecord previous) {
        if (previous == null) {
            usages.remove(key);
        } else {
            usages.put(key, previous);
        }
    }

    private static int saturatedAdd(int current, int delta) {
        if (current > Integer.MAX_VALUE - delta) {
            return Integer.MAX_VALUE;
        }
        return current + delta;
    }

    public record Reservation(
            UUID instanceId,
            UUID templateId,
            UUID offerId,
            UUID playerUuid,
            String playerName,
            int quantity,
            double demandIncrement,
            long reservedAtMillis,
            InstanceOfferStock previousStock,
            UsageRecord previousGlobal,
            UsageRecord previousPlayerTemplate,
            UsageRecord previousPlayerOffer
    ) {}

    public record ReservationResult(boolean allowed, String denialMessageKey, long cooldownSeconds, Reservation reservation) {
        public static ReservationResult granted(Reservation reservation) {
            return new ReservationResult(true, null, 0L, reservation);
        }

        public static ReservationResult denied(String key, long cooldownSeconds) {
            return new ReservationResult(false, key, cooldownSeconds, null);
        }
    }
}
