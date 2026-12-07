package edu.campus.venue;

import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.CREATED;

@RestController
public class ReviewController {
    private final ReviewService reviews;
    public ReviewController(ReviewService reviews) { this.reviews = reviews; }

    @GetMapping("/api/venues/{venueId}/reviews")
    ReviewModels.ReviewPage forVenue(@PathVariable Long venueId, @RequestParam(defaultValue = "0") int page) {
        return reviews.forVenue(venueId, page);
    }
    @GetMapping("/api/reviews/mine")
    ReviewModels.ReviewPage mine(Principal principal, @RequestParam(defaultValue = "0") int page) {
        return reviews.mine(principal.getName(), page);
    }
    @GetMapping("/api/reviews/eligible-bookings")
    List<ApiModels.BookingView> eligibleBookings(Principal principal) { return reviews.eligibleBookings(principal.getName()); }
    @GetMapping("/api/reviews/{id}")
    ReviewModels.ReviewView get(Principal principal, @PathVariable Long id) { return reviews.get(principal.getName(), id); }
    @GetMapping("/api/admin/reviews")
    ReviewModels.ReviewPage forManagement(Principal principal, @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "false") boolean unrepliedOnly) {
        return reviews.forManagement(principal.getName(), page, unrepliedOnly);
    }
    @PostMapping("/api/bookings/{id}/review") @ResponseStatus(CREATED)
    ReviewModels.ReviewView create(Principal principal, @PathVariable Long id, @Valid @RequestBody ReviewModels.CreateRequest request) {
        return reviews.create(principal.getName(), id, request.rating().intValueExact(), request.comment());
    }
    @PutMapping("/api/admin/reviews/{id}/reply")
    ReviewModels.ReviewView reply(Principal principal, @PathVariable Long id, @Valid @RequestBody ReviewModels.ReplyRequest request) {
        return reviews.reply(principal.getName(), id, request.reply());
    }
}
