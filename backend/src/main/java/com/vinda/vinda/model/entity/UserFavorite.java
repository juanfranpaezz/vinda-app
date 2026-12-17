package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.FavoriteEntityType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa un favorito de un usuario.
 *
 * Permite a cualquier usuario con cuenta (CLIENT, OWNER, PROFESSIONAL)
 * marcar profesionales, sucursales o empresas como favoritos.
 *
 * Los favoritos se muestran primero en la sección "Nuevo Turno".
 */
@Entity
@Table(name = "user_favorites",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_favorite",
                        columnNames = {"user_account_id", "entity_type", "entity_id"})
        },
        indexes = {
                @Index(name = "idx_user_fav_user", columnList = "user_account_id"),
                @Index(name = "idx_user_fav_entity", columnList = "entity_type,entity_id")
        })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserFavorite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Usuario que marcó el favorito.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = false)
    private UserAccount userAccount;

    /**
     * Tipo de entidad favorita: PROFESSIONAL, BRANCH o COMPANY.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, length = 20)
    private FavoriteEntityType entityType;

    /**
     * ID de la entidad favorita (id del profesional, sucursal o empresa).
     */
    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    /**
     * Fecha en que se marcó como favorito.
     */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}

