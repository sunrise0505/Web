package edu.campus.venue;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name="volunteer_signup", uniqueConstraints=@UniqueConstraint(name="uq_volunteer_shift_student",columnNames={"shift_id","student_id"}),
        indexes=@Index(name="idx_volunteer_signup_student", columnList="student_id,state"))
class VolunteerSignup {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    protected VolunteerSignup() {}
    enum State { ENROLLED, CANCELLED, COMPLETED, ABSENT }
    @ManyToOne(optional=false) @JoinColumn(name="shift_id") VolunteerShift shift;
    @ManyToOne(optional=false) @JoinColumn(name="student_id") AppUser student;
    @ManyToOne @JoinColumn(name="confirmed_by_id") AppUser confirmedBy;
    @Enumerated(EnumType.STRING) @Column(length=12, nullable=false) State state = State.ENROLLED;
    @Column(nullable=false) LocalDateTime createdAt;
    @Column(nullable=false) int serviceMinutes;
    LocalDateTime confirmedAt;
}
