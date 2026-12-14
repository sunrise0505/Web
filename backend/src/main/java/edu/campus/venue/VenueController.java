package edu.campus.venue;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
    private final BookingRepository bookingRecords;
    private final java.time.Clock clock;
    public VenueController(VenueRepository venues, BookingService bookings, CourtRepository courts, CampusRepository campuses, BookingRepository bookingRecords, java.time.Clock clock) {
        this.venues = venues; this.bookings = bookings; this.courts = courts; this.campuses = campuses; this.bookingRecords = bookingRecords; this.clock = clock;
    }
    @GetMapping("/api/venues") List<Venue> list() { return venues.findAll().stream().filter(v -> !v.deleted).sorted(Comparator.comparing(v -> v.id)).toList(); }
    @GetMapping("/api/admin/venues") List<Venue> adminList(@RequestParam(defaultValue = "false") boolean includeDeleted) {
        return venues.findAll().stream().filter(v -> includeDeleted || !v.deleted).sorted(Comparator.comparing(v -> v.id)).toList();
    }
    @DeleteMapping("/api/admin/venues/{id}") @ResponseStatus(NO_CONTENT) @Transactional(isolation = Isolation.READ_COMMITTED)
    void deleteVenue(@PathVariable Long id) {
        Venue venue = venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (bookingRecords.existsActiveForVenue(id, now.toLocalDate(), now.getHour(),
                Booking.Status.PENDING, Booking.Status.APPROVED, Booking.Status.CHECKED_IN))
            throw new ResponseStatusException(CONFLICT, "请先取消或处理该场馆未结束的预约");
        venue.deleted = true;
    }
    @PostMapping("/api/admin/venues/{id}/restore") @ResponseStatus(NO_CONTENT) @Transactional
    void restoreVenue(@PathVariable Long id) { venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在")).deleted = false; }
    @GetMapping("/api/admin/venues/{id}/courts") List<ApiModels.CourtView> adminCourts(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean includeDeleted) {
        if (!venues.existsById(id)) throw new ResponseStatusException(NOT_FOUND, "场馆不存在");
        return courts.findByVenueIdOrderById(id).stream().filter(c -> includeDeleted || !c.deleted).map(ApiModels.CourtView::from).toList();
    }
    @DeleteMapping("/api/admin/venues/{id}/courts/{courtId}") @ResponseStatus(NO_CONTENT) @Transactional(isolation = Isolation.READ_COMMITTED)
    void deleteCourt(@PathVariable Long id, @PathVariable Long courtId) {
        venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        Court court = courts.findByIdAndVenueId(courtId, id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场地不存在"));
        if (Court.DEFAULT_NAME.equals(court.name)) throw new ResponseStatusException(CONFLICT, "默认场地不可删除");
        LocalDateTime now = LocalDateTime.now(clock);
        if (bookingRecords.existsActiveForCourt(courtId, now.toLocalDate(), now.getHour(),
                Booking.Status.PENDING, Booking.Status.APPROVED, Booking.Status.CHECKED_IN))
            throw new ResponseStatusException(CONFLICT, "请先取消或处理该场地未结束的预约");
        court.deleted = true;
    }
    @PostMapping("/api/admin/venues/{id}/courts/{courtId}/restore") @ResponseStatus(NO_CONTENT) @Transactional(isolation = Isolation.READ_COMMITTED)
    void restoreCourt(@PathVariable Long id, @PathVariable Long courtId) {
        Venue venue = venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        if (venue.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复所属场馆");
        courts.findByIdAndVenueId(courtId, id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场地不存在")).deleted = false;
    }
    @GetMapping("/api/venues/{id}/slots") List<ApiModels.Slot> slots(@PathVariable Long id, @RequestParam LocalDate date,
            @RequestParam(required = false) Long courtId) { return bookings.slots(id, date, courtId); }
    @GetMapping("/api/venues/{id}/courts") List<ApiModels.CourtView> listCourts(@PathVariable Long id) {
        if (venues.findById(id).filter(v -> !v.deleted).isEmpty()) throw new ResponseStatusException(NOT_FOUND, "场馆不存在");
        return courts.findByVenueIdOrderById(id).stream().filter(c -> !c.deleted).map(ApiModels.CourtView::from).toList();
    }
    @PostMapping("/api/admin/venues/{id}/courts") @ResponseStatus(CREATED) @Transactional(isolation = Isolation.READ_COMMITTED)
    ApiModels.CourtView addCourt(@PathVariable Long id, @Valid @RequestBody ApiModels.CourtRequest request) {
        Venue venue = venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        if (venue.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复场馆");
        ensureDefaultCourt(venue);
        String name = request.name().strip();
        if ("羽毛球".equals(venue.category) || "篮球".equals(venue.category)) {
            String key = Court.numberKey(name);
            if (courts.findByVenueIdOrderById(id).stream().anyMatch(c -> Court.numberKey(c.name).equals(key))) {
                throw new ResponseStatusException(CONFLICT, "场地名称或编号已存在，请检查已删除的场地");
            }
        } else if (courts.findByVenueIdAndName(id, name).isPresent()) {
            throw new ResponseStatusException(CONFLICT, "场馆已有同名场地");
        }
        return ApiModels.CourtView.from(courts.save(new Court(venue, name)));
    }
    @PutMapping("/api/admin/venues/{id}/courts/{courtId}") @Transactional(isolation = Isolation.READ_COMMITTED)
    ApiModels.CourtView updateCourt(@PathVariable Long id, @PathVariable Long courtId, @Valid @RequestBody ApiModels.CourtStatusRequest request) {
        venues.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        Court court = courts.findByIdAndVenueId(courtId, id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场地不存在"));
        if (court.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复场地");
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
        if (v.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复场馆");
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
