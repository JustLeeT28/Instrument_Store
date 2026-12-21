package com.store.be_api.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {
    @Email
    @NotBlank
    @jakarta.validation.constraints.Size(max = 254)
    private String email;

    @NotBlank
    @jakarta.validation.constraints.Size(max = 1024)
    private String password;
}
