package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.response.PriceObservationDTO;
import com.edu.silva.shops.domain.dtos.response.ProductPriceOverviewDTO;
import com.edu.silva.shops.domain.dtos.response.ProductWithLastPriceDTO;

import java.util.List;
import java.util.UUID;

public interface ProductService {

    List<ProductWithLastPriceDTO> listProducts();

    ProductWithLastPriceDTO getProduct(UUID id);

    List<PriceObservationDTO> priceHistory(UUID productId);

    List<ProductPriceOverviewDTO> priceOverview(String query);
}
