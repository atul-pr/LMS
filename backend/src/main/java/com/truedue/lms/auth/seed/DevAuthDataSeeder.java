package com.truedue.lms.auth.seed;

import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DevAuthDataSeeder implements ApplicationRunner {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Value("${truedue.dev.seed-password:}")
    private String seedPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (seedPassword == null || seedPassword.isBlank()) {
            log.warn("DEV_SEED_PASSWORD is not set; skipping dev demo user seeding.");
            return;
        }

        List<SeedUser> demoUsers = List.of(
                new SeedUser("customer@truedue.test", "Aarav Sharma (Demo Customer)", RoleName.CUSTOMER),
                new SeedUser("officer@truedue.test", "Priya Nair (Demo Loan Officer)", RoleName.LOAN_OFFICER),
                new SeedUser("approver@truedue.test", "Rohan Verma (Demo Approver)", RoleName.APPROVER),
                new SeedUser("admin@truedue.test", "Meera Iyer (Demo Admin)", RoleName.ADMIN)
        );

        Instant now = Instant.now(clock);
        for (SeedUser seed : demoUsers) {
            if (userRepository.existsByEmailIgnoreCase(seed.email())) {
                continue;
            }
            Role role = roleRepository.findByName(seed.role())
                    .orElseGet(() -> roleRepository.save(new Role(seed.role(), seed.role().name() + " role", now)));
            User user = new User(
                    seed.email(),
                    passwordEncoder.encode(seedPassword),
                    seed.fullName(),
                    Set.of(role),
                    now
            );
            userRepository.save(user);
            log.info("Seeded dev user {} with role {}", seed.email(), seed.role());
        }
    }

    private record SeedUser(String email, String fullName, RoleName role) {
    }
}
