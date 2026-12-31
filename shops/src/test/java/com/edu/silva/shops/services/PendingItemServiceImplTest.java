package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.request.ConcludePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.CreatePendingItemRequest;
import com.edu.silva.shops.domain.dtos.response.PendingItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.domain.entities.PendingItem;
import com.edu.silva.shops.domain.entities.Product;
import com.edu.silva.shops.domain.entities.PurchaseItem;
import com.edu.silva.shops.domain.entities.PurchaseList;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.repositories.PendingItemRepository;
import com.edu.silva.shops.repositories.ProductRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.repositories.PurchaseListRepository;
import com.edu.silva.shops.services.impl.PendingItemServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PendingItemServiceImplTest {

    @Mock
    private PendingItemRepository pendingItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private PurchaseListRepository purchaseListRepository;
    @Mock
    private PurchaseItemRepository purchaseItemRepository;
    @Mock
    private CatalogSeeder catalogSeeder;
    @Mock
    private PurchaseListFinanceSyncService financeSyncService;

    private PendingItemServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
        service = new PendingItemServiceImpl(
                pendingItemRepository,
                productRepository,
                purchaseListRepository,
                purchaseItemRepository,
                catalogSeeder,
                financeSyncService);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldReuseExistingProductCaseInsensitiveOnAdd() {
        Product existing = new Product();
        existing.setId(UUID.randomUUID());
        existing.setUserId(userId);
        existing.setName("Arroz tipo 1");
        existing.setUnit("kg");
        existing.setCategory("Mercearia");
        when(productRepository.findFirstByUserIdAndNameIgnoreCase(userId, "arroz tipo 1"))
                .thenReturn(Optional.of(existing));
        when(pendingItemRepository.save(any())).thenAnswer(invocation -> {
            PendingItem item = invocation.getArgument(0);
            item.setId(UUID.randomUUID());
            return item;
        });

        PendingItemDTO dto = service.add(
                new CreatePendingItemRequest(" arroz tipo 1 ", "pct", "Outros", new BigDecimal("2")));

        assertThat(dto.productId()).isEqualTo(existing.getId());
        assertThat(dto.productName()).isEqualTo("Arroz tipo 1");
        assertThat(dto.quantity()).isEqualByComparingTo("2");
        verify(productRepository, never()).save(any());
        verify(catalogSeeder).ensureSeeded(userId);
    }

    @Test
    void shouldCreateProductWithDefaultsWhenAddingNewItem() {
        when(productRepository.findFirstByUserIdAndNameIgnoreCase(userId, "Novo produto"))
                .thenReturn(Optional.empty());
        when(productRepository.save(any())).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setId(UUID.randomUUID());
            return product;
        });
        when(pendingItemRepository.save(any())).thenAnswer(invocation -> {
            PendingItem item = invocation.getArgument(0);
            item.setId(UUID.randomUUID());
            return item;
        });

        PendingItemDTO dto = service.add(
                new CreatePendingItemRequest("Novo produto", " ", null, new BigDecimal("1.5")));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        assertThat(captor.getValue().getUnit()).isEqualTo("un");
        assertThat(captor.getValue().getCategory()).isEqualTo("Outros");
        assertThat(dto.productUnit()).isEqualTo("un");
    }

    @Test
    void shouldConcludeIntoExistingListOfTheDay() {
        Product product = new Product();
        product.setId(UUID.randomUUID());
        product.setName("Tomate");
        product.setUnit("kg");
        product.setCategory("Hortifruti");
        PendingItem pending = new PendingItem();
        pending.setId(UUID.randomUUID());
        pending.setUserId(userId);
        pending.setProduct(product);
        pending.setQuantity(new BigDecimal("1.250"));
        PurchaseList list = new PurchaseList();
        list.setId(UUID.randomUUID());
        list.setUserId(userId);
        list.setTitle("Compra 05/03/2026");
        list.setDate(LocalDate.of(2026, 3, 5));
        LocalDate date = LocalDate.of(2026, 3, 5);

        when(pendingItemRepository.findByIdAndUserId(pending.getId(), userId))
                .thenReturn(Optional.of(pending));
        when(purchaseListRepository.findFirstByUserIdAndDateOrderByIdAsc(userId, date))
                .thenReturn(Optional.of(list));
        when(purchaseItemRepository.save(any())).thenAnswer(invocation -> {
            PurchaseItem item = invocation.getArgument(0);
            item.setId(UUID.randomUUID());
            return item;
        });

        PurchaseItemDTO dto = service.conclude(
                pending.getId(), new ConcludePendingItemRequest(new BigDecimal("8.99"), date));

        verify(pendingItemRepository).delete(pending);
        verify(purchaseListRepository, never()).save(any());
        ArgumentCaptor<PurchaseItem> captor = ArgumentCaptor.forClass(PurchaseItem.class);
        verify(purchaseItemRepository).save(captor.capture());
        assertThat(captor.getValue().getList()).isSameAs(list);
        assertThat(captor.getValue().getPurchasedAt()).isEqualTo(date);
        assertThat(captor.getValue().getUnitPrice()).isEqualByComparingTo("8.99");
        assertThat(dto.subtotal()).isEqualByComparingTo("11.24");
        verify(financeSyncService).syncList(list, userId);
    }

    @Test
    void shouldCreateDayListWhenConcludingWithoutList() {
        Product product = new Product();
        product.setId(UUID.randomUUID());
        product.setName("Café");
        product.setUnit("500 g");
        product.setCategory("Mercearia");
        PendingItem pending = new PendingItem();
        pending.setId(UUID.randomUUID());
        pending.setUserId(userId);
        pending.setProduct(product);
        pending.setQuantity(new BigDecimal("2"));
        LocalDate date = LocalDate.of(2026, 3, 5);

        when(pendingItemRepository.findByIdAndUserId(pending.getId(), userId))
                .thenReturn(Optional.of(pending));
        when(purchaseListRepository.findFirstByUserIdAndDateOrderByIdAsc(userId, date))
                .thenReturn(Optional.empty());
        when(purchaseListRepository.save(any())).thenAnswer(invocation -> {
            PurchaseList created = invocation.getArgument(0);
            created.setId(UUID.randomUUID());
            return created;
        });
        when(purchaseItemRepository.save(any())).thenAnswer(invocation -> {
            PurchaseItem item = invocation.getArgument(0);
            item.setId(UUID.randomUUID());
            return item;
        });

        service.conclude(pending.getId(), new ConcludePendingItemRequest(new BigDecimal("18.50"), date));

        ArgumentCaptor<PurchaseList> captor = ArgumentCaptor.forClass(PurchaseList.class);
        verify(purchaseListRepository).save(captor.capture());
        PurchaseList created = captor.getValue();
        assertThat(created.getTitle()).isEqualTo("Compra 05/03/2026");
        assertThat(created.getDate()).isEqualTo(date);
        assertThat(created.getUserId()).isEqualTo(userId);
        verify(financeSyncService).syncList(created, userId);
    }
}
