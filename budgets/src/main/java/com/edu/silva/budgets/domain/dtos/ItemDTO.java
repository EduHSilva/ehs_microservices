package com.edu.silva.budgets.domain.dtos;

import com.edu.silva.budgets.domain.entities.Item;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ItemDTO {
    private UUID id;
    private String name;
    private String description;
    private int quantity;
    private double price;
    private double subTotal;

    public ItemDTO(Item item) {
        this.id = item.getId();
        this.name = item.getName();
        this.description = item.getDescription();
        this.quantity = item.getQuantity() == null ? 0 : item.getQuantity();
        this.price = item.getPriceUn() == null ? 0 : item.getPriceUn();
        this.subTotal = this.price * this.quantity;
    }
}
