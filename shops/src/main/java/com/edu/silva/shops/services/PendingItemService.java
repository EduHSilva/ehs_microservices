package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.request.ConcludePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.CreatePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.UpdatePendingQuantityRequest;
import com.edu.silva.shops.domain.dtos.response.PendingItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;

import java.util.List;
import java.util.UUID;

public interface PendingItemService {

    List<PendingItemDTO> list();

    PendingItemDTO add(CreatePendingItemRequest request);

    PendingItemDTO update(UUID id, UpdatePendingQuantityRequest request);

    void delete(UUID id);

    PurchaseItemDTO conclude(UUID id, ConcludePendingItemRequest request);
}
