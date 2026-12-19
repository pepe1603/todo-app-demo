package com.technopartner.todo_app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResetPasswordFinishRequest {
    @NotBlank(message = "El resetToken es requerido")
    private String resetToken;

    @NotBlank(message = "La contraseña es requerida")
    @Size(min = 6, max = 72, message = "La contraseña debe tener entre 6 y 72 caracteres")
    private String newPassword;
}