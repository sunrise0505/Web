package edu.campus.venue;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface RepairTicketRepository extends JpaRepository<RepairTicket, Long> {
    @EntityGraph(attributePaths = {"venue", "reporter", "handler"})
    List<RepairTicket> findAllByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"venue", "reporter", "handler"})
    List<RepairTicket> findByReporterIdOrderByCreatedAtDescIdDesc(Long reporterId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RepairTicket t where t.id = :id")
    Optional<RepairTicket> lockById(@Param("id") Long id);
}

interface EquipmentRepository extends JpaRepository<Equipment, Long> {
    @EntityGraph(attributePaths = "venue")
    List<Equipment> findAllByOrderByNameAscIdAsc();

    @EntityGraph(attributePaths = "venue")
    List<Equipment> findByEnabledTrueOrderByNameAscIdAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Equipment e where e.id = :id")
    Optional<Equipment> lockById(@Param("id") Long id);
}

interface EquipmentLoanRepository extends JpaRepository<EquipmentLoan, Long> {
    @EntityGraph(attributePaths = {"borrower", "venue", "items", "items.equipment"})
    List<EquipmentLoan> findAllByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"borrower", "venue", "items", "items.equipment"})
    List<EquipmentLoan> findByBorrowerIdOrderByCreatedAtDescIdDesc(Long borrowerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from EquipmentLoan l where l.id = :id")
    Optional<EquipmentLoan> lockById(@Param("id") Long id);
}

interface CampusActivityRepository extends JpaRepository<CampusActivity, Long> {
    @EntityGraph(attributePaths = {"venue", "organizer"})
    List<CampusActivity> findAllByOrderByStartsAtAscIdAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CampusActivity a where a.id = :id")
    Optional<CampusActivity> lockById(@Param("id") Long id);
}

interface ActivityEnrollmentRepository extends JpaRepository<ActivityEnrollment, Long> {
    long countByActivityIdAndActiveTrue(Long activityId);

    Optional<ActivityEnrollment> findByActivityIdAndStudentId(Long activityId, Long studentId);

    List<ActivityEnrollment> findByStudentId(Long studentId);

    @EntityGraph(attributePaths = "student")
    List<ActivityEnrollment> findByActivityIdOrderByRegisteredAtAscIdAsc(Long activityId);

    @Query("select e.activity.id as activityId, count(e) as total from ActivityEnrollment e where e.active = true group by e.activity.id")
    List<ActivityCount> countActiveByActivity();

    interface ActivityCount {
        Long getActivityId();
        long getTotal();
    }
}
