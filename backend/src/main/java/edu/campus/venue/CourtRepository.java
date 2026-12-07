package edu.campus.venue;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourtRepository extends JpaRepository<Court, Long> {
    List<Court> findByVenueIdOrderById(Long venueId);
    Optional<Court> findByVenueIdAndName(Long venueId, String name);
    Optional<Court> findByIdAndVenueId(Long id, Long venueId);
}
