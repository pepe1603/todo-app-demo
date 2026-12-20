package com.pepe1603dev.todoapp.repository;

import com.pepe1603dev.todoapp.entity.Task;
import com.pepe1603dev.todoapp.enums.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {
    List<Task> findByUserId(Long userId);
    long countByUserId(Long userId);
    long countByUserIdAndStatus(Long userId, TaskStatus status);
    long countByUserIdAndStatusAndDueDateBefore(Long userId, TaskStatus status, java.time.LocalDateTime dueDate);
}