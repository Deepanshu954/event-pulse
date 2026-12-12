package com.eventpulse.modules.auth.repository;

import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class UserRepositoryIT {

    @Autowired
    private UserRepository userRepository;

    @Test
    void findsUserCaseInsensitivelyByEmail() {
        User saved = userRepository.saveAndFlush(
                new User("Bob Craft", "Bob.Craft@EventPulse.dev", "$2a$12$hashed", Role.USER)
        );

        assertThat(userRepository.existsByEmailIgnoreCase("bob.craft@eventpulse.dev")).isTrue();
        assertThat(userRepository.findByEmailIgnoreCase("BOB.CRAFT@EVENTPULSE.DEV"))
                .isPresent()
                .get()
                .extracting(User::getId)
                .isEqualTo(saved.getId());
    }
}
