package com.pepe1603dev.todoapp.dto;

import jakarta.validation.constraints.Email;
import lombok.Data;

@Data
public class EmailRequest {
    @Email
    private String email;

    /** Se guarda normalizado (sin espacios, en minúsculas): el email identifica a una sola cuenta. */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
