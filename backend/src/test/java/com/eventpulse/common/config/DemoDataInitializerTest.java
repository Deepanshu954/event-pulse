package com.eventpulse.common.config;

import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.event.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DemoDataInitializerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void seedsAdminUserAndSampleEventsWhenDatabaseIsEmpty() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        DemoDataInitializer initializer = new DemoDataInitializer(
                userRepository,
                eventRepository,
                passwordEncoder,
                fixedClock,
                "admin@eventpulse.dev",
                "AdminPass123!",
                "attendee@eventpulse.dev",
                "AttendeePass123!"
        );

        when(userRepository.findByEmailIgnoreCase("admin@eventpulse.dev")).thenReturn(Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("attendee@eventpulse.dev")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("$2a$12$encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", UUID.randomUUID());
            return u;
        });
        when(eventRepository.count()).thenReturn(0L);

        initializer.run(new DefaultApplicationArguments());

        verify(eventRepository).saveAll(anyList());
    }

    @Test
    void skipsEventSeedingWhenEventsAlreadyExist() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        DemoDataInitializer initializer = new DemoDataInitializer(
                userRepository,
                eventRepository,
                passwordEncoder,
                fixedClock,
                "admin@eventpulse.dev",
                "AdminPass123!",
                "attendee@eventpulse.dev",
                "AttendeePass123!"
        );

        User existingAdmin = new User("Admin", "admin@eventpulse.dev", "hash", Role.ADMIN);
        ReflectionTestUtils.setField(existingAdmin, "id", UUID.randomUUID());
        when(userRepository.findByEmailIgnoreCase("admin@eventpulse.dev")).thenReturn(Optional.of(existingAdmin));
        when(userRepository.existsByEmailIgnoreCase("attendee@eventpulse.dev")).thenReturn(true);
        when(eventRepository.count()).thenReturn(5L);

        initializer.run(new DefaultApplicationArguments());

        verify(eventRepository, never()).saveAll(anyList());
    }
}
