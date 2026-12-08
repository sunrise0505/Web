package edu.campus.venue;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface VenueRepository extends JpaRepository<Venue, Long> {
    long countByEnabledTrueAndDeletedFalse();
    long countByDeletedFalse();

    @Query("""
            select v.campus as campus, count(v) as venueCount,
                   sum(case when v.enabled then 1 else 0 end) as openCount
            from Venue v
            where v.deleted = false
            group by v.campus
            order by v.campus
            """)
    List<CampusVenueCount> countByCampus();

    interface CampusVenueCount {
        String getCampus();
        long getVenueCount();
        long getOpenCount();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Venue v where v.id = :id")
    Optional<Venue> lockById(@Param("id") Long id);
}
