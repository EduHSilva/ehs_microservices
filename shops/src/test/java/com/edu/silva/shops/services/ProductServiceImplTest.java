package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.response.ProductPriceOverviewDTO;
import com.edu.silva.shops.domain.entities.Product;
import com.edu.silva.shops.domain.entities.PurchaseItem;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.repositories.ProductRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.services.impl.ProductServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private PurchaseItemRepository purchaseItemRepository;
    @Mock
    private CatalogSeeder catalogSeeder;

    private ProductServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
        service = new ProductServiceImpl(productRepository, purchaseItemRepository, catalogSeeder);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldComputePriceOverviewAndFilterByName() {
        Product arroz = product("Arroz tipo 1", "kg", "Mercearia");
        Product cafe = product("Café", "500 g", "Mercearia");
        PurchaseItem latest = item(arroz, "4.50", LocalDate.of(2026, 3, 3));
        PurchaseItem previous = item(arroz, "4.00", LocalDate.of(2026, 3, 2));
        PurchaseItem oldest = item(arroz, "5.00", LocalDate.of(2026, 3, 1));
        when(productRepository.findAllByUserIdOrdered(userId)).thenReturn(List.of(arroz, cafe));
        when(purchaseItemRepository.findAllByUserForStats(userId))
                .thenReturn(List.of(latest, previous, oldest, item(cafe, "12.00", LocalDate.of(2026, 3, 2))));

        List<ProductPriceOverviewDTO> overview = service.priceOverview(" arroz ");

        assertThat(overview).singleElement().satisfies(dto -> {
            assertThat(dto.productId()).isEqualTo(arroz.getId());
            assertThat(dto.purchaseCount()).isEqualTo(3);
            assertThat(dto.lastPrice()).isEqualByComparingTo("4.50");
            assertThat(dto.previousPrice()).isEqualByComparingTo("4.00");
            assertThat(dto.minPrice()).isEqualByComparingTo("4.00");
            assertThat(dto.maxPrice()).isEqualByComparingTo("5.00");
            assertThat(dto.avgPrice()).isEqualByComparingTo("4.50");
        });
        verify(catalogSeeder).ensureSeeded(userId);
    }

    @Test
    void shouldReturnEmptyOverviewForProductsWithoutPurchases() {
        Product cafe = product("Café", "500 g", "Mercearia");
        when(productRepository.findAllByUserIdOrdered(userId)).thenReturn(List.of(cafe));
        when(purchaseItemRepository.findAllByUserForStats(userId)).thenReturn(List.of());

        List<ProductPriceOverviewDTO> overview = service.priceOverview(null);

        assertThat(overview).singleElement().satisfies(dto -> {
            assertThat(dto.productName()).isEqualTo("Café");
            assertThat(dto.purchaseCount()).isZero();
            assertThat(dto.lastPrice()).isNull();
        });
    }

    private Product product(String name, String unit, String category) {
        Product product = new Product();
        product.setId(UUID.randomUUID());
        product.setUserId(userId);
        product.setName(name);
        product.setUnit(unit);
        product.setCategory(category);
        return product;
    }

    private PurchaseItem item(Product product, String unitPrice, LocalDate date) {
        PurchaseItem item = new PurchaseItem();
        item.setId(UUID.randomUUID());
        item.setUserId(userId);
        item.setProduct(product);
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setPurchasedAt(date);
        return item;
    }
}
