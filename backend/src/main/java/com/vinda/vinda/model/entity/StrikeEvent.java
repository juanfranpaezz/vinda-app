package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.StrikeType;
import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

@Entity
@Table(name = "strike_events",
       indexes = {
           @Index(name = "idx_strike_event_client_strike", columnList = "client_strike_id"),
           @Index(name = "idx_strike_event_company", columnList = "company_id"),
           @Index(name = "idx_strike_event_created", columnList = "created_at")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"clientStrike", "company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StrikeEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_strike_id", nullable = false)
    private ClientStrike clientStrike;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StrikeType type;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Column(name = "annulled_at")
    private LocalDateTime annulledAt;

    @Column(name = "annulled_reason", length = 500)
    private String annulledReason;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    public void annul(String reason) {
        this.active = false;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.annulledAt = TimezoneUtils.nowDateTimeFallback();
        this.annulledReason = reason;
    }
}
