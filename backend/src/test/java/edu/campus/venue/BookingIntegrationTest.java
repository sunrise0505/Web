package edu.campus.venue;

import java.time.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.concurrent.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:venue-test;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "app.seed-enabled=false",
    "app.notifications.reminders-enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BookingIntegrationTest {
    @TestConfiguration static class TimeConfig {
        @Bean @Primary Clock testClock() { return Clock.fixed(Instant.parse("2026-10-26T00:00:00Z"), ZoneId.of("Asia/Shanghai")); }
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired EquipmentRepository equipment;
    @Autowired BookingService service;
    @Autowired VenueRepository venues;
    @Autowired BookingRepository bookings;
    @Autowired UserAvatarRepository avatars;
    @Autowired UserProfileRepository profiles;
    @Autowired UserRepository users;
    @Autowired NotificationRepository notifications;
    @Autowired VenueReviewRepository reviews;
    @Autowired NotificationService inbox;
    @Autowired CourtRepository courts;
    @Autowired CampusRepository campuses;
    @Autowired SlotOccupancyRepository occupancy;
    @Autowired BookingEventRepository events;
    @Autowired PasswordEncoder encoder;
    Venue venue;
    LocalDate tomorrow = LocalDate.of(2026, 10, 27);
    @BeforeEach void setup() {
        jdbc.update("delete from lost_claim");
        jdbc.update("delete from lost_item");
        jdbc.update("delete from volunteer_signup");
        jdbc.update("delete from volunteer_shift");
        jdbc.update("delete from volunteer_position");
        notifications.deleteAll(); reviews.deleteAll();
        jdbc.update("delete from password_recovery_code");
        jdbc.update("delete from password_reset_request");
        jdbc.update("delete from activity_enrollment");
        jdbc.update("delete from campus_activity");
        jdbc.update("delete from equipment_loan_item");
        jdbc.update("delete from equipment_loan");
        jdbc.update("delete from equipment");
        jdbc.update("delete from repair_ticket");
        occupancy.deleteAll();
        events.deleteAll();
        avatars.deleteAll();
        profiles.deleteAll();
        bookings.deleteAll(); courts.deleteAll(); venues.deleteAll(); users.deleteAll(); campuses.deleteAll();
        campuses.saveAll(List.of(new Campus("中心校区"), new Campus("兴隆山校区"), new Campus("青岛校区")));
        users.save(new AppUser("admin", encoder.encode("Admin123!"), "管理员", "ADMIN"));
        users.save(new AppUser("student", encoder.encode("Student123!"), "学生甲", "STUDENT"));
        users.save(new AppUser("student2", encoder.encode("Student123!"), "学生乙", "STUDENT"));
        venue = venues.save(new Venue("测试羽毛球场", "羽毛球", "测试体育馆", "测试场馆", 4, 8, 22, "court"));
    }
    ApiModels.BookingRequest requestAt(int hour) { return new ApiModels.BookingRequest(venue.id, tomorrow, hour, 1, 2, "双打练习"); }

    @Test void lostFoundKeepsProofPrivateAndCanConfirmOnlyOneClaim() throws Exception {
        users.save(new AppUser("student3", encoder.encode("Student123!"), "学生丙", "STUDENT"));
        var owner = user("student").roles("STUDENT");
        var applicant = user("student2").roles("STUDENT");
        var other = user("student3").roles("STUDENT");
        var result = mvc.perform(post("/api/lost-found").with(owner).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("venueId", venue.id, "kind", "FOUND",
                        "title", "运动水杯", "description", "球场入口拾获", "occurrenceDate", "2026-10-25"))))
                .andExpect(status().isCreated()).andReturn();
        long item = json.readTree(result.getResponse().getContentAsByteArray()).get("id").asLong();
        mvc.perform(get("/api/notifications/unread-count").with(applicant))
                .andExpect(jsonPath("$.latestLostId").value(item));
        mvc.perform(get("/api/notifications/unread-count").with(owner))
                .andExpect(jsonPath("$.latestLostId").value(0));
        String claims = "/api/lost-found/" + item + "/claims";
        String proof = "{\"proof\":\"杯底有特别贴纸\"}";
        var application = mvc.perform(post(claims).with(applicant).with(csrf()).contentType("application/json").content(proof))
                .andExpect(status().isCreated()).andReturn();
        long claim = json.readTree(application.getResponse().getContentAsByteArray()).get("id").asLong();
        for (String recipient : List.of("student", "admin")) {
            var message = inbox.list(recipient, 0, true).items().getFirst();
            assertEquals("LOST_CLAIM", message.type());
            assertEquals(item, message.lostItemId());
            assertFalse(message.message().contains("特别贴纸"));
        }
        assertEquals(0, inbox.unreadCount("student3"));
        mvc.perform(get(claims).with(other)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(claims).with(owner)).andExpect(status().isOk()).andExpect(jsonPath("$[0].proof").value("杯底有特别贴纸"));
        mvc.perform(post(claims).with(other).with(csrf()).contentType("application/json").content("{\"proof\":\"另一条线索\"}"))
                .andExpect(status().isCreated());
        String decision = claims + "/" + claim + "/decision";
        mvc.perform(post(decision).with(other).with(csrf()).contentType("application/json").content("{\"accept\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(decision).with(owner).with(csrf()).contentType("application/json").content("{\"accept\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get(claims).with(other)).andExpect(status().isOk()).andExpect(jsonPath("$[0].state").value("REJECTED"));
        assertEquals("LOST_ACCEPTED", inbox.list("student2", 0, true).items().getFirst().type());
        assertEquals("LOST_REJECTED", inbox.list("student3", 0, true).items().getFirst().type());
        assertEquals(0, inbox.latestLostId("student2"));
        mvc.perform(get("/api/lost-found").with(applicant)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].state").value("RETURNED")).andExpect(jsonPath("$[0].proof").doesNotExist());
    }

    private Map<String, Object> shiftForm(String start, String end, int capacity, Number credit) {
        return Map.of("startsAt", start, "endsAt", end, "capacity", capacity, "creditMinutes", credit);
    }

    private ResultActions postPosition(List<Map<String, Object>> shifts) throws Exception {
        return mvc.perform(post("/api/admin/volunteering/positions").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "title", "比赛检录", "description", "协助核对名单", "shifts", shifts))));
    }

    @Test void volunteerBatchPublishesDistinctCreditsAndSeats() throws Exception {
        var early = shiftForm("2026-10-27T08:00", "2026-10-27T09:00", 2, 45);
        var late = shiftForm("2026-10-27T09:00", "2026-10-27T10:30", 5, 90);
        var result = postPosition(List.of(late, early)).andExpect(status().isCreated()).andReturn();
        long position = json.readTree(result.getResponse().getContentAsByteArray()).asLong();
        mvc.perform(get("/api/volunteering").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.positions.length()").value(1))
                .andExpect(jsonPath("$.positions[0].shifts.length()").value(2))
                .andExpect(jsonPath("$.positions[0].shifts[0].capacity").value(2))
                .andExpect(jsonPath("$.positions[0].shifts[0].creditMinutes").value(45))
                .andExpect(jsonPath("$.positions[0].shifts[0].plannedMinutes").value(60))
                .andExpect(jsonPath("$.positions[0].shifts[1].capacity").value(5))
                .andExpect(jsonPath("$.positions[0].shifts[1].creditMinutes").value(90))
                .andExpect(jsonPath("$.totalMinutes").value(0));
        mvc.perform(post("/api/admin/volunteering/positions/" + position + "/shifts")
                .with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(early))).andExpect(status().isConflict());
    }

    @Test void invalidVolunteerBatchLeavesNoPositionOrShifts() throws Exception {
        var first = shiftForm("2026-10-27T09:00", "2026-10-27T10:00", 1, 60);
        postPosition(List.of()).andExpect(status().isBadRequest());
        for (var invalid : List.of(first,
                shiftForm("2026-10-26T07:00", "2026-10-26T09:00", 1, 30),
                shiftForm("2026-10-27T11:00", "2026-10-27T11:00", 1, 1),
                shiftForm("2026-10-27T11:00", "2026-10-28T11:01", 1, 30),
                shiftForm("2026-10-27T11:00", "2026-10-27T12:00", 201, 60),
                shiftForm("2026-10-27T11:00", "2026-10-27T12:00", 1, 61),
                shiftForm("2026-10-27T11:00", "2026-10-27T12:00", 1, 0),
                shiftForm("2026-10-27T11:00", "2026-10-27T12:00", 1, 1.5))) {
            postPosition(List.of(first, invalid)).andExpect(status().isBadRequest());
        }
        assertEquals(0, jdbc.queryForObject("select count(*) from volunteer_position", Integer.class));
        assertEquals(0, jdbc.queryForObject("select count(*) from volunteer_shift", Integer.class));
    }

    @Test void volunteerSignupNotifiesAdminsOncePerSuccessfulEnrollment() throws Exception {
        users.save(new AppUser("admin2", encoder.encode("Admin123!"), "管理员乙", "ADMIN"));
        postPosition(List.of(shiftForm("2026-10-27T08:00", "2026-10-27T09:00", 1, 45)))
                .andExpect(status().isCreated());
        long shift = jdbc.queryForObject("select id from volunteer_shift", Long.class);
        String signup = "/api/volunteering/shifts/" + shift + "/signup";
        var student = user("student").roles("STUDENT");
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(signup).with(user("student2").roles("STUDENT")).with(csrf())).andExpect(status().isConflict());
        for (String admin : List.of("admin", "admin2")) {
            assertEquals(1, inbox.unreadCount(admin));
            var notice = inbox.list(admin, 0, true).items().getFirst();
            assertEquals("VOLUNTEER_SIGNUP", notice.type());
            assertEquals(shift, notice.volunteerShiftId());
            assertTrue(notice.message().contains("学生甲"));
            assertTrue(notice.message().contains("比赛检录"));
            assertTrue(notice.message().contains("10月27日 08:00—09:00"));
        }
        assertEquals(0, inbox.unreadCount("student"));
        assertEquals(0, inbox.unreadCount("student2"));
        mvc.perform(delete(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        assertEquals(1, inbox.unreadCount("admin"));
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        assertEquals(2, inbox.unreadCount("admin"));
    }

    @Test void volunteerDeletionProtectsActiveSignupsAndKeepsSeparateRestores() throws Exception {
        var admin = user("admin").roles("ADMIN");
        var student = user("student").roles("STUDENT");
        var response = postPosition(List.of(shiftForm("2026-10-27T08:00", "2026-10-27T09:00", 2, 45)))
                .andExpect(status().isCreated()).andReturn();
        long id = json.readTree(response.getResponse().getContentAsByteArray()).asLong();
        long shift = jdbc.queryForObject("select id from volunteer_shift where position_id=?", Long.class, id);
        String posPath = "/api/admin/volunteering/positions/" + id;
        String shiftPath = "/api/admin/volunteering/shifts/" + shift;
        String signup = "/api/volunteering/shifts/" + shift + "/signup";
        String portal = "/api/volunteering";
        mvc.perform(delete(posPath).with(student).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete(shiftPath).with(student).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete(posPath).with(admin).with(csrf())).andExpect(status().isConflict());
        mvc.perform(delete(shiftPath).with(admin).with(csrf())).andExpect(status().isConflict());
        mvc.perform(delete(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete(shiftPath).with(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isConflict());
        mvc.perform(get(portal).param("includeDeleted","true").with(student))
                .andExpect(jsonPath("$.positions.length()").value(0));
        mvc.perform(delete(posPath).with(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(portal).with(admin)).andExpect(jsonPath("$.positions.length()").value(0));
        mvc.perform(get(portal).param("includeDeleted","true").with(admin))
                .andExpect(jsonPath("$.positions[0].deleted").value(true))
                .andExpect(jsonPath("$.positions[0].shifts[0].deleted").value(true));
        mvc.perform(post(shiftPath + "/restore").with(admin).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(posPath + "/restore").with(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(shiftPath + "/restore").with(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete(posPath).with(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(posPath + "/restore").with(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isNoContent());
    }

    @Test void volunteerShiftsEnforceCapacityConflictAndAttendanceWindow() throws Exception {
        var admin = user("admin").roles("ADMIN");
        var student = user("student").roles("STUDENT");
        var friend = user("student2").roles("STUDENT");
        var add = postPosition(List.of(shiftForm("2026-10-27T09:00", "2026-10-27T10:00", 1, 45)))
                .andExpect(status().isCreated()).andReturn();
        long position = json.readTree(add.getResponse().getContentAsByteArray()).asLong();
        long first = jdbc.queryForObject("select id from volunteer_shift where position_id=?", Long.class, position);
        long second = addVolunteerShift(position, "2026-10-27T09:30", "2026-10-27T10:30");
        String signup = "/api/volunteering/shifts/" + first + "/signup";
        mvc.perform(post(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(friend).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post("/api/volunteering/shifts/" + second + "/signup").with(student).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(delete(signup).with(student).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(signup).with(friend).with(csrf())).andExpect(status().isNoContent());
        String roster = "/api/admin/volunteering/shifts/" + first + "/roster";
        mvc.perform(get(roster).with(student)).andExpect(status().isForbidden());
        long entry = jdbc.queryForObject("select id from volunteer_signup where shift_id=? and state='ENROLLED'", Long.class, first);
        String attendance = roster + "/" + entry;
        mvc.perform(post(attendance).with(admin).with(csrf()).contentType("application/json").content("{\"minutes\":45}"))
                .andExpect(status().isConflict());
        jdbc.update("update volunteer_shift set starts_at=?, ends_at=? where id=?", tomorrow.minusDays(1).atTime(6, 0),
                tomorrow.minusDays(1).atTime(7, 0), first);
        mvc.perform(post(attendance).with(admin).with(csrf()).contentType("application/json").content("{\"minutes\":46}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(attendance).with(admin).with(csrf()).contentType("application/json").content("{\"minutes\":45}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/volunteering").with(friend)).andExpect(status().isOk()).andExpect(jsonPath("$.totalMinutes").value(45));
        mvc.perform(get("/api/volunteering").with(student)).andExpect(status().isOk()).andExpect(jsonPath("$.totalMinutes").value(0));
        mvc.perform(delete("/api/admin/volunteering/positions/" + position).with(admin).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/volunteering").with(friend)).andExpect(jsonPath("$.totalMinutes").value(45))
                .andExpect(jsonPath("$.positions.length()").value(0));
        mvc.perform(get("/api/volunteering").param("mineOnly", "true").with(friend))
                .andExpect(jsonPath("$.positions[0].shifts.length()").value(1))
                .andExpect(jsonPath("$.positions[0].shifts[0].myMinutes").value(45))
                .andExpect(jsonPath("$.positions[0].shifts[0].canEnroll").value(false));
    }

    private long addVolunteerShift(long position, String start, String end) throws Exception {
        var result = mvc.perform(post("/api/admin/volunteering/positions/" + position + "/shifts")
                .with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("startsAt", start, "endsAt", end, "capacity", 1, "creditMinutes", 60))))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).asLong();
    }

    @Test void numberedCourtsReserveOneForTheDefaultAndRejectDuplicateNumbers() throws Exception {
        courts.save(new Court(venue, Court.DEFAULT_NAME));
        var second = courts.save(new Court(venue, "2 号场"));
        for (String name : List.of("1 号场", "1号场地", "2号场")) {
            mvc.perform(post("/api/admin/venues/" + venue.id + "/courts").with(user("admin").roles("ADMIN")).with(csrf())
                    .contentType("application/json").content(json.writeValueAsBytes(Map.of("name", name))))
                    .andExpect(status().isConflict());
        }
        var created = service.create("student", requestAt(18));
        assertEquals("羽毛球", created.venueCategory());
        assertEquals(Court.DEFAULT_NAME, created.courtName());
        assertEquals("AVAILABLE", service.slots(venue.id, tomorrow, second.id).stream()
                .filter(s -> s.hour() == 18).findFirst().orElseThrow().status());
    }

    @Test void courtsBookIndependentlyAndCancellationKeepsAuditHistory() throws Exception {
        var first = courts.save(new Court(venue, Court.DEFAULT_NAME));
        var second = courts.save(new Court(venue, "2 号场"));
        var firstBooking = service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow, 18, 2, 2, "练球", first.id));
        assertEquals(List.of(18, 19), occupancy.findByBookingIdOrderBySlotHour(firstBooking.id()).stream().map(slot -> slot.slotHour).toList());
        var secondBooking = service.create("student2", new ApiModels.BookingRequest(venue.id, tomorrow, 18, 2, 2, "练球", second.id));
        assertEquals("2 号场", secondBooking.courtName());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.create("student2",
                new ApiModels.BookingRequest(venue.id, tomorrow, 19, 1, 2, "练球", first.id))).getStatusCode().value());
        service.changeStatus("admin", firstBooking.id(), "approve");
        service.changeStatus("student", firstBooking.id(), "cancel");
        assertTrue(occupancy.findByBookingIdOrderBySlotHour(firstBooking.id()).isEmpty());
        assertEquals("AVAILABLE", service.slots(venue.id, tomorrow, first.id).stream().filter(s -> s.hour() == 19).findFirst().orElseThrow().status());
        assertEquals("BUSY", service.slots(venue.id, tomorrow, second.id).stream().filter(s -> s.hour() == 19).findFirst().orElseThrow().status());
        mvc.perform(get("/api/bookings/" + firstBooking.id() + "/events").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[1].actorName").value("管理员"))
                .andExpect(jsonPath("$[1].fromStatus").value("PENDING"))
                .andExpect(jsonPath("$[1].toStatus").value("APPROVED"))
                .andExpect(jsonPath("$[2].toStatus").value("CANCELLED"));
        mvc.perform(get("/api/bookings/" + firstBooking.id() + "/events").with(user("student2").roles("STUDENT")))
                .andExpect(status().isNotFound());
    }

    @Test void expiredBookingReleasesItsRemainingOccupiedHourForRebooking() {
        var court = courts.save(new Court(venue, Court.DEFAULT_NAME));
        var today = tomorrow.minusDays(1);
        Booking expired = saveBooking("student", today, 8, 2, Booking.Status.PENDING);
        expired.court = court;
        bookings.save(expired);
        occupancy.saveAll(List.of(new SlotOccupancy(expired, 8), new SlotOccupancy(expired, 9)));
        var replacement = service.create("student2", new ApiModels.BookingRequest(venue.id, today, 9, 1, 2, "练球", court.id));
        assertTrue(occupancy.findByBookingIdOrderBySlotHour(expired.id).isEmpty());
        assertEquals(9, occupancy.findByBookingIdOrderBySlotHour(replacement.id()).getFirst().slotHour);
        assertEquals("EXPIRED", service.list("student").getFirst().status());
    }

    @Test void bookingMessagesBelongToRecipientsAndPersistReadState() throws Exception {
        long bookingId = service.create("student", requestAt(18)).id();
        mvc.perform(get("/api/notifications").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].bookingId").value(bookingId))
                .andExpect(jsonPath("$.unreadCount").value(1));
        service.changeStatus("admin", bookingId, "approve");
        long messageId = inbox.list("student", 0, false).items().getFirst().id();
        mvc.perform(get("/api/notifications").with(user("student2").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(post("/api/notifications/" + messageId + "/read").with(user("student2").roles("STUDENT")).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/notifications/" + messageId + "/read").with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/notifications/unread-count").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(0));
        service.changeStatus("admin", bookingId, "cancel");
        mvc.perform(post("/api/notifications/read-all").with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isNoContent());
        assertEquals(2, inbox.list("student", 0, false).totalElements());
        assertEquals(0, inbox.list("student", 0, true).totalElements());
    }

    @Test void sendsOnlyOneReminderDuringTheCheckInWindow() {
        LocalDate today = tomorrow.minusDays(1);
        Booking eligible = saveBooking("student", today, 8, 1, Booking.Status.APPROVED);
        saveBooking("student", today, 7, 1, Booking.Status.APPROVED);
        saveBooking("student", today, 9, 1, Booking.Status.APPROVED);
        saveBooking("student2", today, 8, 1, Booking.Status.CHECKED_IN);
        assertEquals(List.of(eligible.id), inbox.reminderCandidateIds());
        inbox.sendCheckInReminder(eligible.id);
        inbox.sendCheckInReminder(eligible.id);
        assertTrue(inbox.reminderCandidateIds().isEmpty());
        assertEquals("CHECK_IN_REMINDER", inbox.list("student", 0, false).items().getFirst().type());
        assertEquals(1, inbox.unreadCount("student"));
    }

    @Test void onlyCompletedBookingsCanBeReviewedAndReplyNotifiesOwnerOnce() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        var finished = saveBooking("student", today, 7, 1, Booking.Status.CHECKED_IN);
        var inProgress = saveBooking("student", today, 8, 1, Booking.Status.CHECKED_IN);
        var missed = saveBooking("student", today, 7, 1, Booking.Status.APPROVED);
        String reviewBody = "{\"rating\":5,\"comment\":\"场地整洁\"}";
        String replyBody = "{\"reply\":\"感谢反馈\"}";
        var student = user("student").roles("STUDENT");
        var admin = user("admin").roles("ADMIN");
        mvc.perform(get("/api/reviews/eligible-bookings").with(student))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(finished.id));
        for (var booking : List.of(inProgress, missed)) {
            mvc.perform(post("/api/bookings/" + booking.id + "/review").with(student).with(csrf())
                    .contentType("application/json").content(reviewBody)).andExpect(status().isConflict());
        }
        String url = "/api/bookings/" + finished.id + "/review";
        mvc.perform(post(url).with(user("student2").roles("STUDENT")).with(csrf())
                .contentType("application/json").content(reviewBody)).andExpect(status().isForbidden());
        mvc.perform(post(url).with(student).with(csrf()).contentType("application/json")
                .content("{\"rating\":4.5,\"comment\":\"场地整洁\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).with(student).with(csrf()).contentType("application/json").content(reviewBody))
                .andExpect(status().isCreated());
        mvc.perform(post(url).with(student).with(csrf()).contentType("application/json").content(reviewBody))
                .andExpect(status().isConflict());
        long id = reviews.findAll().getFirst().id;
        mvc.perform(get("/api/reviews/" + id).with(user("student2").roles("STUDENT"))).andExpect(status().isNotFound());
        String replyUrl = "/api/admin/reviews/" + id + "/reply";
        mvc.perform(put(replyUrl).with(student).with(csrf()).contentType("application/json").content(replyBody))
                .andExpect(status().isForbidden());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put(replyUrl).with(admin).with(csrf()).contentType("application/json").content(replyBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.reply").value("感谢反馈"));
        }
        assertEquals(1, inbox.unreadCount("student"));
        assertEquals(id, inbox.list("student", 0, false).items().getFirst().reviewId());
        mvc.perform(get("/api/venues/" + venue.id + "/reviews").with(student))
                .andExpect(status().isOk()).andExpect(jsonPath("$.averageRating").value(5.0))
                .andExpect(jsonPath("$.items[0].bookingId").doesNotExist());
        mvc.perform(get("/api/statistics").with(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviews.venueRatings[0].name").value("测试羽毛球场"))
                .andExpect(jsonPath("$.reviews.venueRatings[0].averageRating").value(5.0))
                .andExpect(jsonPath("$.reviews.venueRatings[0].count").value(1));
    }

    private Booking saveBooking(String username, LocalDate date, int startHour, int durationHours, Booking.Status status) {
        Booking booking = new Booking();
        booking.user = users.findByUsername(username).orElseThrow();
        booking.venue = venue;
        booking.date = date;
        booking.startHour = startHour;
        booking.durationHours = durationHours;
        booking.status = status;
        booking.participants = 2;
        booking.purpose = "晨练";
        booking.createdAt = tomorrow.minusDays(2).atTime(12, 0);
        return bookings.save(booking);
    }

    @Test void unauthenticatedCannotReadAndCsrfRequired() throws Exception {
        mvc.perform(get("/api/venues")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/bookings").with(user("student").roles("STUDENT"))
            .contentType("application/json").content(json.writeValueAsString(requestAt(18)))).andExpect(status().isForbidden());
    }
    @Test void loginPersistsSessionAndHidesPasswords() throws Exception {
        var result = mvc.perform(post("/auth/login").with(csrf()).param("username", "admin").param("password", "Admin123!"))
            .andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(get("/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(post("/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        assertTrue(session.isInvalid());
    }
    @Test void changingPasswordEndsSessionAndClearsPendingRecovery() throws Exception {
        bindEmail("student", "student@example.org");
        String code = sendRecoveryCode("student");
        mvc.perform(post("/auth/password-reset-request").with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("username", "student")))).andExpect(status().isNoContent());
        var login = mvc.perform(post("/auth/login").with(csrf()).param("username", "student")
                .param("password", "Student123!")).andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(post("/api/profile/password").session(session).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("currentPassword", "Student123!", "newPassword", "Updated123!"))))
                .andExpect(status().isNoContent());
        assertTrue(session.isInvalid());
        resetWithCode("student", code, "Another123!").andExpect(status().isBadRequest());
        var next = mvc.perform(post("/auth/login").with(csrf()).param("username", "student")
                .param("password", "Updated123!")).andExpect(status().isOk()).andReturn();
        mvc.perform(get("/api/profile/password-reset-status").session((MockHttpSession) next.getRequest().getSession(false)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NONE"));
    }

    @Test void bookingHistoryTracksActorsAndProtectsStudentRecords() throws Exception {
        var booking = service.create("student", requestAt(18));
        service.changeStatus("admin", booking.id(), "approve");
        service.changeStatus("student", booking.id(), "cancel");

        String history = "/api/bookings/" + booking.id() + "/history";
        mvc.perform(get(history).with(user("student").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].actorName").value("学生甲"))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1].actorRole").value("ADMIN"))
                .andExpect(jsonPath("$[1].status").value("APPROVED"))
                .andExpect(jsonPath("$[2].status").value("CANCELLED"));
        mvc.perform(get(history).with(user("student2").roles("STUDENT"))).andExpect(status().isForbidden());

        var legacy = saveBooking("student", tomorrow, 20, 1, Booking.Status.PENDING);
        mvc.perform(get("/api/bookings/" + legacy.id + "/history").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test void profileAvatarCanBeUpdatedWithoutChangingOtherAccounts() throws Exception {
        var image = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
        var png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        var file = new MockMultipartFile("avatar", "avatar.png", "image/png", png.toByteArray());
        String endpoint = "/api/profile/avatar";
        mvc.perform(multipart(endpoint).file(file).with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/auth/me").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasAvatar").value(true));
        mvc.perform(get(endpoint).with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
        mvc.perform(get(endpoint).with(user("student2").roles("STUDENT"))).andExpect(status().isNoContent());
        var invalid = new MockMultipartFile("avatar", "bad.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(multipart(endpoint).file(invalid).with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(endpoint).with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/auth/me").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasAvatar").value(false));
    }

    @Test void statisticsGroupsBookingsAndVenuesByCampusForAdmins() throws Exception {
        saveBooking("student", tomorrow.minusDays(1), 9, 1, Booking.Status.CHECKED_IN);
        saveBooking("student", tomorrow, 10, 1, Booking.Status.PENDING);
        mvc.perform(get("/api/admin/statistics").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daily.length()").value(7))
                .andExpect(jsonPath("$.daily[6].count").value(1))
                .andExpect(jsonPath("$.campuses[0].name").value("中心校区"))
                .andExpect(jsonPath("$.campuses[0].openCount").value(1))
                .andExpect(jsonPath("$.campuses[0].bookingCount").value(1));
        mvc.perform(get("/api/admin/statistics").param("days", "14").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/statistics").with(user("student").roles("STUDENT")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/statistics").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daily.length()").value(7))
                .andExpect(jsonPath("$.campuses[0].name").value("中心校区"));
        mvc.perform(get("/api/statistics")).andExpect(status().isUnauthorized());
    }

    @Test void statisticsBreakdownCoversVirtualStatusesAndServiceModules() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        saveBooking("student", today, 10, 1, Booking.Status.CHECKED_IN);
        saveBooking("student2", today.minusDays(1), 10, 1, Booking.Status.APPROVED);
        saveBooking("student", today.minusDays(1), 12, 1, Booking.Status.PENDING);
        saveBooking("student2", today, 14, 1, Booking.Status.CANCELLED);

        mvc.perform(get("/api/statistics").param("days", "7").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statuses.length()").value(7))
                .andExpect(jsonPath("$.statuses[0].status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.statuses[0].count").value(1))
                .andExpect(jsonPath("$.statuses[1].count").value(0))
                .andExpect(jsonPath("$.statuses[2].count").value(0))
                .andExpect(jsonPath("$.statuses[3].status").value("NO_SHOW"))
                .andExpect(jsonPath("$.statuses[3].count").value(1))
                .andExpect(jsonPath("$.statuses[4].status").value("EXPIRED"))
                .andExpect(jsonPath("$.statuses[4].count").value(1))
                .andExpect(jsonPath("$.statuses[6].status").value("CANCELLED"))
                .andExpect(jsonPath("$.statuses[6].count").value(1))
                .andExpect(jsonPath("$.rates.total").value(4))
                .andExpect(jsonPath("$.rates.approvalRate").value(100.0))
                .andExpect(jsonPath("$.rates.cancelRate").value(25.0))
                .andExpect(jsonPath("$.rates.noShowRate").value(50.0))
                .andExpect(jsonPath("$.rates.checkInRate").value(50.0))
                .andExpect(jsonPath("$.rates.expireRate").value(100.0))
                .andExpect(jsonPath("$.categories[0].name").value("羽毛球"))
                .andExpect(jsonPath("$.categories[0].count").value(4))
                .andExpect(jsonPath("$.venueRanking[0].name").value("测试羽毛球场"))
                .andExpect(jsonPath("$.venueRanking[0].count").value(4))
                .andExpect(jsonPath("$.venueRanking[0].ratio").value(100.0))
                .andExpect(jsonPath("$.repairs.total").value(0))
                .andExpect(jsonPath("$.loans.stock").value(0))
                .andExpect(jsonPath("$.activities.published").value(0))
                .andExpect(jsonPath("$.reviews.total").value(0));
    }

    @Test void monitorIsAdminOnlyAndReportsRuntimeAndTrafficMetrics() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        courts.save(new Court(venue, Court.DEFAULT_NAME));
        saveBooking("student", today, 10, 1, Booking.Status.PENDING);

        mvc.perform(get("/api/admin/monitor").with(user("student").roles("STUDENT")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/monitor")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/monitor").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.system.dbHealthy").value(true))
                .andExpect(jsonPath("$.system.heapMaxMb").isNumber())
                .andExpect(jsonPath("$.system.javaVersion").isString())
                .andExpect(jsonPath("$.system.uptimeSeconds").isNumber())
                .andExpect(jsonPath("$.traffic.hourly.length()").value(24))
                .andExpect(jsonPath("$.traffic.totalRequests").isNumber())
                .andExpect(jsonPath("$.traffic.onlineUsers").isNumber())
                .andExpect(jsonPath("$.today.bookings").value(1))
                .andExpect(jsonPath("$.today.pendingBookings").value(1))
                .andExpect(jsonPath("$.today.openSlots").value(14))
                .andExpect(jsonPath("$.today.occupancyRate").value(0.0))
                .andExpect(jsonPath("$.today.users").value(3));
    }

    @Test void adminCanResetStudentPassword() throws Exception {
        mvc.perform(post("/auth/register").with(csrf()).contentType("application/json").content(
                """
                {"username":"newstudent","displayName":"新同学","password":"NewStudent123!","email":"old@example.org","role":"ADMIN"}
                """)).andExpect(status().isCreated());

        var login = mvc.perform(post("/auth/login").with(csrf())
                .param("username", "newstudent").param("password", "NewStudent123!"))
                .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("STUDENT"));
        mvc.perform(put("/api/profile").session(session).with(csrf()).contentType("application/json")
                .content("""
                        {"displayName":"新昵称","email":"new@example.org"}
                        """)).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("new@example.org"));
        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("新昵称"));

        mvc.perform(get("/api/admin/users").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.username == 'newstudent')].email").value("new@example.org"));
        mvc.perform(post("/auth/password-reset-request").with(csrf()).contentType("application/json")
                .content("{\"username\":\"newstudent\"}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/profile/password-reset-status").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(get("/api/admin/users").with(user("admin").roles("ADMIN")))
                .andExpect(jsonPath("$[?(@.username == 'newstudent')].resetStatus").value("PENDING"));
        Long studentId = users.findByUsername("newstudent").orElseThrow().id;
        Long adminId = users.findByUsername("admin").orElseThrow().id;
        String path = "/api/admin/users/" + studentId + "/reset-password";
        mvc.perform(post(path).with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/users/" + adminId + "/reset-password").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/auth/me").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").with(csrf()).param("username", "newstudent").param("password", "NewStudent123!"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").with(csrf()).param("username", "newstudent").param("password", "123456"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/profile/password-reset-status").with(user("newstudent").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"));
    }

    private void bindEmail(String username, String email) {
        Long userId = users.findByUsername(username).orElseThrow().id;
        jdbc.update("delete from user_profile where user_id = ?", userId);
        jdbc.update("insert into user_profile (user_id, email) values (?, ?)", userId, email);
    }

    /** 演示回显开启时返回验证码，否则返回 null。 */
    private String sendRecoveryCode(String username) throws Exception {
        var response = mvc.perform(post("/auth/recovery/send-code").with(csrf())
                .contentType("application/json").content("{\"username\":\"" + username + "\"}"))
                .andExpect(status().isOk()).andReturn();
        var node = json.readTree(response.getResponse().getContentAsString());
        return node.has("demoCode") ? node.get("demoCode").asText() : null;
    }

    private ResultActions resetWithCode(String username, String code, String newPassword) throws Exception {
        return mvc.perform(post("/auth/recovery/reset").with(csrf()).contentType("application/json")
                .content("{\"username\":\"" + username + "\",\"code\":\"" + code
                        + "\",\"newPassword\":\"" + newPassword + "\"}"));
    }

    @Test void recoveryCodeResetsPasswordAndDoesNotRevealUnknownAccounts() throws Exception {
        // 未绑定邮箱与不存在的账号返回相同文案，且都不回显验证码，避免枚举账号。
        assertNull(sendRecoveryCode("student"));
        mvc.perform(post("/auth/recovery/send-code").with(csrf()).contentType("application/json")
                .content("{\"username\":\"nobody\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demoCode").doesNotExist())
                .andExpect(jsonPath("$.maskedEmail").doesNotExist());

        bindEmail("student", "student@example.org");
        var sent = mvc.perform(post("/auth/recovery/send-code").with(csrf())
                .contentType("application/json").content("{\"username\":\"student\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedEmail").value("s***@example.org"))
                .andReturn();
        String code = json.readTree(sent.getResponse().getContentAsString()).get("demoCode").asText();
        assertNotNull(code);
        assertTrue(code.matches("\\d{6}"));

        String wrong = code.equals("000000") ? "111111" : "000000";
        resetWithCode("student", wrong, "BrandNew123!").andExpect(status().isBadRequest());
        // 错误尝试已计数并提交，验证码本身仍然有效。
        resetWithCode("student", code, "BrandNew123!").andExpect(status().isNoContent());

        mvc.perform(post("/auth/login").with(csrf()).param("username", "student").param("password", "Student123!"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").with(csrf()).param("username", "student").param("password", "BrandNew123!"))
                .andExpect(status().isOk());
        // 验证码一次性，用过后立即失效。
        resetWithCode("student", code, "AnotherOne123!").andExpect(status().isBadRequest());
    }

    @Test void recoveryCodeIsRateLimitedAndDiesAfterRepeatedFailures() throws Exception {
        bindEmail("student2", "student2@example.org");
        String code = sendRecoveryCode("student2");
        assertNotNull(code);
        // 60 秒内不重复生成，避免刷接口。
        assertNull(sendRecoveryCode("student2"));

        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int attempt = 0; attempt < 5; attempt++) {
            resetWithCode("student2", wrong, "BrandNew123!").andExpect(status().isBadRequest());
        }
        // 连续 5 次错误后验证码作废，正确验证码也不再接受。
        resetWithCode("student2", code, "BrandNew123!").andExpect(status().isBadRequest());
        mvc.perform(post("/auth/login").with(csrf()).param("username", "student2").param("password", "Student123!"))
                .andExpect(status().isOk());
    }

    @Test void expiredRecoveryCodeIsRejected() throws Exception {
        bindEmail("student", "student@example.org");
        String code = sendRecoveryCode("student");
        assertNotNull(code);
        jdbc.update("update password_recovery_code set expires_at = '2020-01-01 00:00:00'");
        resetWithCode("student", code, "BrandNew123!").andExpect(status().isBadRequest());
        mvc.perform(post("/auth/login").with(csrf()).param("username", "student").param("password", "Student123!"))
                .andExpect(status().isOk());
    }

    @Test void adminsCanChangeRolesWhileStudentsCannotAndOwnRoleIsProtected() throws Exception {        Long studentId = users.findByUsername("student2").orElseThrow().id;
        Long adminId = users.findByUsername("admin").orElseThrow().id;
        String path = "/api/admin/users/" + studentId + "/role";
        String promote = """
                {"role":"ADMIN"}
                """;
        mvc.perform(put(path).with(user("student").roles("STUDENT")).with(csrf())
                .contentType("application/json").content(promote)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/users/" + adminId + "/role").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("""
                        {"role":"STUDENT"}
                        """)).andExpect(status().isBadRequest());
        mvc.perform(put(path).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(promote)).andExpect(status().isNoContent());
        assertEquals("ADMIN", users.findById(studentId).orElseThrow().role);
    }

    @Test void repairsArePrivateAndAdminsCanCompleteTheWorkOrder() throws Exception {
        String endpoint = "/api/repairs";
        var created = mvc.perform(post(endpoint).with(user("student").roles("STUDENT")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "title", "照明故障", "category", "照明故障", "description", "东侧顶灯不亮"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUBMITTED")).andReturn();
        long ticket = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get(endpoint).with(user("student2").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post(endpoint + "/" + ticket + "/cancel").with(user("student2").roles("STUDENT")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/repairs/" + ticket + "/accept").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROCESSING"));
        mvc.perform(post("/api/admin/repairs/" + ticket + "/resolve").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("""
                        {"result":"已更换灯管"}
                        """)).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("已更换灯管"))
                .andExpect(jsonPath("$.handlerName").value("管理员"))
                .andExpect(jsonPath("$.status").value("RESOLVED"));
        mvc.perform(get(endpoint).with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("RESOLVED"));
        mvc.perform(get("/api/statistics").param("days", "7").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repairs.total").value(1))
                .andExpect(jsonPath("$.repairs.byStatus.RESOLVED").value(1));
    }

    @Test void studentRequestsReturnAndAdminChecksInStockOnce() throws Exception {
        long item = createEquipment("羽毛球拍", 4);
        long id = submitLoan("student", List.of(Map.of("equipmentId", item, "quantity", 2)));
        String path = "/api/equipment-loans/" + id + "/request-return";
        var borrower = user("student").roles("STUDENT");
        var other = user("student2").roles("STUDENT");
        var admin = user("admin").roles("ADMIN");
        assertEquals("LOAN_PENDING", inbox.list("admin", 0, false).items().getFirst().type());
        processLoan(id, "approve", 200);
        mvc.perform(post(path).with(borrower).with(csrf())).andExpect(status().isConflict());
        processLoan(id, "issue", 200);
        mvc.perform(post(path).with(other).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(path).with(admin).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(path).with(borrower).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURN_REQUESTED"));
        mvc.perform(post(path).with(borrower).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post("/api/admin/equipment-loans/" + id + "/return").with(borrower).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/equipment/" + item).with(admin).with(csrf())).andExpect(status().isConflict());
        assertEquals(2, equipment.findById(item).orElseThrow().available);
        mvc.perform(get("/api/notifications").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2))
                .andExpect(jsonPath("$.items[0].type").value("LOAN_RETURN_REQUESTED"))
                .andExpect(jsonPath("$.items[0].loanId").value(id));
        mvc.perform(get("/api/statistics").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.loans.byStatus.RETURN_REQUESTED").value(1));
        processLoan(id, "return", 200);
        processLoan(id, "return", 409);
        assertEquals(4, equipment.findById(item).orElseThrow().available);
        var messages = inbox.list("student", 0, true).items();
        assertEquals(List.of("LOAN_RETURNED", "LOAN_ISSUED", "LOAN_APPROVED"),
                messages.stream().map(NotificationService.NotificationView::type).toList());
        assertTrue(messages.stream().allMatch(n -> n.loanId() == id && n.message().contains("羽毛球拍 × 2")));
        assertEquals(0, inbox.unreadCount("student2"));
    }

    @Test void rejectedAndWithdrawnLoansNotifyTheOtherParty() throws Exception {
        long item = createEquipment("篮球", 1);
        long first = submitLoan("student", List.of(Map.of("equipmentId", item, "quantity", 1)));
        processLoan(first, "reject", 200);
        assertEquals("LOAN_REJECTED", inbox.list("student", 0, true).items().getFirst().type());
        long second = submitLoan("student2", List.of(Map.of("equipmentId", item, "quantity", 1)));
        mvc.perform(post("/api/equipment-loans/" + second + "/cancel").with(user("student2").roles("STUDENT")).with(csrf()))
                .andExpect(status().isOk());
        var latest = inbox.list("admin", 0, true).items().getFirst();
        assertEquals("LOAN_CANCELLED", latest.type());
        assertEquals(second, latest.loanId());
    }

    @Test void equipmentIssueIsAtomicAndReturnRestoresStockOnlyOnce() throws Exception {
        long rackets = createEquipment("球拍", 4);
        long shuttles = createEquipment("羽毛球", 2);
        long first = submitLoan("student", List.of(Map.of("equipmentId", shuttles, "quantity", 2)));
        long second = submitLoan("student2", List.of(Map.of("equipmentId", rackets, "quantity", 2),
                Map.of("equipmentId", shuttles, "quantity", 1)));

        processLoan(first, "approve", 200);
        processLoan(second, "approve", 200);
        processLoan(first, "issue", 200);
        assertEquals(0, equipment.findById(shuttles).orElseThrow().available);
        processLoan(second, "issue", 409);
        assertEquals(4, equipment.findById(rackets).orElseThrow().available);
        processLoan(first, "return", 200);
        processLoan(first, "return", 409);
        processLoan(second, "issue", 200);
        assertEquals(2, equipment.findById(rackets).orElseThrow().available);
        assertEquals(1, equipment.findById(shuttles).orElseThrow().available);
        processLoan(second, "return", 200);
        assertEquals(4, equipment.findById(rackets).orElseThrow().available);
        assertEquals(2, equipment.findById(shuttles).orElseThrow().available);
        mvc.perform(get("/api/equipment-loans").with(user("student2").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("RETURNED"));
        mvc.perform(get("/api/statistics").param("days", "30").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loans.total").value(2))
                .andExpect(jsonPath("$.loans.byStatus.RETURNED").value(2));
    }

    private ResultActions saveActivity(Long id, String deadline, String start, String end) throws Exception {
        var form = new HashMap<String, Object>(Map.of("venueId", venue.id, "name", "跨日活动",
                "description", "活动时间校验", "capacity", 8, "published", true,
                "startsAt", start, "signupDeadline", deadline));
        if (end != null) form.put("endsAt", end);
        var path = "/api/admin/activities";
        return mvc.perform((id == null ? post(path) : put(path + "/" + id))
                .with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(form)));
    }

    @Test void activityTimeValidationCoversCreateUpdateAndOvernight() throws Exception {
        String deadline = "2026-10-27T12:00", start = "2026-10-27T19:00", end = "2026-10-28T00:30";
        saveActivity(null, deadline, start, null).andExpect(status().isBadRequest());
        saveActivity(null, deadline, start, start).andExpect(status().isBadRequest());
        saveActivity(null, deadline, start, deadline).andExpect(status().isBadRequest());
        saveActivity(null, end, start, end).andExpect(status().isBadRequest());
        saveActivity(null, "2026-10-26T08:00", start, end).andExpect(status().isBadRequest());
        saveActivity(null, "2026-10-25T08:00", "2026-10-26T08:00", end).andExpect(status().isBadRequest());
        var result = saveActivity(null, start, start, end).andExpect(status().isCreated())
                .andExpect(jsonPath("$.endsAt").value(end + ":00")).andReturn();
        long id = json.readTree(result.getResponse().getContentAsByteArray()).get("id").asLong();
        saveActivity(id, deadline, start, start).andExpect(status().isBadRequest());
        saveActivity(id, end, start, end).andExpect(status().isBadRequest());
        saveActivity(id, deadline, start, "2026-10-28T01:00").andExpect(status().isOk());
        mvc.perform(get("/api/activities").with(user("student").roles("STUDENT")))
                .andExpect(jsonPath("$[0].endsAt").value("2026-10-28T01:00:00"));
    }

    @Test void activityTransitionsAtDeadlineStartAndEnd() throws Exception {
        var a = new CampusActivity();
        a.venue = venue;
        a.organizer = users.findByUsername("admin").orElseThrow();
        a.capacity = 10;
        a.published = true;
        a.startsAt = tomorrow.atTime(16, 0);
        a.endsAt = a.startsAt.plusHours(2);
        a.signupDeadline = a.startsAt.minusMinutes(30);
        var closed = ActivityController.ActivityView.from(a, 0, null, a.signupDeadline);
        assertEquals("CLOSED", closed.status());
        assertFalse(closed.canEnroll());
        assertEquals("ONGOING", ActivityController.ActivityView.from(a, 0, null, a.startsAt).status());
        var ended = ActivityController.ActivityView.from(a, 0, null, a.endsAt);
        assertEquals("ENDED", ended.status());
        assertFalse(ended.canEnroll());
    }

    @Test void activitySeatsAreLimitedAndCancellationReleasesOne() throws Exception {
        var created = mvc.perform(post("/api/admin/activities").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "name", "交流赛", "description", "学生双打交流赛", "capacity", 1, "published", true,
                        "startsAt", "2026-10-27T16:00:00", "endsAt", "2026-10-27T18:00:00", "signupDeadline", "2026-10-27T12:00:00"))))
                .andExpect(status().isCreated()).andReturn();
        long activity = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        String endpoint = "/api/activities/" + activity + "/enroll";
        mvc.perform(post(endpoint).with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.myEnrollment").value("ENROLLED"));
        mvc.perform(get("/api/activities").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].myEnrollment").value("ENROLLED"))
                .andExpect(jsonPath("$[0].name").value("交流赛"));
        mvc.perform(post(endpoint).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(endpoint).with(user("student2").roles("STUDENT")).with(csrf())).andExpect(status().isConflict());
        mvc.perform(delete(endpoint).with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enrolledCount").value(0));
        mvc.perform(post(endpoint).with(user("student2").roles("STUDENT")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enrolledCount").value(1));
        mvc.perform(get("/api/admin/activities/" + activity + "/enrollments").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    }

    @Test void softDeletedVenueAndCourtRespectBookingsAndCanBeRestored() throws Exception {
        Court defaultCourt = courts.save(new Court(venue, Court.DEFAULT_NAME));
        Court court = courts.save(new Court(venue, "2号场"));
        String vp = "/api/admin/venues/" + venue.id;
        String cp = vp + "/courts/" + court.id;
        mvc.perform(delete(vp + "/courts/" + defaultCourt.id).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        var booking = service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow, 18, 1, 2, "练球", court.id));
        mvc.perform(delete(cp).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        mvc.perform(delete(vp).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        service.changeStatus("student", booking.id(), "cancel");
        mvc.perform(delete(cp).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete(cp).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/venues/" + venue.id + "/courts").with(user("student").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/venues/" + venue.id + "/slots").param("date", tomorrow.toString()).param("courtId", court.id.toString()).with(user("student").roles("STUDENT"))).andExpect(status().isNotFound());
        mvc.perform(post(cp + "/restore").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete(vp).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/venues").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/admin/venues").param("includeDeleted", "true").with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$[0].deleted").value(true));
        mvc.perform(get("/api/bookings").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$[0].status").value("CANCELLED"));
        mvc.perform(get("/api/venues/" + venue.id + "/slots").param("date", tomorrow.toString()).with(user("student").roles("STUDENT"))).andExpect(status().isNotFound());
        mvc.perform(post(vp + "/restore").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/venues").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void softDeletedEquipmentBlocksActiveLoansAndCanBeRestored() throws Exception {
        long id = createEquipment("球拍", 3);
        String path = "/api/admin/equipment/" + id;
        long loan = submitLoan("student", List.of(Map.of("equipmentId", id, "quantity", 1)));
        mvc.perform(delete(path).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        processLoan(loan, "approve", 200); processLoan(loan, "issue", 200);
        mvc.perform(delete(path).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        processLoan(loan, "return", 200);
        mvc.perform(delete(path).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/equipment").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/admin/equipment").param("includeDeleted", "true").with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$[0].deleted").value(true));
        mvc.perform(get("/api/equipment-loans").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$[0].status").value("RETURNED"));
        mvc.perform(post(path + "/restore").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/equipment").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void softDeletedActivityBlocksActiveEnrollmentsAndCanBeRestored() throws Exception {
        var created = mvc.perform(post("/api/admin/activities").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "name", "交流赛", "description", "学生双打交流赛", "capacity", 2, "published", true,
                        "startsAt", "2026-10-27T16:00:00", "endsAt", "2026-10-27T18:00:00", "signupDeadline", "2026-10-27T12:00:00"))))
                .andExpect(status().isCreated()).andReturn();
        long id = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        String path = "/api/admin/activities/" + id, enroll = "/api/activities/" + id + "/enroll";
        mvc.perform(post(enroll).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isOk());
        mvc.perform(delete(path).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        mvc.perform(delete(enroll).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isOk());
        mvc.perform(delete(path).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/activities").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post(enroll).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isConflict());
        mvc.perform(get("/api/admin/activities").param("includeDeleted", "true").with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$[0].deleted").value(true));
        mvc.perform(post(path + "/restore").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/activities").with(user("student").roles("STUDENT"))).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(post(enroll).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isOk());
        var roster = mvc.perform(get(path + "/enrollments").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn();
        long enrollmentId = json.readTree(roster.getResponse().getContentAsString()).get(0).get("id").asLong();
        mvc.perform(delete(path + "/enrollments/" + enrollmentId).with(user("student").roles("STUDENT")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete(path + "/enrollments/" + enrollmentId).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete(path).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
    }

    private long createEquipment(String name, int stock) throws Exception {
        var result = mvc.perform(post("/api/admin/equipment").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "name", name, "description", "体育器材", "stock", stock, "enabled", true))))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long submitLoan(String student, List<Map<String, Number>> items) throws Exception {
        var result = mvc.perform(post("/api/equipment-loans").with(user(student).roles("STUDENT")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("purpose", "训练", "dueDate", tomorrow,
                        "items", items))))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private void processLoan(long id, String action, int expected) throws Exception {
        mvc.perform(post("/api/admin/equipment-loans/" + id + "/" + action).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().is(expected));
    }

    @Test void adminCannotCreatePersonalBooking() throws Exception {
        mvc.perform(post("/api/bookings").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(requestAt(18))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value("管理员账号仅用于管理，请使用学生账号预约"));
        assertEquals(0, bookings.count());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.create("admin", requestAt(18))).getStatusCode().value());
    }
    @Test void dashboardOffersRoleSpecificActionsAndRefreshesCountsAfterReview() throws Exception {
        var created = service.create("student", requestAt(18));
        assertEquals(List.of("cancel"), created.availableActions());
        assertEquals(List.of("approve", "reject", "cancel"), service.list("admin").getFirst().availableActions());
        mvc.perform(get("/api/dashboard").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingBookings").value(1))
                .andExpect(jsonPath("$.recentBookings[0].availableActions[0]").value("approve"));
        mvc.perform(post("/api/bookings/" + created.id() + "/approve").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(get("/api/dashboard").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingBookings").value(0))
                .andExpect(jsonPath("$.recentBookings[0].availableActions.length()").value(1))
                .andExpect(jsonPath("$.recentBookings[0].availableActions[0]").value("cancel"));
    }
    @Test void dashboardAllowsCheckInOnlyInsideWindow() throws Exception {
        Booking b = new Booking(); b.user = users.findByUsername("student").orElseThrow(); b.venue = venue;
        b.date = tomorrow.minusDays(1); b.startHour = 8; b.participants = 2; b.purpose = "晨练";
        b.status = Booking.Status.APPROVED; b.createdAt = tomorrow.minusDays(2).atTime(12, 0);
        b = bookings.save(b);
        mvc.perform(get("/api/dashboard").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recentBookings[0].availableActions[0]").value("check-in"));
        mvc.perform(post("/api/bookings/" + b.id + "/check-in").with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.availableActions").isEmpty());
        mvc.perform(get("/api/dashboard").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recentBookings[0].status").value("CHECKED_IN"));
    }
    @Test void dashboardCountsBookingsByRoleAndLimitsRecentResults() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        saveBooking("student", today, 8, 1, Booking.Status.PENDING);
        saveBooking("student", today, 7, 1, Booking.Status.APPROVED);
        saveBooking("student", today, 7, 2, Booking.Status.APPROVED);
        saveBooking("student", today.minusDays(1), 8, 1, Booking.Status.CHECKED_IN);
        saveBooking("student", today, 9, 1, Booking.Status.CANCELLED);
        Booking latestStudentBooking = saveBooking("student", today, 10, 1, Booking.Status.REJECTED);
        Booking latestBooking = saveBooking("student2", today, 9, 1, Booking.Status.PENDING);

        mvc.perform(get("/api/dashboard").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBookings").value(6))
                .andExpect(jsonPath("$.todayBookings").value(1))
                .andExpect(jsonPath("$.pendingBookings").value(0))
                .andExpect(jsonPath("$.trend[5].count").value(1))
                .andExpect(jsonPath("$.trend[6].count").value(2))
                .andExpect(jsonPath("$.recentBookings.length()").value(5))
                .andExpect(jsonPath("$.recentBookings[0].id").value(latestStudentBooking.id.intValue()));
        mvc.perform(get("/api/dashboard").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBookings").value(7))
                .andExpect(jsonPath("$.todayBookings").value(2))
                .andExpect(jsonPath("$.pendingBookings").value(1))
                .andExpect(jsonPath("$.trend[6].count").value(3))
                .andExpect(jsonPath("$.recentBookings.length()").value(5))
                .andExpect(jsonPath("$.recentBookings[0].id").value(latestBooking.id.intValue()));
    }
    @Test void studentCannotChangeVenuesOrReviewOthers() throws Exception {
        mvc.perform(post("/api/admin/venues").with(user("student").roles("STUDENT")).with(csrf()).contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        var booking = service.create("student", requestAt(18));
        var forbidden = assertThrows(ResponseStatusException.class, () -> service.changeStatus("student2", booking.id(), "cancel"));
        assertEquals(403, forbidden.getStatusCode().value());
        var review = assertThrows(ResponseStatusException.class, () -> service.changeStatus("student", booking.id(), "approve"));
        assertEquals(403, review.getStatusCode().value());
        assertTrue(service.list("student2").isEmpty());
        assertEquals(1, service.list("admin").size());
    }
    @Test void adminCanMaintainCampusAndInvalidCampusCannotOverwriteVenue() throws Exception {
        Map<String, Object> form = new HashMap<>(Map.of("campus", "兴隆山校区", "name", "校区测试场馆", "category", "篮球",
                "location", "风雨操场", "description", "测试用预约单元", "capacity", 20, "openHour", 8,
                "closeHour", 22, "enabled", true, "theme", "court"));
        var created = mvc.perform(post("/api/admin/venues").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(form)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.campus").value("兴隆山校区")).andReturn();
        long id = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        form.put("campus", "无效校区");
        mvc.perform(put("/api/admin/venues/" + id).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(form))).andExpect(status().isBadRequest());
        assertEquals("兴隆山校区", venues.findById(id).orElseThrow().campus);
        form.put("campus", "青岛校区");
        mvc.perform(put("/api/admin/venues/" + id).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(form)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.campus").value("青岛校区"));
        mvc.perform(get("/api/venues").with(user("student").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + id + ")].campus").value("青岛校区"));
    }
    @Test void validatesDateHoursAndCapacity() {
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.create("student", requestAt(23))).getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow.plusDays(15), 18, 1, 2, "训练")));
        assertThrows(ResponseStatusException.class, () -> service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow, 18, 1, 5, "训练")));
        assertThrows(ResponseStatusException.class, () -> service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow.minusDays(2), 18, 1, 2, "训练")));
        assertThrows(ResponseStatusException.class, () -> service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow.minusDays(1), 8, 1, 2, "训练")));
    }
    @Test void cancellationReleasesSlotAndApprovalAllowsOnlyValidTransitions() {
        var first = service.create("student", requestAt(18));
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.create("student2", requestAt(18))).getStatusCode().value());
        assertEquals("CANCELLED", service.changeStatus("student", first.id(), "cancel").status());
        var second = service.create("student2", requestAt(18));
        assertEquals("APPROVED", service.changeStatus("admin", second.id(), "approve").status());
        assertThrows(ResponseStatusException.class, () -> service.changeStatus("admin", second.id(), "reject"));
        assertThrows(ResponseStatusException.class, () -> service.changeStatus("student2", second.id(), "check-in"));
    }
    @Test void rejectionReleasesSlotAndClosedVenueRejectsBookings() {
        var first = service.create("student", requestAt(18));
        assertEquals("REJECTED", service.changeStatus("admin", first.id(), "reject").status());
        assertEquals("PENDING", service.create("student2", requestAt(18)).status());
        venue.enabled = false; venues.save(venue);
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.create("student", requestAt(19))).getStatusCode().value());
        assertTrue(service.slots(venue.id, tomorrow).stream().allMatch(s -> s.status().equals("CLOSED")));
    }
    @Test void checkInWorksDuringWindow() {
        Booking booking = new Booking(); booking.user = users.findByUsername("student").orElseThrow(); booking.venue = venue;
        booking.date = tomorrow.minusDays(1); booking.startHour = 8; booking.participants = 2; booking.purpose = "晨练";
        booking.status = Booking.Status.APPROVED; booking.createdAt = tomorrow.minusDays(2).atTime(12, 0);
        booking = bookings.save(booking);
        assertEquals("CHECKED_IN", service.changeStatus("student", booking.id, "check-in").status());
        Long id = booking.id;
        assertThrows(ResponseStatusException.class, () -> service.changeStatus("student", id, "check-in"));
    }
    @Test void onlyBookingStudentCanCheckInEvenWhenAdminKnowsId() throws Exception {
        Booking b = new Booking(); b.user = users.findByUsername("student").orElseThrow(); b.venue = venue;
        b.date = tomorrow.minusDays(1); b.startHour = 8; b.status = Booking.Status.APPROVED;
        b.participants = 2; b.purpose = "日常锻炼"; b.createdAt = b.date.atStartOfDay();
        b = bookings.save(b);
        assertFalse(service.list("admin").getFirst().availableActions().contains("check-in"));
        for (String actor : List.of("admin", "student2")) {
            mvc.perform(post("/api/bookings/" + b.id + "/check-in")
                    .with(user(actor).roles(actor.equals("admin") ? "ADMIN" : "STUDENT")).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        assertEquals(Booking.Status.APPROVED, bookings.findById(b.id).orElseThrow().status);
        assertEquals("CHECKED_IN", service.changeStatus("student", b.id, "check-in").status());
    }
    @Test void pendingBookingExpiresAtStartAndReleasesRemainingTime() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        Booking expired = saveBooking("student", today, 8, 2, Booking.Status.PENDING);

        mvc.perform(get("/api/bookings").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                .andExpect(jsonPath("$[0].availableActions").isEmpty());
        for (String action : List.of("approve", "reject")) {
            mvc.perform(post("/api/bookings/" + expired.id + "/" + action).with(user("admin").roles("ADMIN")).with(csrf()))
                    .andExpect(status().isConflict());
        }
        var slots = service.slots(venue.id, today);
        assertEquals(new ApiModels.Slot(8, "EXPIRED"), slots.getFirst());
        assertEquals(new ApiModels.Slot(9, "AVAILABLE"), slots.get(1));
        assertEquals("PENDING", service.create("student2",
                new ApiModels.BookingRequest(venue.id, today, 9, 1, 2, "晨练")).status());
        assertEquals(Booking.Status.PENDING, bookings.findById(expired.id).orElseThrow().status);
    }
    @Test void twoHourBookingOccupiesBothHoursAndCancellationReleasesBoth() {
        var two = service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow, 18, 2, 2, "日常锻炼"));
        assertEquals(2, two.durationHours());
        assertEquals(2, service.slots(venue.id, tomorrow).stream().filter(s -> s.status().equals("BUSY")).count());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.create("student2", requestAt(19))).getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.create("student2",
                new ApiModels.BookingRequest(venue.id, tomorrow, 17, 2, 2, "专项训练"))).getStatusCode().value());
        service.create("student2", requestAt(20)); // 相邻但不重叠。
        service.changeStatus("student", two.id(), "cancel");
        assertTrue(service.slots(venue.id, tomorrow).stream().filter(s -> s.hour() == 18 || s.hour() == 19)
                .allMatch(s -> s.status().equals("AVAILABLE")));
    }
    @Test void durationMustBeOneOrTwoAndCannotExtendPastClosing() throws Exception {
        for (int duration : List.of(0, 3)) {
            var r = new ApiModels.BookingRequest(venue.id, tomorrow, 18, duration, 2, "日常锻炼");
            assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.create("student", r)).getStatusCode().value());
            mvc.perform(post("/api/bookings").with(user("student").roles("STUDENT")).with(csrf())
                    .contentType("application/json").content(json.writeValueAsString(r))).andExpect(status().isBadRequest());
        }
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.create("student",
                new ApiModels.BookingRequest(venue.id, tomorrow, 21, 2, 2, "日常锻炼"))).getStatusCode().value());
        assertEquals(2, service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow, 20, 2, 2, "日常锻炼")).durationHours());
    }
    @Test void twoHourCheckInWindowIncludesSecondHourButExcludesEnd() {
        Booking b = new Booking(); b.user = users.findByUsername("student").orElseThrow(); b.venue = venue;
        b.date = tomorrow.minusDays(1); b.startHour = 7; b.durationHours = 2; b.status = Booking.Status.APPROVED;
        b.participants = 2; b.purpose = "日常锻炼"; b.createdAt = b.date.atStartOfDay();
        b = bookings.save(b);
        assertTrue(service.list("student").getFirst().availableActions().contains("check-in"));
        assertEquals("CHECKED_IN", service.changeStatus("student", b.id, "check-in").status());
        b.startHour = 6; b.status = Booking.Status.APPROVED; b = bookings.save(b);
        Long id = b.id;
        var ended = service.list("student").getFirst();
        assertEquals("NO_SHOW", ended.status());
        assertTrue(ended.availableActions().isEmpty());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.changeStatus("student", id, "check-in")).getStatusCode().value());
    }
    @Test void studentCannotBookOverlappingSlotsAcrossCampuses() throws Exception {
        Venue hongjialou = venues.save(new Venue("洪家楼羽毛球场", "羽毛球", "洪家楼校区体育馆", "测试场馆", 4, 8, 22, "court"));
        var first = service.create("student", new ApiModels.BookingRequest(venue.id, tomorrow, 18, 2, 2, "日常锻炼"));
        for (int hour : List.of(18, 19)) {
            var conflicting = new ApiModels.BookingRequest(hongjialou.id, tomorrow, hour, 1, 2, "专项训练");
            mvc.perform(post("/api/bookings").with(user("student").roles("STUDENT")).with(csrf())
                    .contentType("application/json").content(json.writeValueAsString(conflicting)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("你已有预约与所选时段重叠，请选择其他时段"));
        }

        var secondHour = new ApiModels.BookingRequest(hongjialou.id, tomorrow, 19, 1, 2, "专项训练");
        service.changeStatus("admin", first.id(), "approve");
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.create("student", secondHour))
                .getStatusCode().value());
        assertEquals("PENDING", service.create("student2",
                new ApiModels.BookingRequest(hongjialou.id, tomorrow, 18, 1, 2, "日常锻炼")).status());
        assertEquals("PENDING", service.create("student",
                new ApiModels.BookingRequest(hongjialou.id, tomorrow, 20, 1, 2, "日常锻炼")).status());

        service.changeStatus("student", first.id(), "cancel");
        assertEquals("PENDING", service.create("student", secondHour).status());
    }

    @Test void concurrentBookingsByOneStudentAcrossVenuesHaveExactlyOneWinner() throws Exception {
        Venue hongjialou = venues.save(new Venue("洪家楼羽毛球场", "羽毛球", "洪家楼校区体育馆", "测试场馆", 4, 8, 22, "court"));
        var requests = List.of(
                new ApiModels.BookingRequest(venue.id, tomorrow, 18, 2, 2, "日常锻炼"),
                new ApiModels.BookingRequest(hongjialou.id, tomorrow, 19, 1, 2, "专项训练"));
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (var request : requests) results.add(pool.submit(() -> {
                start.await();
                try {
                    service.create("student", request);
                    return 201;
                } catch (ResponseStatusException e) {
                    return e.getStatusCode().value();
                }
            }));
            start.countDown();
            assertEquals(Set.of(201, 409),
                    Set.copyOf(List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS))));
            assertEquals(1, bookings.count());
        }
    }

    @Test void concurrentBookingHasExactlyOneWinner() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (String username : List.of("student", "student2")) results.add(pool.submit(() -> {
                start.await();
                try { service.create(username, new ApiModels.BookingRequest(venue.id, tomorrow, username.equals("student") ? 18 : 19, 2, 2, "专项训练")); return 201; }
                catch (ResponseStatusException e) { return e.getStatusCode().value(); }
            }));
            start.countDown();
            List<Integer> codes = List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
            assertEquals(1, codes.stream().filter(c -> c == 201).count());
            assertEquals(1, codes.stream().filter(c -> c == 409).count());
            assertEquals(1, bookings.count());
        }
    }

    @Test void mixedCaseRegistrationCanLoginWithOriginalCase() throws Exception {
        mvc.perform(post("/auth/register").with(csrf()).contentType("application/json").content(
                """
                {"username":"AliceUser","displayName":"Alice","password":"Alice123!","email":"alice@sdu.edu.cn"}
                """)).andExpect(status().isCreated());
        mvc.perform(post("/auth/login").with(csrf())
                        .param("username", "AliceUser").param("password", "Alice123!"))
                .andExpect(status().isOk());
    }

    @Test void expiredTodayBookingsDoNotBlockDeletionAndMissingVenueRestoreReturns404() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        Court defaultCourt = courts.save(new Court(venue, Court.DEFAULT_NAME));
        Court court = courts.save(new Court(venue, "2号场"));
        Booking expiredPending = new Booking();
        expiredPending.venue = venue; expiredPending.court = court;
        expiredPending.user = users.findByUsername("student").orElseThrow();
        expiredPending.date = today; expiredPending.startHour = 8; expiredPending.participants = 2;
        expiredPending.status = Booking.Status.PENDING; expiredPending.purpose = "过期申请";
        expiredPending.createdAt = today.atTime(7, 0);
        bookings.save(expiredPending);

        Booking noShow = new Booking();
        noShow.venue = venue; noShow.court = defaultCourt;
        noShow.user = users.findByUsername("student2").orElseThrow();
        noShow.date = today; noShow.startHour = 7; noShow.participants = 2;
        noShow.status = Booking.Status.APPROVED; noShow.purpose = "未签到";
        noShow.createdAt = today.atTime(6, 0);
        bookings.save(noShow);

        mvc.perform(post("/api/admin/venues/999999/courts/" + court.id + "/restore")
                .with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(delete("/api/admin/venues/" + venue.id + "/courts/" + court.id)
                .with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/admin/venues/" + venue.id)
                .with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/venues/" + venue.id + "/reviews").with(user("student").roles("STUDENT")))
                .andExpect(status().isNotFound());
    }

    @Test void monitorExcludesNonOverdueLoansAndExpiredOrDisabledSlots() throws Exception {
        LocalDate today = tomorrow.minusDays(1);
        Court court = courts.save(new Court(venue, Court.DEFAULT_NAME));
        Booking expired = new Booking();
        expired.venue = venue; expired.court = court;
        expired.user = users.findByUsername("student").orElseThrow();
        expired.date = today; expired.startHour = 8; expired.participants = 2;
        expired.status = Booking.Status.PENDING; expired.purpose = "过期占位";
        expired.createdAt = today.atTime(7, 0);
        bookings.save(expired);
        occupancy.save(new SlotOccupancy(expired, 8));

        long eqId = createEquipment("网球拍", 3);
        long loanId = submitLoan("student", List.of(Map.of("equipmentId", eqId, "quantity", 1)));
        processLoan(loanId, "approve", 200);
        processLoan(loanId, "issue", 200);

        mvc.perform(get("/api/admin/monitor").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.occupiedSlots").value(0))
                .andExpect(jsonPath("$.today.overdueLoans").value(0));

        court.enabled = false;
        courts.save(court);
        mvc.perform(get("/api/admin/monitor").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.openSlots").value(0));
    }

    @Test void activityStatisticsExcludeDeletedAndUnpublishedEnrollments() throws Exception {
        var pub = mvc.perform(post("/api/admin/activities").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "name", "公开活动", "description", "说明", "capacity", 10, "published", true,
                        "startsAt", "2026-10-27T16:00:00", "endsAt", "2026-10-27T18:00:00", "signupDeadline", "2026-10-27T12:00:00"))))
                .andExpect(status().isCreated()).andReturn();
        long pubId = json.readTree(pub.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(post("/api/activities/" + pubId + "/enroll").with(user("student").roles("STUDENT")).with(csrf()))
                .andExpect(status().isOk());

        // 暂停报名后，活动仍可见，但不能再报名，也不计入发布统计。
        mvc.perform(put("/api/admin/activities/" + pubId).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "name", "公开活动", "description", "说明", "capacity", 10, "published", false,
                        "startsAt", "2026-10-27T16:00:00", "endsAt", "2026-10-27T18:00:00", "signupDeadline", "2026-10-27T12:00:00"))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/activities").with(user("student2").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(pubId))
                .andExpect(jsonPath("$[0].canEnroll").value(false));
        mvc.perform(post("/api/activities/" + pubId + "/enroll").with(user("student2").roles("STUDENT")).with(csrf()))
                .andExpect(status().isConflict());

        var delAct = mvc.perform(post("/api/admin/activities").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("venueId", venue.id,
                        "name", "待删活动", "description", "说明", "capacity", 10, "published", true,
                        "startsAt", "2026-10-27T16:00:00", "endsAt", "2026-10-27T18:00:00", "signupDeadline", "2026-10-27T12:00:00"))))
                .andExpect(status().isCreated()).andReturn();
        long delId = json.readTree(delAct.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(delete("/api/admin/activities/" + delId).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/statistics").param("days", "7").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activities.published").value(0))
                .andExpect(jsonPath("$.activities.total").value(1))
                .andExpect(jsonPath("$.activities.enrollments").value(0));
    }
}
