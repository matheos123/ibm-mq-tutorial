package com.documentprocessor.action.controller;

import com.documentprocessor.action.dto.UserActionRequest;
import com.documentprocessor.action.dto.UserActionResponse;
import com.documentprocessor.action.service.UserActionService;
import com.documentprocessor.log.entity.ProcessingLog;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST controller to trigger user action MQ events (for testing/integration)
 * and inspect persisted action requests and processing audit logs.
 */
@RestController
@RequestMapping("/api/actions")
public class UserActionController {

    private final UserActionService userActionService;

    public UserActionController(UserActionService userActionService) {
        this.userActionService = userActionService;
    }

    @PostMapping
    public ResponseEntity<UserActionResponse> submitAction(@Valid @RequestBody UserActionRequest request) {
        UserActionResponse response = userActionService.submitAction(request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<UserActionResponse>> getAllActions() {
        return ResponseEntity.ok(userActionService.getAllActions());
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserActionResponse> getActionById(@PathVariable UUID id) {
        return ResponseEntity.ok(userActionService.getActionById(id));
    }

    @GetMapping("/event/{eventId}")
    public ResponseEntity<UserActionResponse> getActionByEventId(@PathVariable String eventId) {
        return ResponseEntity.ok(userActionService.getActionByEventId(eventId));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<List<UserActionResponse>> getActionsByUserId(@PathVariable String userId) {
        return ResponseEntity.ok(userActionService.getActionsByUserId(userId));
    }

    @GetMapping("/{id}/logs")
    public ResponseEntity<List<ProcessingLog>> getActionLogs(@PathVariable UUID id) {
        return ResponseEntity.ok(userActionService.getProcessingLogs(id));
    }
}
