package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.request.UpdatePurchaseItemRequest;
import com.edu.silva.shops.domain.dtos.request.UpdatePurchaseListRequest;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseListDTO;

import java.util.List;
import java.util.UUID;

public interface PurchaseListService {

    List<PurchaseListDTO> list();

    PurchaseListDTO get(UUID id);

    PurchaseListDTO update(UUID id, UpdatePurchaseListRequest request);

    void delete(UUID id);

    List<PurchaseItemDTO> listItems(UUID listId);

    PurchaseItemDTO updateItem(UUID listId, UUID itemId, UpdatePurchaseItemRequest request);

    void deleteItem(UUID listId, UUID itemId);

    PurchaseListDTO retryFinanceSync(UUID id);
}
