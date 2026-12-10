package edu.campus.venue;

import java.time.*;
import java.util.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "app.seed-enabled", havingValue = "true")
public class SeedData implements CommandLineRunner {
    private final UserRepository users; private final VenueRepository venues; private final BookingRepository bookings;
    private final EquipmentRepository equipment;
    private final CampusActivityRepository activities;
    private final UserProfileRepository profiles;
    private final PasswordEncoder encoder; private final Clock clock; private final Environment env;
    private final CampusRepository campuses; private final CourtRepository courts;
    private final SlotOccupancyRepository slots;
    public SeedData(UserRepository users, VenueRepository venues, BookingRepository bookings, EquipmentRepository equipment,
                    CampusActivityRepository activities, UserProfileRepository profiles, PasswordEncoder encoder, Clock clock,
                    Environment env, CampusRepository campuses, CourtRepository courts, SlotOccupancyRepository slots) {
        this.users = users; this.venues = venues; this.bookings = bookings; this.equipment = equipment;
        this.activities = activities; this.profiles = profiles; this.encoder = encoder; this.clock = clock; this.env = env;
        this.campuses = campuses; this.courts = courts; this.slots = slots;
    }
    @Override @Transactional public void run(String... args) {
        if (users.count() == 0) {
            users.save(new AppUser("admin", encoder.encode(env.getProperty("ADMIN_PASSWORD", "Admin123!")), "场馆管理员", "ADMIN"));
            users.save(new AppUser("student", encoder.encode(env.getProperty("STUDENT_PASSWORD", "Student123!")), "林同学", "STUDENT"));
            users.save(new AppUser("student2", encoder.encode(env.getProperty("STUDENT_PASSWORD", "Student123!")), "陈同学", "STUDENT"));
        }
        seedDemoEmails();
        boolean existing = venues.count() > 0;
        var current = venues.findAll();
        var missing = VenueCatalog.items().stream().filter(v -> current.stream()
                .noneMatch(old -> old.campus.equals(v.campus) && old.name.equals(v.name))).toList();
        List<Venue> items = venues.saveAll(missing);
        Map<String, Campus> campusByName = new HashMap<>();
        campuses.findAll().forEach(campus -> campusByName.put(campus.name, campus));
        Map<Long, Court> defaultCourts = new HashMap<>();
        for (Venue venue : venues.findAll()) {
            venue.campusRecord = campusByName.computeIfAbsent(venue.campus, name -> campuses.save(new Campus(name)));
            Court court = courts.findByVenueIdAndName(venue.id, Court.DEFAULT_NAME)
                    .orElseGet(() -> courts.save(new Court(venue, Court.DEFAULT_NAME)));
            defaultCourts.put(venue.id, court);
            bookings.assignLegacyCourt(venue.id, court);
        }
        if (!env.acceptsProfiles(Profiles.of("demo"))) return;
        seedCampusServices(venues.findAll());
        if (existing) return;
        courts.save(new Court(items.getFirst(), "2 号场"));
        AppUser student = users.findByUsername("student").orElseThrow();
        AppUser other = users.findByUsername("student2").orElseThrow();
        LocalDate today = LocalDate.now(clock);
        for (int day = 6; day >= 1; day--) {
            for (int n = 0; n < (day % 3) + 1; n++) {
                seed(items.get(n), defaultCourts, n % 2 == 0 ? student : other, today.minusDays(day), 16 + n, Booking.Status.CHECKED_IN, "日常运动训练");
            }
        }
        seed(items.get(0), defaultCourts, student, today.plusDays(1), 18, Booking.Status.APPROVED, "羽毛球双打练习");
        seed(items.get(1), defaultCourts, other, today.plusDays(1), 19, Booking.Status.PENDING, "班级篮球友谊赛");
        seed(items.get(3), defaultCourts, student, today.plusDays(2), 16, Booking.Status.PENDING, "小组力量训练");
    }
    /**
     * 给演示学生账号补齐邮箱。缺少邮箱时「忘记密码 → 获取验证码」会直接返回空，
     * 验收时无法演示要求中的验证码重置流程。
     * 只在邮箱为空时写入，不覆盖学生自己在个人资料里填写的地址。
     */
    private void seedDemoEmails() {
        Map<String, String> demoEmails = Map.of(
                "student", "lin@sdu.edu.cn",
                "student2", "chen@sdu.edu.cn");
        demoEmails.forEach((username, email) -> users.findByUsername(username).ifPresent(user -> {
            UserProfile profile = profiles.findById(user.id).orElseGet(() -> new UserProfile(user));
            if (profile.email == null || profile.email.isBlank()) {
                profile.email = email;
                profiles.save(profile);
            }
        }));
    }

    private void seedCampusServices(List<Venue> catalog) {
        var court = catalog.stream()
                .filter(venue -> venue.campus.equals("中心校区") && venue.category.equals("羽毛球"))
                .findFirst();
        if (court.isEmpty()) return;
        Venue venue = court.get();
        if (equipment.count() == 0) {
            equipment.saveAll(List.of(
                    demoEquipment(venue, "羽毛球拍", "双打和日常训练可借用，场馆前台领用。", 12),
                    demoEquipment(venue, "训练用羽毛球", "按筒借用，领用时与球拍可合并申请。", 8)));
        }
        if (activities.count() == 0) {
            users.findByUsername("admin").ifPresent(organizer -> {
                CampusActivity activity = new CampusActivity();
                activity.venue = venue;
                activity.organizer = organizer;
                activity.name = "校园羽毛球交流赛";
                activity.description = "面向在校学生的双打交流活动，请提前十分钟到场集合。";
                activity.capacity = 24;
                activity.startsAt = LocalDate.now(clock).plusDays(3).atTime(15, 0);
                activity.signupDeadline = activity.startsAt.minusDays(1);
                activity.published = true;
                activities.save(activity);
            });
        }
    }

    private static Equipment demoEquipment(Venue venue, String name, String description, int stock) {
        Equipment item = new Equipment();
        item.venue = venue;
        item.name = name;
        item.description = description;
        item.stock = item.available = stock;
        item.enabled = true;
        return item;
    }

    private void seed(Venue v, Map<Long, Court> defaultCourts, AppUser u, LocalDate day, int hour, Booking.Status status, String purpose) {
        Booking b = new Booking(); b.venue = v; b.court = defaultCourts.get(v.id); b.user = u; b.date = day; b.startHour = hour; b.participants = Math.min(4, v.capacity);
        b.status = status; b.purpose = purpose;
        LocalDateTime planned = day.minusDays(1).atTime(12, 0), now = LocalDateTime.now(clock);
        b.createdAt = planned.isBefore(now) ? planned : now.minusHours(1);
        if (status == Booking.Status.CHECKED_IN) b.checkedInAt = day.atTime(hour, 0);
        bookings.save(b);
        if (status == Booking.Status.PENDING || status == Booking.Status.APPROVED) {
            for (int h = b.startHour; h < b.startHour + b.durationHours; h++) {
                slots.save(new SlotOccupancy(b, h));
            }
        }
    }
}
