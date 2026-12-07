package edu.campus.venue;

import jakarta.persistence.*;

@Entity
@Table(name = "equipment_loan_item", uniqueConstraints = @UniqueConstraint(columnNames = {"loan_id", "equipment_id"}))
class EquipmentLoanItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "loan_id", nullable = false)
    EquipmentLoan loan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "equipment_id", nullable = false)
    Equipment equipment;

    @Column(nullable = false) int quantity;

    protected EquipmentLoanItem() {}

    EquipmentLoanItem(EquipmentLoan loan, Equipment equipment, int quantity) {
        this.loan = loan;
        this.equipment = equipment;
        this.quantity = quantity;
    }
}
