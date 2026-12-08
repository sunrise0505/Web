package edu.campus.venue;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CourtRepository extends JpaRepository<Court, Long> {
    List<Court> findByVenueIdOrderById(Long venueId);
    Optional<Court> findByVenueIdAndName(Long venueId, String name);
    Optional<Court> findByIdAndVenueId(Long id, Long venueId);

    /** 每个开放场馆的可用场地数与每日开放小时数，用于计算场地占用率的分母。 */
    @Query("""
            select v.id as venueId, count(c) as courts, (v.closeHour - v.openHour) as hours
            from Court c join c.venue v
            where c.enabled = true and c.deleted = false and v.enabled = true and v.deleted = false
            group by v.id, v.closeHour, v.openHour
            """)
    List<OpenCourtHours> openCourtHours();

    interface OpenCourtHours {
        Long getVenueId();
        long getCourts();
        int getHours();
    }
}
