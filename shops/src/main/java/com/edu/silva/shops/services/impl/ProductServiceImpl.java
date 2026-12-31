package com.edu.silva.shops.services.impl;

import com.edu.silva.shops.domain.dtos.response.PriceObservationDTO;
import com.edu.silva.shops.domain.dtos.response.ProductPriceOverviewDTO;
import com.edu.silva.shops.domain.dtos.response.ProductWithLastPriceDTO;
import com.edu.silva.shops.domain.entities.Product;
import com.edu.silva.shops.domain.entities.PurchaseItem;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.repositories.ProductRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.services.CatalogSeeder;
import com.edu.silva.shops.services.ProductService;
import com.edu.silva.shops.services.ShopMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final PurchaseItemRepository purchaseItemRepository;
    private final CatalogSeeder catalogSeeder;

    @Override
    @Transactional
    public List<ProductWithLastPriceDTO> listProducts() {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        Map<UUID, BigDecimal> lastPrices = lastPrices(userId);
        return productRepository.findAllByUserIdOrdered(userId).stream()
                .map(product -> ShopMapper.productWithLastPrice(product, lastPrices.get(product.getId())))
                .toList();
    }

    @Override
    @Transactional
    public ProductWithLastPriceDTO getProduct(UUID id) {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        Product product = requireProduct(id, userId);
        return ShopMapper.productWithLastPrice(product, lastPrices(userId).get(id));
    }

    @Override
    @Transactional
    public List<PriceObservationDTO> priceHistory(UUID productId) {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        requireProduct(productId, userId);
        return purchaseItemRepository.findHistoryByProduct(productId, userId).stream()
                .map(ShopMapper::priceObservation)
                .toList();
    }

    @Override
    @Transactional
    public List<ProductPriceOverviewDTO> priceOverview(String query) {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        List<Product> products = productRepository.findAllByUserIdOrdered(userId);
        String normalizedQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (!normalizedQuery.isEmpty()) {
            products = products.stream()
                    .filter(product -> product.getName().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                    .toList();
        }

        Map<UUID, List<PurchaseItem>> itemsByProduct = new HashMap<>();
        for (PurchaseItem item : purchaseItemRepository.findAllByUserForStats(userId)) {
            itemsByProduct
                    .computeIfAbsent(item.getProduct().getId(), key -> new ArrayList<>())
                    .add(item);
        }

        List<ProductPriceOverviewDTO> result = new ArrayList<>(products.size());
        for (Product product : products) {
            List<PurchaseItem> items = itemsByProduct.getOrDefault(product.getId(), List.of());
            if (items.isEmpty()) {
                result.add(new ProductPriceOverviewDTO(
                        product.getId(), product.getName(), product.getUnit(), product.getCategory(),
                        0, null, null, null, null, null));
                continue;
            }
            BigDecimal last = items.get(0).getUnitPrice();
            BigDecimal previous = items.size() >= 2 ? items.get(1).getUnitPrice() : null;
            BigDecimal min = null;
            BigDecimal max = null;
            BigDecimal sum = BigDecimal.ZERO;
            for (PurchaseItem item : items) {
                BigDecimal price = item.getUnitPrice();
                if (min == null || price.compareTo(min) < 0) {
                    min = price;
                }
                if (max == null || price.compareTo(max) > 0) {
                    max = price;
                }
                sum = sum.add(price);
            }
            BigDecimal average = sum.divide(BigDecimal.valueOf(items.size()), 4, RoundingMode.HALF_UP);
            result.add(new ProductPriceOverviewDTO(
                    product.getId(),
                    product.getName(),
                    product.getUnit(),
                    product.getCategory(),
                    items.size(),
                    last,
                    previous,
                    min,
                    max,
                    average));
        }
        return result;
    }

    private Map<UUID, BigDecimal> lastPrices(UUID userId) {
        Map<UUID, BigDecimal> lastPrices = new LinkedHashMap<>();
        for (PurchaseItem item : purchaseItemRepository.findAllByUserForStats(userId)) {
            lastPrices.putIfAbsent(item.getProduct().getId(), item.getUnitPrice());
        }
        return lastPrices;
    }

    private Product requireProduct(UUID id, UUID userId) {
        return productRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException("Produto", id));
    }
}
