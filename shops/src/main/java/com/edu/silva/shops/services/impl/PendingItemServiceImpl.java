package com.edu.silva.shops.services.impl;

import com.edu.silva.shops.domain.dtos.request.ConcludePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.CreatePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.UpdatePendingQuantityRequest;
import com.edu.silva.shops.domain.dtos.response.PendingItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.domain.entities.PendingItem;
import com.edu.silva.shops.domain.entities.Product;
import com.edu.silva.shops.domain.entities.PurchaseItem;
import com.edu.silva.shops.domain.entities.PurchaseList;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.repositories.PendingItemRepository;
import com.edu.silva.shops.repositories.ProductRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.repositories.PurchaseListRepository;
import com.edu.silva.shops.services.CatalogSeeder;
import com.edu.silva.shops.services.PendingItemService;
import com.edu.silva.shops.services.PurchaseListFinanceSyncService;
import com.edu.silva.shops.services.ShopMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PendingItemServiceImpl implements PendingItemService {

    private static final DateTimeFormatter LIST_TITLE_DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("pt-BR"));

    private final PendingItemRepository pendingItemRepository;
    private final ProductRepository productRepository;
    private final PurchaseListRepository purchaseListRepository;
    private final PurchaseItemRepository purchaseItemRepository;
    private final CatalogSeeder catalogSeeder;
    private final PurchaseListFinanceSyncService financeSyncService;

    @Override
    @Transactional
    public List<PendingItemDTO> list() {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        return pendingItemRepository.findAllByUserIdOrdered(userId).stream()
                .map(ShopMapper::pendingItem)
                .toList();
    }

    @Override
    @Transactional
    public PendingItemDTO add(CreatePendingItemRequest request) {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        String name = request.name().trim();
        Product product = productRepository.findFirstByUserIdAndNameIgnoreCase(userId, name)
                .orElseGet(() -> {
                    Product created = new Product();
                    created.setUserId(userId);
                    created.setName(name);
                    created.setUnit(trimToNull(request.unit()) == null ? "un" : request.unit().trim());
                    created.setCategory(trimToNull(request.category()) == null ? "Outros" : request.category().trim());
                    return productRepository.save(created);
                });

        PendingItem item = new PendingItem();
        item.setUserId(userId);
        item.setProduct(product);
        item.setQuantity(request.quantity());
        pendingItemRepository.save(item);
        return ShopMapper.pendingItem(item);
    }

    @Override
    @Transactional
    public PendingItemDTO update(UUID id, UpdatePendingQuantityRequest request) {
        UUID userId = UserContext.getUser();
        PendingItem item = requirePendingItem(id, userId);
        item.setQuantity(request.quantity());
        pendingItemRepository.save(item);
        return ShopMapper.pendingItem(item);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        UUID userId = UserContext.getUser();
        PendingItem item = requirePendingItem(id, userId);
        pendingItemRepository.delete(item);
    }

    @Override
    @Transactional
    public PurchaseItemDTO conclude(UUID id, ConcludePendingItemRequest request) {
        UUID userId = UserContext.getUser();
        PendingItem pending = requirePendingItem(id, userId);
        Product product = pending.getProduct();
        LocalDate purchaseDate = request.date();

        PurchaseList list = purchaseListRepository
                .findFirstByUserIdAndDateOrderByIdAsc(userId, purchaseDate)
                .orElseGet(() -> {
                    PurchaseList created = new PurchaseList();
                    created.setUserId(userId);
                    created.setTitle("Compra " + LIST_TITLE_DATE.format(purchaseDate));
                    created.setDate(purchaseDate);
                    return purchaseListRepository.save(created);
                });

        pendingItemRepository.delete(pending);

        PurchaseItem item = new PurchaseItem();
        item.setUserId(userId);
        item.setList(list);
        item.setProduct(product);
        item.setQuantity(pending.getQuantity());
        item.setUnitPrice(request.unitPrice());
        item.setPurchasedAt(purchaseDate);
        purchaseItemRepository.save(item);

        financeSyncService.syncList(list, userId);
        return ShopMapper.purchaseItem(item);
    }

    private PendingItem requirePendingItem(UUID id, UUID userId) {
        return pendingItemRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException("Item pendente", id));
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
