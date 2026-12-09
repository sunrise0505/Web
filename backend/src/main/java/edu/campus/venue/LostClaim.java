package edu.campus.venue;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name="lost_claim", uniqueConstraints=@UniqueConstraint(name="uq_lost_claim_user",columnNames={"item_id","student_id"}))
class LostClaim {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    protected LostClaim() {}
    enum State { PENDING, ACCEPTED, REJECTED }
    @ManyToOne(optional=false) @JoinColumn(name="item_id") LostItem item;
    @ManyToOne(optional=false) @JoinColumn(name="student_id") AppUser student;
    @Column(length=600, nullable=false) String proof;
    @Enumerated(EnumType.STRING) @Column(length=12, nullable=false) State state = State.PENDING;
    @Column(nullable=false) LocalDateTime createdAt;
}
