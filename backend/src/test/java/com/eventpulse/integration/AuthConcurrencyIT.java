package com.eventpulse.integration;

import com.eventpulse.modules.auth.dto.RegisterRequest;
import com.eventpulse.modules.auth.service.AuthResult;
import com.eventpulse.modules.auth.service.AuthService;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AuthConcurrencyIT {

    @Autowired
    private AuthService authService;

    @Test
    void allowsOnlySingleTransactionToRotateRefreshTokenUnderConcurrentRace() throws InterruptedException {
        String email = "race-" + UUID.randomUUID() + "@eventpulse.dev";
        AuthResult registered = authService.register(new RegisterRequest("Race Tester", email, "Password123!"));
        String sharedRefreshToken = registered.rawRefreshToken();

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        AtomicInteger successes = new AtomicInteger();
        AtomicInteger rejections = new AtomicInteger();
        List<AuthResult> rotatedResults = new CopyOnWriteArrayList<>();
        List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    AuthResult result = authService.refresh(sharedRefreshToken);
                    rotatedResults.add(result);
                    successes.incrementAndGet();
                } catch (BadCredentialsException ex) {
                    rejections.incrementAndGet();
                } catch (Throwable t) {
                    unexpectedErrors.add(t);
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successes.get()).isEqualTo(1);
        assertThat(rejections.get()).isEqualTo(threads - 1);
        assertThat(rotatedResults).hasSize(1);

        // Because the colliding callers triggered reuse detection after the winner rotated,
        // even the newly issued refresh token is now revoked for security.
        String winnerRotatedToken = rotatedResults.getFirst().rawRefreshToken();
        assertThatThrownBy(() -> authService.refresh(winnerRotatedToken))
                .isInstanceOf(BadCredentialsException.class);
    }
}
