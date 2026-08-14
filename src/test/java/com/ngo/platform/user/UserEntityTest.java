package com.ngo.platform.user;

import com.ngo.platform.user.entity.User;
import com.ngo.platform.user.entity.UserRole;
import com.ngo.platform.user.entity.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * User data-model tests against the real Flyway schema on H2 (test profile).
 * Hashing/registration are Phase 5 — these cover persistence only.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserEntityTest {

    @PersistenceContext
    private EntityManager em;

    private User user(String email) {
        User u = new User();
        u.setEmail(email);
        u.setName("Test User");
        u.setPasswordHash("$2a$10$placeholderHashPlaceholderHashPlaceholderHashPlaceholderHash0000");
        u.setRole(UserRole.DONOR);
        return u;
    }

    @Test
    void persistsWithIdentityRoleStatusAndAuditTimestamps() {
        User u = user("donor@example.com");
        em.persist(u);
        em.flush();

        assertNotNull(u.getId());
        assertEquals(UserRole.DONOR, u.getRole());
        assertEquals(UserStatus.ACTIVE, u.getStatus());
        assertNotNull(u.getCreatedAt());
        assertNotNull(u.getUpdatedAt());
        assertNotNull(u.getCreatedBy());
    }

    @Test
    void roleAndStatusRoundTripFromDatabase() {
        User u = user("acceptor@example.com");
        u.setRole(UserRole.ACCEPTOR);
        em.persist(u);
        em.flush();

        em.clear();
        User loaded = em.find(User.class, u.getId());
        assertEquals(UserRole.ACCEPTOR, loaded.getRole());
        assertEquals(UserStatus.ACTIVE, loaded.getStatus());
        assertEquals("acceptor@example.com", loaded.getEmail());
    }

    @Test
    void emailIsUnique() {
        em.persist(user("dup@example.com"));
        em.flush();

        assertThrows(ConstraintViolationException.class, () -> {
            em.persist(user("dup@example.com"));
            em.flush();
        });
    }

    @Test
    void rejectsMissingRequiredFields() {
        User u = user("noname@example.com");
        u.setName(null);
        assertThrows(ConstraintViolationException.class, () -> em.persist(u));
    }
}
