package com.edu.silva.shops.services.impl;

import com.edu.silva.shops.client.FinancesClient;
import com.edu.silva.shops.domain.dtos.request.UpdatePurchaseItemRequest;
import com.edu.silva.shops.domain.dtos.request.UpdatePurchaseListRequest;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseListDTO;
import com.edu.silva.shops.domain.entities.FinanceSettings;
import com.edu.silva.shops.domain.entities.PurchaseItem;
import com.edu.silva.shops.domain.entities.PurchaseList;
import com.edu.silva.shops.domain.enums.FinanceSyncStatus;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.repositories.FinanceSettingsRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.repositories.PurchaseListRepository;
import com.edu.silva.shops.services.CatalogSeeder;
import com.edu.silva.shops.services.PurchaseListFinanceSyncService;
import com.edu.silva.shops.services.PurchaseListService;
import com.edu.silva.shops.services.ShopMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PurchaseListServiceImpl implements PurchaseListService {

    private final PurchaseListRepository purchaseListRepository;
    private final PurchaseItemRepository purchaseItemRepository;
    private final FinanceSettingsRepository financeSettingsRepository;
    private final FinancesClient financesClient;
    private final PurchaseListFinanceSyncService financeSyncService;
    private final CatalogSeeder catalogSeeder;

    @Override
    @Transactional
    public List<PurchaseListDTO> list() {
        UUID userId = UserContext.getUser();
        catalogSeeder.ensureSeeded(userId);
        List<PurchaseList> lists = purchaseListRepository
                .findAllByUserIdOrderByDateDescCreatedAtDescIdDesc(userId);
        Map<UUID, Summary> summaries = new HashMap<>();
        for (Object[] row : purchaseItemRepository.summarizeLists(userId)) {
            UUID listId = (UUID) row[0];
            long count = ((Number) row[1]).longValue();
            BigDecimal total = row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2];
            summaries.put(listId, new Summary(count, total));
        }
        return lists.stream()
                .map(list -> {
                    Summary summary = summaries.getOrDefault(list.getId(), new Summary(0, BigDecimal.ZERO));
                    return ShopMapper.purchaseList(list, summary.itemCount(), summary.total());
                })
                .toList();
    }

    @Override
    @Transactional
    public PurchaseListDTO get(UUID id) {
        UUID userId = UserContext.getUser();
        return toDto(requireList(id, userId), userId);
    }

    @Override
    @Transactional
    public PurchaseListDTO update(UUID id, UpdatePurchaseListRequest request) {
        UUID userId = UserContext.getUser();
        PurchaseList list = requireList(id, userId);
        list.setTitle(request.title().trim());
        list.setDate(request.date());
        list.setStore(trimToNull(request.store()));
        list.setNotes(trimToNull(request.notes()));
        purchaseListRepository.save(list);
        financeSyncService.syncList(list, userId);
        return toDto(list, userId);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        UUID userId = UserContext.getUser();
        PurchaseList list = requireList(id, userId);
        String account = trimToNull(list.getFinanceAccountId());
        if (account != null) {
            financesClient.deleteExpense(userId, account, financeSyncService.importKey(list));
        }
        purchaseItemRepository.deleteAllByListAndUser(id, userId);
        purchaseListRepository.delete(list);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseItemDTO> listItems(UUID listId) {
        UUID userId = UserContext.getUser();
        requireList(listId, userId);
        return purchaseItemRepository.findAllByListAndUserOrdered(listId, userId).stream()
                .map(ShopMapper::purchaseItem)
                .toList();
    }

    @Override
    @Transactional
    public PurchaseItemDTO updateItem(UUID listId, UUID itemId, UpdatePurchaseItemRequest request) {
        UUID userId = UserContext.getUser();
        PurchaseList list = requireList(listId, userId);
        PurchaseItem item = requireItem(listId, itemId, userId);
        item.setQuantity(request.quantity());
        item.setUnitPrice(request.unitPrice());
        item.setPurchasedAt(request.purchasedAt());
        purchaseItemRepository.save(item);
        financeSyncService.syncList(list, userId);
        return ShopMapper.purchaseItem(item);
    }

    @Override
    @Transactional
    public void deleteItem(UUID listId, UUID itemId) {
        UUID userId = UserContext.getUser();
        PurchaseList list = requireList(listId, userId);
        PurchaseItem item = requireItem(listId, itemId, userId);
        purchaseItemRepository.delete(item);
        financeSyncService.syncList(list, userId);
    }

    @Override
    @Transactional
    public PurchaseListDTO retryFinanceSync(UUID id) {
        UUID userId = UserContext.getUser();
        PurchaseList list = requireList(id, userId);
        if (list.getFinanceSyncStatus() == FinanceSyncStatus.SYNCED) {
            return toDto(list, userId);
        }
        FinanceSettings settings = financeSettingsRepository.findById(userId)
                .orElseThrow(() -> new CustomExceptions.ConflictException(
                        "Ative a integração com o Finanças nas configurações"));
        if (!settings.isSyncEnabled()) {
            throw new CustomExceptions.ConflictException(
                    "Ative a integração com o Finanças nas configurações");
        }
        if (trimToNull(settings.getAccountId()) == null || settings.getCategoryId() == null) {
            throw new CustomExceptions.ConflictException(
                    "Configure a conta e a categoria de despesa do Finanças");
        }
        BigDecimal total = purchaseItemRepository.sumTotalByList(id, userId);
        if (total == null || total.signum() <= 0) {
            throw new CustomExceptions.ConflictException("Lista sem itens para sincronizar");
        }
        financeSyncService.syncList(list, userId);
        return toDto(list, userId);
    }

    private PurchaseListDTO toDto(PurchaseList list, UUID userId) {
        long itemCount = purchaseItemRepository.countByListAndUser(list.getId(), userId);
        BigDecimal total = purchaseItemRepository.sumTotalByList(list.getId(), userId);
        return ShopMapper.purchaseList(list, itemCount, total == null ? BigDecimal.ZERO : total);
    }

    private PurchaseList requireList(UUID id, UUID userId) {
        return purchaseListRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException("Lista de compras", id));
    }

    private PurchaseItem requireItem(UUID listId, UUID itemId, UUID userId) {
        return purchaseItemRepository.findByIdAndListAndUser(itemId, listId, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException("Item da compra", itemId));
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record Summary(long itemCount, BigDecimal total) {
    }
}
