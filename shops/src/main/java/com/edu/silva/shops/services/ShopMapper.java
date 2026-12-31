package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.response.FinanceSettingsResponseDTO;
import com.edu.silva.shops.domain.dtos.response.PendingItemDTO;
import com.edu.silva.shops.domain.dtos.response.PriceObservationDTO;
import com.edu.silva.shops.domain.dtos.response.ProductWithLastPriceDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseListDTO;
import com.edu.silva.shops.domain.entities.FinanceSettings;
import com.edu.silva.shops.domain.entities.PendingItem;
import com.edu.silva.shops.domain.entities.Product;
import com.edu.silva.shops.domain.entities.PurchaseItem;
import com.edu.silva.shops.domain.entities.PurchaseList;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class ShopMapper {

    private ShopMapper() {
    }

    public static ProductWithLastPriceDTO productWithLastPrice(Product product, BigDecimal lastPrice) {
        return new ProductWithLastPriceDTO(
                product.getId(),
                product.getName(),
                product.getUnit(),
                product.getCategory(),
                lastPrice);
    }

    public static PendingItemDTO pendingItem(PendingItem item) {
        Product product = item.getProduct();
        return new PendingItemDTO(
                item.getId(),
                product.getId(),
                item.getQuantity(),
                item.getCreatedAt(),
                product.getName(),
                product.getUnit(),
                product.getCategory());
    }

    public static PurchaseItemDTO purchaseItem(PurchaseItem item) {
        Product product = item.getProduct();
        BigDecimal subtotal = item.getQuantity()
                .multiply(item.getUnitPrice())
                .setScale(2, RoundingMode.HALF_UP);
        return new PurchaseItemDTO(
                item.getId(),
                item.getList().getId(),
                product.getId(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getPurchasedAt(),
                product.getName(),
                product.getUnit(),
                product.getCategory(),
                subtotal);
    }

    public static PriceObservationDTO priceObservation(PurchaseItem item) {
        return new PriceObservationDTO(
                item.getId(),
                item.getProduct().getId(),
                item.getList().getId(),
                item.getList().getTitle(),
                item.getPurchasedAt(),
                item.getUnitPrice(),
                item.getQuantity());
    }

    public static PurchaseListDTO purchaseList(PurchaseList list, long itemCount, BigDecimal total) {
        BigDecimal normalizedTotal = (total == null ? BigDecimal.ZERO : total)
                .setScale(2, RoundingMode.HALF_UP);
        return new PurchaseListDTO(
                list.getId(),
                list.getTitle(),
                list.getDate(),
                list.getStore(),
                list.getNotes(),
                list.getCreatedAt(),
                list.getUpdatedAt(),
                itemCount,
                normalizedTotal,
                list.getFinanceSyncStatus(),
                list.getFinanceTransactionId(),
                list.getFinanceSyncError(),
                list.getFinanceSyncedAt(),
                list.getFinanceAccountId());
    }

    public static FinanceSettingsResponseDTO financeSettings(FinanceSettings settings) {
        return new FinanceSettingsResponseDTO(
                settings.isSyncEnabled(),
                settings.getAccountId(),
                settings.getCategoryId());
    }
}
