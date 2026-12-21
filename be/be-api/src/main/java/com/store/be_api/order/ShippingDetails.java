package com.store.be_api.order;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

// Snapshot supplied at checkout. Editing the profile must never reroute an existing order.
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class ShippingDetails {
    @NotBlank @Size(max = 100)
    @Column(name = "delivery_name", length = 100)
    private String recipient;

    @NotBlank @Pattern(regexp = "(0|[+]84)[35789][0-9]{8}")
    @Column(name = "delivery_phone", length = 12)
    private String phone;

    @NotBlank @Size(max = 255)
    @Column(name = "delivery_line")
    private String line1;

    @NotBlank @Size(max = 100)
    @Column(name = "delivery_ward", length = 100)
    private String ward;

    @NotBlank @Size(max = 100)
    @Column(name = "delivery_city", length = 100)
    private String city;

    @Size(max = 300)
    @Column(name = "delivery_note", length = 300)
    private String note;
}
