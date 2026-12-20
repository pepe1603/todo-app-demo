package com.pepe1603dev.todoapp.controller;

import com.pepe1603dev.todoapp.entity.TaskDetailView;
import com.pepe1603dev.todoapp.enums.TaskStatus;
import com.pepe1603dev.todoapp.exception.ApiException;
import com.pepe1603dev.todoapp.repository.TaskDetailViewRepository;
import com.pepe1603dev.todoapp.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tasks/details")
@RequiredArgsConstructor
public class TaskDetailController {
    
    private final TaskDetailViewRepository taskDetailRepository;
    private final UserRepository userRepository;
    
    @GetMapping
    public ResponseEntity<List<TaskDetailView>> getAllTaskDetails(Authentication auth) {
        Long userId = userRepository.findByEmail(auth.getName())
                .orElseThrow(() -> ApiException.notFound("Usuario no encontrado"))
                .getId();
        
        return ResponseEntity.ok(taskDetailRepository.findByUserId(userId));
    }
    
    @GetMapping("/status/{status}")
    public ResponseEntity<List<TaskDetailView>> getTaskDetailsByStatus(
            @PathVariable TaskStatus status,
            Authentication auth) {
        
        Long userId = userRepository.findByEmail(auth.getName())
                .orElseThrow(() -> ApiException.notFound("Usuario no encontrado"))
                .getId();
        
        return ResponseEntity.ok(taskDetailRepository.findByUserIdAndStatus(userId, status));
    }
    
    @GetMapping("/overdue")
    public ResponseEntity<List<TaskDetailView>> getOverdueTasks(Authentication auth) {
        Long userId = userRepository.findByEmail(auth.getName())
                .orElseThrow(() -> ApiException.notFound("Usuario no encontrado"))
                .getId();
        
        return ResponseEntity.ok(taskDetailRepository.findOverdueByUserId(userId));
    }
    
}