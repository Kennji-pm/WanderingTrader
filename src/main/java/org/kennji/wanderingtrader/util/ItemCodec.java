package org.kennji.wanderingtrader.util;

import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Base64;

public final class ItemCodec {
    private ItemCodec() {}

    public static Component displayComponent(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return Component.empty();
        }
        ItemMeta meta = stack.hasItemMeta() ? stack.getItemMeta() : null;
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            return meta.displayName();
        }
        return Component.translatable(stack.getType());
    }

    public static byte[] serialize(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return null;
        }
        return stack.serializeAsBytes();
    }

    public static ItemStack deserialize(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        return ItemStack.deserializeBytes(bytes);
    }

    public static String toBase64(ItemStack stack) {
        byte[] bytes = serialize(stack);
        return bytes == null ? "" : Base64.getEncoder().encodeToString(bytes);
    }

    public static ItemStack fromBase64(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        return deserialize(Base64.getDecoder().decode(encoded.trim()));
    }
}
