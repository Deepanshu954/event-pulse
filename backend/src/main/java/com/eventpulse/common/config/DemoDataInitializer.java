package com.eventpulse.common.config;

import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.repository.EventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class DemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String adminEmail;
    private final String adminPassword;
    private final String userEmail;
    private final String userPassword;

    public DemoDataInitializer(
            UserRepository userRepository,
            EventRepository eventRepository,
            PasswordEncoder passwordEncoder,
            Clock clock,
            @Value("${app.seed.admin-email:admin@eventpulse.dev}") String adminEmail,
            @Value("${app.seed.admin-password:AdminPass123!}") String adminPassword,
            @Value("${app.seed.user-email:attendee@eventpulse.dev}") String userEmail,
            @Value("${app.seed.user-password:AttendeePass123!}") String userPassword
    ) {
        this.userRepository = userRepository;
        this.eventRepository = eventRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.userEmail = userEmail;
        this.userPassword = userPassword;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        User admin = userRepository.findByEmailIgnoreCase(adminEmail)
                .orElseGet(() -> userRepository.save(
                        new User("EventPulse Admin", adminEmail, passwordEncoder.encode(adminPassword), Role.ADMIN)
                ));

        if (!userRepository.existsByEmailIgnoreCase(userEmail)) {
            userRepository.save(
                    new User("Alex Rivera", userEmail, passwordEncoder.encode(userPassword), Role.USER)
            );
        }

        if (eventRepository.count() > 0) {
            return;
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withMinute(0).withSecond(0).withNano(0);
        List<Event> seedEvents = List.of(
                new Event(
                        "EVT-CON-201",
                        "Aurora Philharmonia: Winter Nocturne",
                        "Full 65-piece orchestra performing contemporary symphonic works under candlelight.",
                        "Symphony Grand Hall, Bengaluru",
                        EventCategory.CONCERT,
                        now.plusDays(6).withHour(19),
                        new BigDecimal("85.00"),
                        140,
                        admin.getId()
                ),
                new Event(
                        "EVT-TECH-302",
                        "CraftConf India: Clean Architecture & XP",
                        "Two days of live TDD katas, evolutionary design workshops, and engineering leadership panels.",
                        "Conrad Convention Center, Pune",
                        EventCategory.CONFERENCE,
                        now.plusDays(11).withHour(9),
                        new BigDecimal("149.00"),
                        220,
                        admin.getId()
                ),
                new Event(
                        "EVT-SPR-405",
                        "Premier Cricket T20 Night Clash",
                        "Floodlit stadium clash with fan zone access and live pre-match commentary.",
                        "Narendra Modi Stadium, Ahmedabad",
                        EventCategory.SPORTS,
                        now.plusDays(15).withHour(19),
                        new BigDecimal("65.00"),
                        18,
                        admin.getId()
                ),
                new Event(
                        "EVT-THT-508",
                        "The Glass Menagerie — Repertory Revival",
                        "Intimate black-box theatre staging directed by Mira Deshmukh.",
                        "Prithvi Theatre, Mumbai",
                        EventCategory.THEATRE,
                        now.plusDays(18).withHour(20),
                        new BigDecimal("42.00"),
                        4,
                        admin.getId()
                ),
                new Event(
                        "EVT-WRK-610",
                        "Spring Boot & PostgreSQL Concurrency Lab",
                        "Hands-on masterclass covering row locks, Flyway migrations, and Testcontainers.",
                        "91Springboard Hub, Hyderabad",
                        EventCategory.WORKSHOP,
                        now.plusDays(22).withHour(10),
                        new BigDecimal("55.00"),
                        45,
                        admin.getId()
                ),
                new Event(
                        "EVT-FST-712",
                        "Sunburn Indie Acoustic Sunset",
                        "Outdoor amphitheatre showcasing six independent folk and acoustic ensembles.",
                        "Hillsborough Amphitheatre, Goa",
                        EventCategory.FESTIVAL,
                        now.plusDays(28).withHour(17),
                        new BigDecimal("95.00"),
                        0,
                        admin.getId()
                )
        );

        eventRepository.saveAll(seedEvents);
        log.info("Seeded {} demo events and initial demo accounts (app.seed.enabled=true)", seedEvents.size());
    }
}
