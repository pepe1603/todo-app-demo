package com.pepe1603dev.todoapp.exception;

import com.pepe1603dev.todoapp.enums.TaskStatus;

public class InvalidStateTransitionException extends ApiException {
    
    private final TaskStatus currentStatus;
    private final TaskStatus targetStatus;
    
    public InvalidStateTransitionException(TaskStatus current, TaskStatus target) {
        super(
            String.format("No se puede hacer la transición de '%s' a '%s'", 
                current.getDisplayName(), target.getDisplayName()),
            org.springframework.http.HttpStatus.BAD_REQUEST
        );
        this.currentStatus = current;
        this.targetStatus = target;
    }
    
    public TaskStatus getCurrentStatus() {
        return currentStatus;
    }
    
    public TaskStatus getTargetStatus() {
        return targetStatus;
    }
}