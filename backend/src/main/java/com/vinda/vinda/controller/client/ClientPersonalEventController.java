package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.client.PersonalEventRequestDTO;
import com.vinda.vinda.model.dto.client.PersonalEventResponseDTO;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * CRUD de eventos personales del calendario del cliente.
 */
@Slf4j
@RestController
@RequestMapping("/api/client/personal-events")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientPersonalEventController {

    private final PersonalEventService personalEventService;
    private final SecurityUtils securityUtils;

    @GetMapping
    public ResponseEntity<List<PersonalEventResponseDTO>> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(personalEventService.listForUser(userId, startDate, endDate));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PersonalEventResponseDTO> getById(@PathVariable Long id) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(personalEventService.getById(userId, id));
    }

    @PostMapping
    public ResponseEntity<PersonalEventResponseDTO> create(@Valid @RequestBody PersonalEventRequestDTO dto) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        PersonalEventResponseDTO created = personalEventService.create(userId, dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<PersonalEventResponseDTO> update(
            @PathVariable Long id,
            @Valid @RequestBody PersonalEventRequestDTO dto
    ) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(personalEventService.update(userId, id, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        personalEventService.delete(userId, id);
        return ResponseEntity.noContent().build();
    }
}
