package org.kennji.wanderingtrader.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelValidationTest {
    @Test
    void rarityTierDefaultsAndParsing() {
        assertEquals(RarityTier.COMMON, RarityTier.parse("unknown", RarityTier.COMMON));
        assertEquals(RarityTier.MYTHIC, RarityTier.parse("mythic", RarityTier.COMMON));
        assertTrue(RarityTier.COMMON.defaultBadge().contains("Common"));
        assertTrue(RarityTier.MYTHIC.defaultBadge().contains("MYTHIC"));
    }

    @Test
    void traderInstanceTracksStateAndCoordinates() {
        UUID entityId = UUID.randomUUID();
        UUID templateId = UUID.randomUUID();
        TraderInstance instance = new TraderInstance(
                entityId, templateId, "world", 10.0, 64.0, 20.0,
                10.0, 64.0, 20.0, TraderInstance.SpawnSource.MANUAL, List.of(),
                1_000L, 61_000L, 0L, false, TraderInstance.InstanceState.ACTIVE
        );
        TraderInstance moved = instance.withPosition("world_nether", 5.0, 70.0, -5.0);
        assertEquals("world_nether", moved.worldName());
        assertEquals(5.0, moved.x());
        assertTrue(moved.withWarningSent(true).warningSent());
    }

    @Test
    void traderTemplateNormalizesAndRejectsInvalidSlug() {
        assertEquals("invalid_slug", TraderTemplate.normalizeSlug("Invalid Slug!"));
        assertThrows(IllegalArgumentException.class, () -> new TraderTemplate(
                UUID.randomUUID(), "!!!", "Trader",
                RarityTier.RARE, TradeMode.CUSTOM_GUI, BehaviorProfile.WANDER_ANCHORED,
                OfferPoolMode.FIXED, 0, true, 16, false, true,
                false, 60, -1.0, 10, 0, 0, 0, 5, false,
                SpawnRules.defaults(), VisualProfile.defaultsFor(RarityTier.RARE), List.of(), List.of(),
                1L, 1_000L, 1_000L
        ));
    }
}
