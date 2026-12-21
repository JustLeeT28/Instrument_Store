package com.store.be_api.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RegisterRequest {
    @Email(message = "Email không đúng định dạng")
    @NotBlank(message = "Email không được để trống")
    @Pattern(
        regexp = "^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$",
        message = "Email không đúng định dạng"
    )
    @jakarta.validation.constraints.Size(max = 254)
    private String email;

    @NotBlank
    @jakarta.validation.constraints.Size(max = 72)
    private String password;

    @jakarta.validation.constraints.Size(max = 100)
    private String fullName;

    @jakarta.validation.constraints.Size(max = 30)
    private String phone;
}
