package edu.campus.venue;

import java.time.LocalDate;
import java.util.*;
import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
public class VenueController {
    private final VenueRepository venues;
    private final BookingService bookings;
    private final CourtRepository courts;
    private final CampusRepository campuses;
    public VenueController(VenueRepository venues, BookingService bookings, CourtRepository courts, CampusRepository campuses) {
        this.venues = venues; this.bookings = bookings; this.courts = courts; this.campuses = campuses;
    }
    @GetMapping("/api/venues") List<Venue> list() { return venues.findAll().stream().sorted(Comparator.comparing(v -> v.id)).toList(); }
    @GetMapping("/api/venues/{id}/slots") List<ApiModels.Slot> slots(@PathVariable Long id, @RequestParam LocalDate date,
            @RequestParam(required = false) Long courtId) { return bookings.slots(id, date, courtId); }
    @GetMapping("/api/venues/{id}/courts") List<ApiModels.CourtView> listCourts(@PathVariable Long id) {
        if (!venues.existsById(id)) throw new ResponseStatusException(NOT_FOUND, "场馆不存在");
        return courts.findByVenueIdOrderById(id).stream().map(ApiModels.CourtView::from).toList();
    }
    @PostMapping("/api/admin/venues/{id}/courts") @ResponseStatus(CREATED) @Transactional(isolation = Isolation.READ_COMMITTED)
    ApiModels.CourtView addCourt(@PathVariable Long id, @Valid @RequestBody ApiModels.CourtRequest request) {
        Venue venue = venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        ensureDefaultCourt(venue);
        String name = request.name().strip();
        if (courts.findByVenueIdAndName(id, name).isPresent()) throw new ResponseStatusException(CONFLICT, "场馆已有同名场地");
        return ApiModels.CourtView.from(courts.save(new Court(venue, name)));
    }
    @PutMapping("/api/admin/venues/{id}/courts/{courtId}") @Transactional(isolation = Isolation.READ_COMMITTED)
    ApiModels.CourtView updateCourt(@PathVariable Long id, @PathVariable Long courtId, @Valid @RequestBody ApiModels.CourtStatusRequest request) {
        venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        Court court = courts.findByIdAndVenueId(courtId, id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场地不存在"));
        court.enabled = request.enabled();
        return ApiModels.CourtView.from(court);
    }
    @PostMapping("/api/admin/venues") @ResponseStatus(CREATED) @Transactional
    Venue create(@Valid @RequestBody ApiModels.VenueRequest r) { return save(new Venue(), r); }
    @PutMapping("/api/admin/venues/{id}") @Transactional
    Venue update(@PathVariable Long id, @Valid @RequestBody ApiModels.VenueRequest r) {
        return save(venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在")), r);
    }
    private Venue save(Venue v, ApiModels.VenueRequest r) {
        if (r.closeHour() <= r.openHour()) throw new ResponseStatusException(BAD_REQUEST, "关闭时间必须晚于开放时间");
        v.campus = r.campus();
        v.campusRecord = campuses.findByName(r.campus())
                .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "校区尚未初始化"));
        v.name = r.name().trim(); v.category = r.category(); v.location = r.location().trim(); v.description = r.description().trim();
        v.capacity = r.capacity(); v.openHour = r.openHour(); v.closeHour = r.closeHour(); v.enabled = r.enabled(); v.theme = r.theme();
        venues.save(v);
        ensureDefaultCourt(v);
        return v;
    }
    private void ensureDefaultCourt(Venue venue) {
        if (courts.findByVenueIdAndName(venue.id, Court.DEFAULT_NAME).isEmpty()) {
            courts.save(new Court(venue, Court.DEFAULT_NAME));
        }
    }
}
