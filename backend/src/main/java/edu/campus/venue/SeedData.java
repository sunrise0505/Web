package edu.campus.venue;

import java.time.*;
import java.util.*;
import jakarta.persistence.EntityManager;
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
    private final EntityManager db;
    public SeedData(UserRepository users, VenueRepository venues, BookingRepository bookings, EquipmentRepository equipment,
                    CampusActivityRepository activities, UserProfileRepository profiles, PasswordEncoder encoder, Clock clock,
                    Environment env, CampusRepository campuses, CourtRepository courts, SlotOccupancyRepository slots,
                    EntityManager db) {
        this.users = users; this.venues = venues; this.bookings = bookings; this.equipment = equipment;
        this.activities = activities; this.profiles = profiles; this.encoder = encoder; this.clock = clock; this.env = env;
        this.campuses = campuses; this.courts = courts; this.slots = slots; this.db = db;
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
            if (!venue.deleted && !court.deleted) seedNumberedCourts(venue);
            bookings.assignLegacyCourt(venue.id, court);
        }
        if (!env.acceptsProfiles(Profiles.of("demo"))) return;
        var catalog = venues.findAll();
        seedCampusServices(catalog);
        seedLostFound(catalog);
        if (existing) return;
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

    private void seedNumberedCourts(Venue venue) {
        int count = switch (venue.category) {
            case "羽毛球" -> 4;
            case "篮球" -> 2;
            default -> 1;
        };
        if (count == 1) return;
        // 暂停和软删除的场地也占用编号，重启时保留管理员的设置。
        Set<String> names = new HashSet<>();
        for (Court court : courts.findByVenueIdOrderById(venue.id)) {
            names.add(Court.numberKey(court.name));
        }
        for (int i = 2; i <= count; i++) {
            if (!names.contains(i + "号场")) {
                courts.save(new Court(venue, i + " 号场"));
            }
        }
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
                activity.endsAt = activity.startsAt.plusHours(2);
                activity.signupDeadline = activity.startsAt.minusDays(1);
                activity.published = true;
                activities.save(activity);
            });
        }
    }

    private void seedLostFound(List<Venue> catalog) {
        var student = users.findByUsername("student").filter(u -> "STUDENT".equals(u.role));
        var other = users.findByUsername("student2").filter(u -> "STUDENT".equals(u.role));
        if (student.isEmpty() || other.isEmpty()) return;

        LocalDateTime now = LocalDateTime.now(clock);
        List<LostSample> samples = List.of(
                new LostSample("中心校区", LostItem.Kind.FOUND, "蓝色运动水杯", "在场馆入口的长椅旁拾到，认领时请描述杯底特征。", 0, false, null),
                new LostSample("兴隆山校区", LostItem.Kind.LOST, "黑色护腕", "训练结束后发现少了一只护腕，可能落在场边休息区。", 1, false, null),
                new LostSample("软件园校区", LostItem.Kind.FOUND, "羽毛球拍套", "整理场地时在球网旁发现空拍套，请说明拉链或内衬特征。", 2, false, "拍套拉链上系着一根橙色短绳。"),
                new LostSample("青岛校区", LostItem.Kind.LOST, "灰色运动外套", "使用场馆后忘了带走，可能放在看台靠通道的位置。", 3, false, null),
                new LostSample("威海校区", LostItem.Kind.FOUND, "白色毛巾", "在休息区拾到，已核验并交还失主。", 4, true, "毛巾边角有一个绿色小标记。"),
                new LostSample("洪家楼校区", LostItem.Kind.LOST, "深蓝色跳绳", "离开场馆时忘了收起，可能落在入口附近的置物架上。", 5, false, null)
        );
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            Venue venue = catalog.stream().filter(v -> !v.deleted && v.campus.equals(sample.campus()))
                    .min(Comparator.comparing(v -> v.id)).orElse(null);
            if (venue == null) continue;
            AppUser publisher = i % 2 == 0 ? student.get() : other.get();
            String title = "演示 · " + sample.title();
            // Use the fixed demo title and publisher so restarting preserves user changes.
            boolean exists = !db.createQuery("""
                    select i.id from LostItem i where i.title = :title and i.publisher.id in :publishers
                    """, Long.class).setParameter("title", title)
                    .setParameter("publishers", List.of(student.get().id, other.get().id)).setMaxResults(1)
                    .getResultList().isEmpty();
            if (exists) continue;
            var item = new LostItem();
            item.venue = venue;
            item.publisher = publisher;
            item.kind = sample.kind();
            item.title = title;
            item.description = sample.description();
            item.state = sample.returned() ? LostItem.State.RETURNED : LostItem.State.OPEN;
            item.createdAt = now.minusDays(sample.daysAgo()).minusHours(1);
            item.occurrenceDate = item.createdAt.toLocalDate();
            db.persist(item);
            if (sample.proof() == null) continue;
            var claim = new LostClaim();
            claim.item = item;
            claim.student = i % 2 == 0 ? other.get() : student.get();
            claim.proof = sample.proof();
            claim.createdAt = item.createdAt.plusMinutes(30);
            claim.state = sample.returned() ? LostClaim.State.ACCEPTED : LostClaim.State.PENDING;
            db.persist(claim);
        }
    }

    private record LostSample(String campus, LostItem.Kind kind, String title, String description,
                              int daysAgo, boolean returned, String proof) {}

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
