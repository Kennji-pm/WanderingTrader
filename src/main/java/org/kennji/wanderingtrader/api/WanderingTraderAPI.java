package org.kennji.wanderingtrader.api;

import org.bukkit.Location;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface WanderingTraderAPI {
    List<TraderTemplate> templates();
    Optional<TraderTemplate> template(UUID id);
    Optional<TraderTemplate> templateBySlug(String slug);
    Collection<TraderInstance> instances();
    Optional<TraderInstance> instance(UUID entityId);
    CompletableFuture<TraderInstance> spawnTrader(String slugOrId, Location location);
    CompletableFuture<Boolean> despawnTrader(UUID entityId);
    CompletableFuture<Boolean> restockInstance(UUID entityId);
}
