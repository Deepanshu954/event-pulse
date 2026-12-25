package com.eventpulse.integration;

import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.booking.service.BookingResult;
import com.eventpulse.modules.booking.service.BookingService;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.AddSeatsRequest;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.modules.event.repository.EventRepository;
import com.eventpulse.modules.event.service.EventService;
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
    private EventService eventService;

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

    @Test
    void deduplicatesConcurrentRetriesSharingIdempotencyKey() throws InterruptedException {
        User user = userRepository.save(new User(
                "Retry User",
                "idem-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        Event event = eventRepository.save(new Event(
                "EVT-IDEM-" + UUID.randomUUID().toString().substring(0, 6),
                "Idempotent Live Show",
                "Retry storm test",
                "Club Hall",
                EventCategory.CONCERT,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(8),
                new BigDecimal("60.00"),
                10,
                null
        ));

        int threadCount = 10;
        String idempotencyKey = "checkout-" + UUID.randomUUID();
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);

        List<BookingResult> results = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    results.add(bookingService.bookTicketsIdempotent(
                            event.getId(), user.getId(), new BookTicketsRequest(2), idempotencyKey
                    ));
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errors).isEmpty();
        assertThat(results).hasSize(threadCount);
        long distinctBookingIds = results.stream().map(r -> r.booking().id()).distinct().count();
        assertThat(distinctBookingIds).isEqualTo(1L);
        assertThat(results.stream().filter(r -> !r.replayed()).count()).isEqualTo(1L);
        assertThat(results.stream().filter(BookingResult::replayed).count()).isEqualTo(threadCount - 1);

        Event reloaded = eventRepository.findById(event.getId()).orElseThrow();
        assertThat(reloaded.getSeatsAvailable()).isEqualTo(8);
        assertThat(reloaded.getTotalSeats()).isEqualTo(10);
    }

    @Test
    void preservesInventoryIntegrityAcrossConcurrentAddSeatsMetadataEditsAndCancellation() throws InterruptedException {
        User user = userRepository.save(new User(
                "Edit Flow User",
                "edit-flow-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        OffsetDateTime eventDate = OffsetDateTime.now(ZoneOffset.UTC).plusDays(9);
        Event event = eventRepository.save(new Event(
                "EVT-FLOW-" + UUID.randomUUID().toString().substring(0, 6),
                "Edited Concert",
                "Before edit",
                "Main Hall",
                EventCategory.CONCERT,
                eventDate,
                new BigDecimal("80.00"),
                10,
                null
        ));

        var booking = bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(3));
        assertThat(booking.bookingReference()).matches("BK-\\d{4}-[A-Z0-9]{4,}-[A-Z2-9]{5}");

        // Overwriting seatsAvailable via updateEvent must fail while 3 tickets remain active
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> eventService.updateEvent(
                event.getId(),
                new UpdateEventRequest(
                        event.getEventCode(), "Edited Concert", "Updated", "New Hall",
                        EventCategory.CONCERT, eventDate.plusDays(1), new BigDecimal("90.00"), 10
                )
        )).isInstanceOf(com.eventpulse.common.exception.BusinessConflictException.class);

        // Metadata-only update preserves exact remaining seats (7) and total capacity (10)
        var afterEdit = eventService.updateEvent(
                event.getId(),
                new UpdateEventRequest(
                        event.getEventCode(), "Edited Concert V2", "Updated desc", "Grand Hall",
                        EventCategory.CONCERT, eventDate.plusDays(1), new BigDecimal("90.00"), null
                )
        );
        assertThat(afterEdit.seatsAvailable()).isEqualTo(7);
        assertThat(afterEdit.totalSeats()).isEqualTo(10);

        // Concurrent addSeats (+2 each x 4) and single bookings (1 each x 4) keep exact conservation
        int ops = 8;
        ExecutorService executor = Executors.newFixedThreadPool(ops);
        CountDownLatch ready = new CountDownLatch(ops);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(ops);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < 4; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    eventService.addSeats(event.getId(), new AddSeatsRequest(2));
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    done.countDown();
                }
            });
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(1));
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();
        assertThat(errors).isEmpty();

        // After +8 added seats and 4 new tickets booked (+initial 3 = 7 total confirmed):
        // totalSeats = 18, seatsAvailable = 11
        Event midCheck = eventRepository.findById(event.getId()).orElseThrow();
        assertThat(midCheck.getTotalSeats()).isEqualTo(18);
        assertThat(midCheck.getSeatsAvailable()).isEqualTo(11);

        // Cancelling initial 3-ticket booking returns seats cleanly (11 + 3 = 14 <= 18)
        bookingService.cancelBooking(booking.id(), user.getId());
        Event finalCheck = eventRepository.findById(event.getId()).orElseThrow();
        assertThat(finalCheck.getTotalSeats()).isEqualTo(18);
        assertThat(finalCheck.getSeatsAvailable()).isEqualTo(14);
    }

    @Test
    void generatesDistinctSequenceBackedReferencesUnderHighConcurrency() throws InterruptedException {
        User user = userRepository.save(new User(
                "Scale Buyer",
                "scale-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        Event event = eventRepository.save(new Event(
                "EVT-UNIQ-" + UUID.randomUUID().toString().substring(0, 6),
                "High Throughput Festival",
                "25 concurrent bookings",
                "Arena",
                EventCategory.FESTIVAL,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(14),
                new BigDecimal("120.00"),
                25,
                null
        ));

        int threads = 25;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        List<String> references = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    var booking = bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(1));
                    references.add(booking.bookingReference());
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errors).isEmpty();
        assertThat(references).hasSize(25);
        assertThat(references.stream().distinct().count()).isEqualTo(25L);
        assertThat(eventRepository.findById(event.getId()).orElseThrow().getSeatsAvailable()).isZero();
    }

    @Test
    void keepsTheSeatCountWhenCancellationsAndBookingsHappenAtTheSameTime() throws InterruptedException {
        int pairs = 20;
        int seats = 100;
        User user = userRepository.save(new User(
                "Cancel Race User",
                "cancel-race-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        Event event = eventRepository.save(new Event(
                "EVT-RACE-" + UUID.randomUUID().toString().substring(0, 6),
                "Cancel Race",
                "Bookings and cancellations at once",
                "Main Hall",
                EventCategory.CONCERT,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(9),
                new BigDecimal("10.00"),
                seats,
                null
        ));
        List<UUID> toCancel = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            toCancel.add(bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(1)).id());
        }

        // Every cancellation returns one seat while a new booking takes one.
        ExecutorService executor = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2 * pairs);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        for (UUID bookingId : toCancel) {
            for (Runnable action : List.<Runnable>of(
                    () -> bookingService.cancelBooking(bookingId, user.getId()),
                    () -> bookingService.bookTickets(event.getId(), user.getId(), new BookTicketsRequest(1))
            )) {
                executor.submit(() -> {
                    try {
                        start.await();
                        action.run();
                    } catch (Throwable t) {
                        errors.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
        }
        start.countDown();
        assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errors).isEmpty();
        assertThat(eventRepository.findById(event.getId()).orElseThrow().getSeatsAvailable())
                .isEqualTo(seats - pairs);
    }
}
