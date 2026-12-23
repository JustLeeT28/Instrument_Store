package com.store.be_api.product;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import com.store.be_api.review.Review;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:catalog;MODE=PostgreSQL",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"})
@Transactional
@AutoConfigureMockMvc
class ProductCatalogTest {
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired ProductService service;

    @Test
    void catalogQueryCount() throws Exception {
        for (int i = 1; i <= 20; i++) {
            Product product = Product.builder().name("Guitar " + i).slug("guitar-" + i)
                    .basePrice(BigDecimal.valueOf(i)).build();
            em.persist(product);
            em.persist(ProductImage.builder().productId(product.getId()).imageUrl("secondary").isPrimary(false).build());
            em.persist(ProductImage.builder().productId(product.getId()).imageUrl("primary").isPrimary(true).build());
        }
        em.flush();
        em.clear();
        var stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        assertThat(service.listAll()).hasSize(20);
        assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
        em.clear();
        stats.clear();
        mvc.perform(get("/products").param("view", "card"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(20))
                .andExpect(jsonPath("$[0].image").value("primary"))
                .andExpect(jsonPath("$[0].reviews").doesNotExist());
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

        mvc.perform(get("/products").param("view", "card").param("limit", "4"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4));
        mvc.perform(get("/products/search").param("view", "card").param("search", "GUITAR")
                .param("minPrice", "8").param("maxPrice", "10").param("sort", "price-desc"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].name").value("Guitar 10"));
    }

    @Test
    void fullListKeepsReviewsWithTheirProduct() {
        Product product = Product.builder().name("Bass").slug("bass").basePrice(BigDecimal.ONE).build();
        em.persist(product);
        em.persist(Review.builder().product(product).rating(5).content("Great").build());
        em.flush();
        em.clear();
        assertThat(service.listAll().get(0).getReviews()).singleElement()
                .satisfies(review -> assertThat(review.getContent()).isEqualTo("Great"));
    }
}
