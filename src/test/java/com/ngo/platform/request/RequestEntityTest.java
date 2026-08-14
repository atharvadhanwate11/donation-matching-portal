package com.ngo.platform.request;

import com.ngo.platform.common.Category;
import com.ngo.platform.common.Location;
import com.ngo.platform.request.entity.Request;
import com.ngo.platform.request.entity.RequestStatus;
import com.ngo.platform.request.entity.RequestUrgency;
import com.ngo.platform.user.entity.User;
import com.ngo.platform.user.entity.UserRole;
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
 * Request data-model tests. Matching/fulfillment are Dev2's later phase — here
 * we verify persistence, relationships, derived remaining quantity, constraints,
 * and optimistic locking.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RequestEntityTest {

    @PersistenceContext
    private EntityManager em;

    private User acceptor() {
        User u = new User();
        u.setEmail("acceptor@example.com");
        u.setName("Acceptor");
        u.setPasswordHash("$2a$10$placeholderHashPlaceholderHashPlaceholderHashPlaceholderHash0000");
        u.setRole(UserRole.ACCEPTOR);
        return u;
    }

    private Request request(User acceptor) {
        Request r = new Request();
        r.setAcceptor(acceptor);
        r.setItemName("Blankets");
        r.setCategory(Category.CLOTHING);
        r.setUrgency(RequestUrgency.CRITICAL);
        r.setQuantity(50);
        Location loc = new Location();
        loc.setAddress("Community Center");
        loc.setCity("Mumbai");
        r.setDeliveryLocation(loc);
        r.setPurpose("Winter relief");
        return r;
    }

    @Test
    void persistsRequestWithRelationshipsAndDefaults() {
        User acceptor = acceptor();
        em.persist(acceptor);
        em.flush();

        Request r = request(acceptor);
        em.persist(r);
        em.flush();

        assertNotNull(r.getId());
        assertEquals(Category.CLOTHING, r.getCategory());
        assertEquals(RequestStatus.OPEN, r.getStatus());
        assertEquals(RequestUrgency.CRITICAL, r.getUrgency());
        assertEquals(0, r.getAllocatedQuantity());
        assertEquals(50, r.getRemainingQuantity());
        assertEquals("Mumbai", r.getDeliveryLocation().getCity());
        assertNotNull(r.getCreatedAt());

        em.clear();
        Request loaded = em.find(Request.class, r.getId());
        assertEquals("acceptor@example.com", loaded.getAcceptor().getEmail());
        assertEquals("Winter relief", loaded.getPurpose());
    }

    @Test
    void derivedRemainingQuantityReflectsCounter() {
        User acceptor = acceptor();
        em.persist(acceptor);
        Request r = request(acceptor);
        r.setAllocatedQuantity(20);
        em.persist(r);
        em.flush();

        assertEquals(30, r.getRemainingQuantity());
    }

    @Test
    void optimisticLockVersionIncrementsOnUpdate() {
        User acceptor = acceptor();
        em.persist(acceptor);
        Request r = request(acceptor);
        em.persist(r);
        em.flush();

        long insertedVersion = r.getVersion();

        r.setQuantity(75);
        em.flush();

        assertEquals(insertedVersion + 1, r.getVersion());

        em.clear();
        Request reloaded = em.find(Request.class, r.getId());
        assertEquals(insertedVersion + 1, reloaded.getVersion());
    }

    @Test
    void rejectsNonPositiveQuantity() {
        User acceptor = acceptor();
        em.persist(acceptor);
        Request r = request(acceptor);
        r.setQuantity(0);
        assertThrows(ConstraintViolationException.class, () -> em.persist(r));
    }
}
