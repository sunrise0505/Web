package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "equipment_loan")
class EquipmentLoan {
    public enum Status { PENDING, APPROVED, REJECTED, ISSUED, RETURN_REQUESTED, RETURNED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "borrower_id", nullable = false)
    AppUser borrower;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    Venue venue;

    @OneToMany(mappedBy = "loan", cascade = CascadeType.PERSIST)
    @OrderBy("id ASC")
    List<EquipmentLoanItem> items = new ArrayList<>();

    @Column(nullable = false, length = 200) String purpose;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) Status status;
    @Column(nullable = false) LocalDate dueDate;
    @Column(nullable = false) LocalDateTime createdAt;
    LocalDateTime issuedAt;
    LocalDateTime returnedAt;
}
