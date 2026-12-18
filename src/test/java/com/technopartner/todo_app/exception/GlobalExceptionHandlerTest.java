package com.technopartner.todo_app.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import com.technopartner.todo_app.dto.LoginRequest;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void validationErrorUsesTheSpecificFieldMessage() throws Exception {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new LoginRequest(), "loginRequest");
        binding.addError(new FieldError("loginRequest", "email", "El email es requerido"));
        MethodParameter param = new MethodParameter(Object.class.getDeclaredMethod("toString"), -1);

        ResponseEntity<Map<String, Object>> res =
                handler.handleValidationErrors(new MethodArgumentNotValidException(param, binding));

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals("El email es requerido", res.getBody().get("message"));
    }

    @Test
    void unexpectedErrorDoesNotLeakTheInternalMessage() {
        ResponseEntity<Map<String, Object>> res =
                handler.handleGenericException(new IllegalStateException("password=secreto jdbc://host"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, res.getStatusCode());
        assertFalse(res.getBody().get("message").toString().contains("secreto"));
    }
}
