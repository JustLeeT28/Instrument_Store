package com.store.be_api.product.dto;

import java.util.List;
import java.util.UUID;

import com.store.be_api.review.dto.ReviewDto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductDto {
    private UUID id;
    private String name;
    private String slug;
    private String brand;
    private String category;
    private Double price;
    private Double rating;
    private Integer reviewCount;
    private String badge;
    private Integer stockQty;
    private int reservedQty;
    private int availableQty;
    private String description;
    private String image;
    private List<String> images;
    private List<java.util.Map<String, String>> specs;
    private List<ReviewDto> reviews;
}
