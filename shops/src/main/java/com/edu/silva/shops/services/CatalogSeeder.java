package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.entities.Product;
import com.edu.silva.shops.repositories.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CatalogSeeder {

    private static final List<SeedProduct> DEFAULT_PRODUCTS = List.of(
            new SeedProduct("Arroz tipo 1", "kg", "Mercearia"),
            new SeedProduct("Açúcar refinado", "kg", "Mercearia"),
            new SeedProduct("Feijão carioca", "kg", "Mercearia"),
            new SeedProduct("Macarrão", "pct", "Mercearia"),
            new SeedProduct("Farinha de trigo", "kg", "Mercearia"),
            new SeedProduct("Óleo de soja", "900 ml", "Mercearia"),
            new SeedProduct("Sal refinado", "kg", "Mercearia"),
            new SeedProduct("Café torrado e moído", "500 g", "Mercearia"),
            new SeedProduct("Leite integral", "L", "Laticínios"),
            new SeedProduct("Leite desnatado", "L", "Laticínios"),
            new SeedProduct("Queijo minas frescal", "pct", "Laticínios"),
            new SeedProduct("Queijo muçarela fatiado", "pct", "Laticínios"),
            new SeedProduct("Iogurte natural", "pct", "Laticínios"),
            new SeedProduct("Manteiga com sal", "200 g", "Laticínios"),
            new SeedProduct("Requeijão cremoso", "pct", "Laticínios"),
            new SeedProduct("Ovos", "dz", "Laticínios"),
            new SeedProduct("Pão francês", "kg", "Padaria"),
            new SeedProduct("Pão de forma integral", "pct", "Padaria"),
            new SeedProduct("Biscoito cream cracker", "pct", "Padaria"),
            new SeedProduct("Peito de frango desfiado", "pct", "Padaria"),
            new SeedProduct("Carne bovina moída", "kg", "Carnes e Peixes"),
            new SeedProduct("File de peito de frango", "kg", "Carnes e Peixes"),
            new SeedProduct("Picanha", "kg", "Carnes e Peixes"),
            new SeedProduct("Linguiça calabresa", "kg", "Carnes e Peixes"),
            new SeedProduct("Bacon", "pct", "Carnes e Peixes"),
            new SeedProduct("Peixe tilápia", "kg", "Carnes e Peixes"),
            new SeedProduct("Tomate", "kg", "Hortifruti"),
            new SeedProduct("Batata inglesa", "kg", "Hortifruti"),
            new SeedProduct("Cebola", "kg", "Hortifruti"),
            new SeedProduct("Alho", "kg", "Hortifruti"),
            new SeedProduct("Banana prata", "kg", "Hortifruti"),
            new SeedProduct("Maçã", "kg", "Hortifruti"),
            new SeedProduct("Laranja pera", "kg", "Hortifruti"),
            new SeedProduct("Alface", "un", "Hortifruti"),
            new SeedProduct("Cenoura", "kg", "Hortifruti"),
            new SeedProduct("Água mineral", "500 ml", "Bebidas"),
            new SeedProduct("Refrigerante cola", "2 L", "Bebidas"),
            new SeedProduct("Suco de uva integral", "L", "Bebidas"),
            new SeedProduct("Cerveja long neck", "un", "Bebidas"),
            new SeedProduct("Pizzas congeladas", "un", "Congelados"),
            new SeedProduct("Batatas fritas congeladas", "kg", "Congelados"),
            new SeedProduct("Feijão congelado", "kg", "Congelados"),
            new SeedProduct("Detergente líquido", "un", "Limpeza"),
            new SeedProduct("Sabão em pó", "un", "Limpeza"),
            new SeedProduct("Amaciante", "un", "Limpeza"),
            new SeedProduct("Água sanitária", "un", "Limpeza"),
            new SeedProduct("Papel higiênico", "pct", "Higiene"),
            new SeedProduct("Sabonete em barra", "pct", "Higiene"),
            new SeedProduct("Creme dental", "un", "Higiene"),
            new SeedProduct("Shampoo", "un", "Higiene"),
            new SeedProduct("Ração para cães", "kg", "Pets"),
            new SeedProduct("Areia para gatos", "kg", "Pets")
    );

    private final ProductRepository productRepository;

    public void ensureSeeded(UUID userId) {
        if (productRepository.existsByUserId(userId)) {
            return;
        }
        List<Product> products = new ArrayList<>(DEFAULT_PRODUCTS.size());
        for (SeedProduct seed : DEFAULT_PRODUCTS) {
            Product product = new Product();
            product.setUserId(userId);
            product.setName(seed.name());
            product.setUnit(seed.unit());
            product.setCategory(seed.category());
            products.add(product);
        }
        productRepository.saveAll(products);
    }

    private record SeedProduct(String name, String unit, String category) {
    }
}
