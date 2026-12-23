package com.store.be_api.product;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class ProductCatalog {
    private final EntityManager em;

    public record Card(UUID id, String name, String slug, String brand, String category,
                       BigDecimal price, BigDecimal rating, String badge, String image) {}

    @Transactional(readOnly = true)
    public List<Card> cards(String search, List<String> brands, List<String> categories,
                            BigDecimal minPrice, BigDecimal maxPrice, String sort, Integer limit) {
        var hql = new StringBuilder("""
                select p.id, p.name, p.slug, b.name, c.name, p.basePrice, p.ratingAvg, p.badge,
                       (select i.imageUrl from ProductImage i
                        where i.productId = p.id and trim(i.imageUrl) <> ''
                        order by i.isPrimary desc, i.id limit 1)
                from Product p left join p.brand b left join p.category c
                where 1 = 1
                """);
        var params = new HashMap<String, Object>();
        if (search != null && !search.isBlank()) {
            hql.append(" and locate(lower(:search), lower(p.name)) > 0");
            params.put("search", search);
        }
        if (brands != null && !brands.isEmpty()) {
            hql.append(" and b.name in :brands");
            params.put("brands", brands);
        }
        if (categories != null && !categories.isEmpty()) {
            hql.append(" and c.name in :categories");
            params.put("categories", categories);
        }
        if (minPrice != null) {
            hql.append(" and p.basePrice >= :minPrice");
            params.put("minPrice", minPrice);
        }
        if (maxPrice != null) {
            hql.append(" and p.basePrice <= :maxPrice");
            params.put("maxPrice", maxPrice);
        }
        if ("price-asc".equals(sort)) hql.append(" order by p.basePrice, p.id");
        else if ("price-desc".equals(sort)) hql.append(" order by p.basePrice desc, p.id");
        else hql.append(" order by p.createdAt desc, p.id");

        var query = em.createQuery(hql.toString(), Card.class);
        params.forEach(query::setParameter);
        if (limit != null) query.setMaxResults(limit);
        return query.getResultList();
    }
}
