package edu.campus.venue;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface RepairTicketRepository extends JpaRepository<RepairTicket, Long> {
    @EntityGraph(attributePaths = {"venue", "reporter", "handler"})
    List<RepairTicket> findAllByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"venue", "reporter", "handler"})
    List<RepairTicket> findByReporterIdOrderByCreatedAtDescIdDesc(Long reporterId);

    long countByStatus(RepairTicket.Status status);

    @Query("select t.status as status, count(t) as total from RepairTicket t group by t.status")
    List<StatusCount> countGroupByStatus();

    @Query("select t.category as category, count(t) as total from RepairTicket t group by t.category order by count(t) desc, t.category asc")
    List<CategoryCount> countGroupByCategory();

    interface StatusCount {
        RepairTicket.Status getStatus();
        long getTotal();
    }

    interface CategoryCount {
        String getCategory();
        long getTotal();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RepairTicket t where t.id = :id")
    Optional<RepairTicket> lockById(@Param("id") Long id);
}

interface EquipmentRepository extends JpaRepository<Equipment, Long> {
    @EntityGraph(attributePaths = "venue")
    List<Equipment> findAllByOrderByNameAscIdAsc();

    @EntityGraph(attributePaths = "venue")
    List<Equipment> findByEnabledTrueOrderByNameAscIdAsc();

    @Query("""
            select count(e) as items, coalesce(sum(e.stock), 0) as stock,
                   coalesce(sum(e.available), 0) as available
            from Equipment e where e.enabled = true and e.deleted = false and e.venue.deleted = false
            """)
    StockSummary stockSummary();

    interface StockSummary {
        long getItems();
        long getStock();
        long getAvailable();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Equipment e where e.id = :id")
    Optional<Equipment> lockById(@Param("id") Long id);
}

interface EquipmentLoanRepository extends JpaRepository<EquipmentLoan, Long> {
    @EntityGraph(attributePaths = {"borrower", "venue", "items", "items.equipment"})
    List<EquipmentLoan> findAllByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"borrower", "venue", "items", "items.equipment"})
    List<EquipmentLoan> findByBorrowerIdOrderByCreatedAtDescIdDesc(Long borrowerId);

    long countByStatus(EquipmentLoan.Status status);

    long countByStatusInAndDueDateBefore(List<EquipmentLoan.Status> statuses, LocalDate date);
    @Query("select count(i) > 0 from EquipmentLoanItem i where i.equipment.id = :id and i.loan.status in :statuses")
    boolean hasActiveForItem(@Param("id") Long id, @Param("statuses") java.util.Collection<EquipmentLoan.Status> statuses);

    @Query("select l.status as status, count(l) as total from EquipmentLoan l group by l.status")
    List<StatusCount> countGroupByStatus();

    interface StatusCount {
        EquipmentLoan.Status getStatus();
        long getTotal();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from EquipmentLoan l where l.id = :id")
    Optional<EquipmentLoan> lockById(@Param("id") Long id);
}

interface CampusActivityRepository extends JpaRepository<CampusActivity, Long> {
    @EntityGraph(attributePaths = {"venue", "organizer"})
    List<CampusActivity> findAllByOrderByStartsAtAscIdAsc();

    long countByPublishedTrue();

    @Query("select count(a) from CampusActivity a where a.deleted = false and a.venue.deleted = false")
    long countActiveActivities();

    @Query("""
            select count(a) as total, coalesce(sum(a.capacity), 0) as capacity
            from CampusActivity a where a.published = true and a.deleted = false and a.venue.deleted = false
            """)
    PublishedSummary publishedSummary();

    interface PublishedSummary {
        long getTotal();
        long getCapacity();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CampusActivity a where a.id = :id")
    Optional<CampusActivity> lockById(@Param("id") Long id);
}

interface ActivityEnrollmentRepository extends JpaRepository<ActivityEnrollment, Long> {
    long countByActivityIdAndActiveTrue(Long activityId);

    long countByActiveTrue();

    @Query("select count(e) from ActivityEnrollment e where e.active = true and e.activity.published = true and e.activity.deleted = false and e.activity.venue.deleted = false")
    long countActiveInPublished();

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
