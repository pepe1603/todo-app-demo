package com.technopartner.todo_app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.technopartner.todo_app.dto.TaskResponse;
import com.technopartner.todo_app.dto.TaskStatsResponse;
import com.technopartner.todo_app.entity.Task;
import com.technopartner.todo_app.entity.User;
import com.technopartner.todo_app.enums.TaskStatus;
import com.technopartner.todo_app.exception.ApiException;
import com.technopartner.todo_app.exception.InvalidStateTransitionException;
import com.technopartner.todo_app.repository.TaskRepository;
import com.technopartner.todo_app.repository.UserRepository;

class TaskServiceTest {

    private TaskRepository tasks;
    private UserRepository users;
    private TaskService service;

    @BeforeEach
    void setUp() {
        tasks = mock(TaskRepository.class);
        users = mock(UserRepository.class);
        service = new TaskService(tasks, users);
    }

    private Task task(String ownerEmail, TaskStatus status) {
        User u = new User();
        u.setEmail(ownerEmail);
        Task t = new Task();
        t.setId(1L);
        t.setTitle("t");
        t.setUser(u);
        t.setStatus(status);
        return t;
    }

    @Test
    void devuelveLaTareaDelPropietario() {
        Task t = task("a@x.com", TaskStatus.PENDING);
        when(tasks.findById(1L)).thenReturn(Optional.of(t));
        TaskResponse r = service.updateTask(1L, req(), "a@x.com");
        assertEquals(1L, r.getId());
    }

    @Test
    void tareaDeOtroUsuarioDa404() {
        when(tasks.findById(1L)).thenReturn(Optional.of(task("a@x.com", TaskStatus.PENDING)));
        ApiException ex = assertThrows(ApiException.class, () -> service.deleteTask(1L, "otro@x.com"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(tasks, never()).delete(any());
    }

    @Test
    void tareaInexistenteDa404() {
        when(tasks.findById(9L)).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class, () -> service.deleteTask(9L, "a@x.com"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void changeStatusAplicaTransicionValida() {
        Task t = task("a@x.com", TaskStatus.IN_PROGRESS);
        when(tasks.findById(1L)).thenReturn(Optional.of(t));
        when(tasks.save(any(Task.class))).thenAnswer(i -> i.getArgument(0));
        TaskResponse r = service.changeStatus(1L, TaskStatus.COMPLETED, "a@x.com");
        assertEquals("COMPLETED", r.getStatus());
        assertEquals(TaskStatus.COMPLETED, t.getStatus());
        org.junit.jupiter.api.Assertions.assertNotNull(t.getCompletedAt());
    }

    @Test
    void changeStatusRechazaTransicionInvalida() {
        Task t = task("a@x.com", TaskStatus.PENDING);
        when(tasks.findById(1L)).thenReturn(Optional.of(t));
        assertThrows(InvalidStateTransitionException.class,
                () -> service.changeStatus(1L, TaskStatus.COMPLETED, "a@x.com"));
        assertEquals(TaskStatus.PENDING, t.getStatus());
        assertNull(t.getCompletedAt());
        verify(tasks, never()).save(any());
    }

    @Test
    void statsCuentaVencidasSoloPendientesYEnCurso() {
        User u = new User();
        u.setId(5L);
        when(users.findByEmail("a@x.com")).thenReturn(Optional.of(u));
        when(tasks.countByUserId(5L)).thenReturn(10L);
        when(tasks.countByUserIdAndStatus(5L, TaskStatus.PENDING)).thenReturn(4L);
        when(tasks.countByUserIdAndStatus(5L, TaskStatus.IN_PROGRESS)).thenReturn(3L);
        when(tasks.countByUserIdAndStatus(5L, TaskStatus.COMPLETED)).thenReturn(2L);
        when(tasks.countByUserIdAndStatus(5L, TaskStatus.CANCELLED)).thenReturn(1L);
        when(tasks.countByUserIdAndStatusAndDueDateBefore(any(), any(), any())).thenReturn(0L);
        when(tasks.countByUserIdAndStatusAndDueDateBefore(any(), org.mockito.ArgumentMatchers.eq(TaskStatus.PENDING), any())).thenReturn(2L);
        when(tasks.countByUserIdAndStatusAndDueDateBefore(any(), org.mockito.ArgumentMatchers.eq(TaskStatus.IN_PROGRESS), any())).thenReturn(1L);
        when(tasks.countByUserIdAndStatusAndDueDateBefore(any(), org.mockito.ArgumentMatchers.eq(TaskStatus.COMPLETED), any())).thenReturn(7L);

        TaskStatsResponse s = service.getStats("a@x.com");
        assertEquals(3L, s.getOverdue());
        assertEquals(20.0, s.getCompletionRate());
        verify(tasks, never()).countByUserIdAndStatusAndDueDateBefore(any(), org.mockito.ArgumentMatchers.eq(TaskStatus.COMPLETED), any());
    }

    private com.technopartner.todo_app.dto.TaskRequest req() {
        com.technopartner.todo_app.dto.TaskRequest r = new com.technopartner.todo_app.dto.TaskRequest();
        r.setTitle("nuevo");
        when(tasks.save(any(Task.class))).thenAnswer(i -> i.getArgument(0));
        return r;
    }
}
