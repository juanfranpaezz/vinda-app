package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Perfil del cliente.
 * 
 * Actualizado para sistema multi-empresa:
 * - Relación 1:1 con UserAccount de rol CLIENT
 * - Todos los usuarios pueden tener un ClientProfile (incluso profesionales)
 * - Solo el propio cliente puede modificar sus datos
 * 
 * Aplica Single Responsibility Principle - solo representa el perfil del cliente.
 */
@Entity
@Table(name = "client_profiles",
       indexes = {
           @Index(name = "idx_client_user_account", columnList = "user_account_id"),
           @Index(name = "idx_client_created_at", columnList = "created_at")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @OneToOne
    @JoinColumn(name = "user_account_id", nullable = false, unique = true)
    private UserAccount userAccount;

    @Column(nullable = false, name = "full_name")
    private String fullName;

    @Column(name = "phone")
    private String phone;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * JSON con preferencias de color del calendario (PO §26). Null = defaults en servidor.
     */
    @Column(name = "calendar_color_prefs", columnDefinition = "TEXT")
    private String calendarColorPrefs;
}

