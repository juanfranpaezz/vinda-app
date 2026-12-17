package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.WalkInMatchStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "walk_in_clients",
       indexes = {
           @Index(name = "idx_walkin_company", columnList = "company_id"),
           @Index(name = "idx_walkin_company_phone", columnList = "company_id,phone"),
           @Index(name = "idx_walkin_company_name", columnList = "company_id,full_name"),
           @Index(name = "idx_walkin_email_status", columnList = "email,match_status"),
           @Index(name = "idx_walkin_phone_status", columnList = "phone,match_status"),
           @Index(name = "idx_walkin_linked_profile", columnList = "linked_client_profile_id")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class WalkInClient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "phone", length = 50)
    private String phone;

    @Column(name = "email")
    private String email;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id", nullable = false)
    private UserAccount createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "linked_client_profile_id")
    private ClientProfile linkedClientProfile;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_status", nullable = false, length = 20)
    @Builder.Default
    private WalkInMatchStatus matchStatus = WalkInMatchStatus.UNRESOLVED;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    public boolean isLinked() {
        return linkedClientProfile != null && matchStatus == WalkInMatchStatus.LINKED;
    }

    public boolean isResolved() {
        return matchStatus != WalkInMatchStatus.UNRESOLVED;
    }
}
