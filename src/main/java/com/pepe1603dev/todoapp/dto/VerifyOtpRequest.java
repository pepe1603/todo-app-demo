package com.pepe1603dev.todoapp.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class VerifyOtpRequest {
    @NotBlank(message = "El email es requerido")
    @Email(message = "Email inválido")
    private String email;
    
    @NotBlank(message = "El código OTP es requerido")
    @Size(min = 6, max = 6, message = "El código debe tener 6 dígitos")
    private String otp;

    /** Se guarda normalizado (sin espacios, en minúsculas): el email identifica a una sola cuenta. */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
