package com.technopartner.todo_app.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class PasswordResetResponse {
    private String message;
    private boolean success;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String resetToken;

    public PasswordResetResponse(String message, boolean success) {
        this(message, success, null);
    }
}