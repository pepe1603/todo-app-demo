package com.technopartner.todo_app.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;

class TaskStatusTransitionTest {

    private static final Set<String> ALLOWED = Set.of(
            "PENDING>IN_PROGRESS", "PENDING>CANCELLED",
            "IN_PROGRESS>COMPLETED", "IN_PROGRESS>PENDING", "IN_PROGRESS>CANCELLED",
            "CANCELLED>PENDING");

    @Test
    void soloLasTransicionesListadasSonPermitidas() {
        for (TaskStatusTransition from : TaskStatusTransition.values()) {
            for (TaskStatus to : TaskStatus.values()) {
                String key = from.name() + ">" + to.name();
                assertEquals(ALLOWED.contains(key), from.canTransitionTo(to), key);
            }
        }
    }
}
