package com.eventpulse.integration;

import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.booking.service.BookingService;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.repository.EventRepository;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class EventBookingConcurrencyIT {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void preventsOversellingWhenTwelveThreadsBookThreeAvailableSeatsSimultaneously() throws InterruptedException {
        User user = userRepository.save(new User(
                "Concurrent User",
                "concurrent-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        Event event = eventRepository.save(new Event(
                "EVT-RACE-" + UUID.randomUUID().toString().substring(0, 6),
                "Sold-Out Stress Concert",
                "Concurrency test",
                "Main Arena",
                EventCategory.CONCERT,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(7),
                new BigDecimal("100.00"),
                3,
                null
        ));

        int threadCount = 12;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<Throwable> unexpectedErrors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(1));
                    successes.incrementAndGet();
                } catch (com.eventpulse.common.exception.BusinessConflictException ex) {
                    conflicts.incrementAndGet();
                } catch (Throwable t) {
                    unexpectedErrors.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();
        assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successes.get()).isEqualTo(3);
        assertThat(conflicts.get()).isEqualTo(9);

        Event reloaded = eventRepository.findById(event.getId()).orElseThrow();
        assertThat(reloaded.getSeatsAvailable()).isZero();
    }

    @Test
    void preventsDoubleSeatReturnWhenTenThreadsCancelSameBookingSimultaneously() throws InterruptedException {
        User user = userRepository.save(new User(
                "Cancel Stress User",
                "cancel-race-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        Event event = eventRepository.save(new Event(
                "EVT-CNCR-" + UUID.randomUUID().toString().substring(0, 6),
                "Cancel Race Summit",
                "Cancel race test",
                "Expo Hall",
                EventCategory.CONFERENCE,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(5),
                new BigDecimal("75.00"),
                10,
                null
        ));

        var booking = bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(4));
        assertThat(eventRepository.findById(event.getId()).orElseThrow().getSeatsAvailable()).isEqualTo(6);

        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<Throwable> unexpectedErrors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    bookingService.cancelBooking(booking.id(), user.getId());
                    successes.incrementAndGet();
                } catch (com.eventpulse.common.exception.BusinessConflictException ex) {
                    conflicts.incrementAndGet();
                } catch (Throwable t) {
                    unexpectedErrors.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();
        assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(9);

        Event reloadedEvent = eventRepository.findById(event.getId()).orElseThrow();
        assertThat(reloadedEvent.getSeatsAvailable()).isEqualTo(10);
        assertThat(bookingRepository.findById(booking.id()).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.CANCELLED);
    }
}
