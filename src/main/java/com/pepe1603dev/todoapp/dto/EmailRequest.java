package com.pepe1603dev.todoapp.dto;

import jakarta.validation.constraints.Email;
import lombok.Data;

@Data
public class EmailRequest {
    @Email
    private String email;
}