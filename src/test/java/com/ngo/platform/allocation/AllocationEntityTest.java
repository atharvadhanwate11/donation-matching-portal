package com.ngo.platform.allocation;

import com.ngo.platform.allocation.entity.Allocation;
import com.ngo.platform.allocation.entity.AllocationStatus;
import com.ngo.platform.common.Category;
import com.ngo.platform.common.Location;
import com.ngo.platform.donation.entity.Donation;
import com.ngo.platform.donation.entity.DonationCondition;
import com.ngo.platform.match.entity.Match;
import com.ngo.platform.request.entity.Request;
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
 * Allocation data-model tests. Allocation is the first-class join row enabling
 * partial/split matching (one donation → many requests, one request ← many
 * donations). Matching arithmetic and counter writes are Dev2's Phase 9 — these
 * tests cover the data model only.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AllocationEntityTest {

    @PersistenceContext
    private EntityManager em;

    private User user(String email, UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setName("User " + role);
        u.setPasswordHash("$2a$10$placeholderHashPlaceholderHashPlaceholderHashPlaceholderHash0000");
        u.setRole(role);
        return u;
    }

    private Donation donation(User donor) {
        Donation d = new Donation();
        d.setDonor(donor);
        d.setCategory(Category.MEDICAL);
        d.setItemName("First aid kits");
        d.setCondition(DonationCondition.NEW);
        d.setQuantity(100);
        return d;
    }

    private Request request(User acceptor) {
        Request r = new Request();
        r.setAcceptor(acceptor);
        r.setItemName("First aid kits");
        r.setCategory(Category.MEDICAL);
        r.setUrgency(RequestUrgency.CRITICAL);
        r.setQuantity(40);
        Location loc = new Location();
        loc.setAddress("Clinic");
        loc.setCity("Pune");
        r.setDeliveryLocation(loc);
        return r;
    }

    @Test
    void persistsAllocationWithAllRelationships() {
        User admin = user("admin@example.com", UserRole.ADMIN);
        User donor = user("donor@example.com", UserRole.DONOR);
        User acceptor = user("acceptor@example.com", UserRole.ACCEPTOR);
        em.persist(admin);
        em.persist(donor);
        em.persist(acceptor);

        Donation d = donation(donor);
        em.persist(d);
        Request r = request(acceptor);
        em.persist(r);
        em.flush();

        Match m = new Match();
        m.setRequest(r);
        m.setMatchedBy(admin);
        em.persist(m);
        em.flush();

        Allocation a = new Allocation();
        a.setDonation(d);
        a.setRequest(r);
        a.setMatch(m);
        a.setQuantity(40);
        em.persist(a);
        em.flush();

        assertNotNull(a.getId());
        assertEquals(AllocationStatus.PLEDGED, a.getStatus());
        assertEquals(40, a.getQuantity());

        em.clear();
        Allocation loaded = em.find(Allocation.class, a.getId());
        assertEquals(d.getId(), loaded.getDonation().getId());
        assertEquals(r.getId(), loaded.getRequest().getId());
        assertEquals(m.getId(), loaded.getMatch().getId());
    }

    @Test
    void donationCanSplitAcrossMultipleRequests() {
        User admin = user("admin@example.com", UserRole.ADMIN);
        User donor = user("donor@example.com", UserRole.DONOR);
        User acc1 = user("acc1@example.com", UserRole.ACCEPTOR);
        User acc2 = user("acc2@example.com", UserRole.ACCEPTOR);
        em.persist(admin);
        em.persist(donor);
        em.persist(acc1);
        em.persist(acc2);

        Donation d = donation(donor);
        em.persist(d);
        Request r1 = request(acc1);
        r1.setQuantity(40);
        em.persist(r1);
        Request r2 = request(acc2);
        r2.setQuantity(60);
        em.persist(r2);
        em.flush();

        Match m = new Match();
        m.setRequest(r1);
        m.setMatchedBy(admin);
        em.persist(m);
        em.flush();

        Allocation a1 = new Allocation();
        a1.setDonation(d);
        a1.setRequest(r1);
        a1.setMatch(m);
        a1.setQuantity(40);
        em.persist(a1);

        Allocation a2 = new Allocation();
        a2.setDonation(d);
        a2.setRequest(r2);
        a2.setMatch(m);
        a2.setQuantity(60);
        em.persist(a2);
        em.flush();

        em.clear();
        assertEquals(2L, em.createQuery(
                "select count(a) from Allocation a where a.donation.id = :donationId", Long.class)
                .setParameter("donationId", d.getId())
                .getSingleResult());
        Long totalAllocated = em.createQuery(
                "select coalesce(sum(a.quantity), 0) from Allocation a where a.donation.id = :donationId", Long.class)
                .setParameter("donationId", d.getId())
                .getSingleResult();
        assertEquals(100L, totalAllocated);
    }

    @Test
    void optimisticLockVersionIncrementsOnStatusUpdate() {
        User admin = user("admin@example.com", UserRole.ADMIN);
        User donor = user("donor@example.com", UserRole.DONOR);
        User acceptor = user("acceptor@example.com", UserRole.ACCEPTOR);
        em.persist(admin);
        em.persist(donor);
        em.persist(acceptor);
        Donation d = donation(donor);
        em.persist(d);
        Request r = request(acceptor);
        em.persist(r);
        em.flush();
        Match m = new Match();
        m.setRequest(r);
        m.setMatchedBy(admin);
        em.persist(m);
        em.flush();

        Allocation a = new Allocation();
        a.setDonation(d);
        a.setRequest(r);
        a.setMatch(m);
        a.setQuantity(10);
        em.persist(a);
        em.flush();

        long insertedVersion = a.getVersion();

        a.setStatus(AllocationStatus.MATCHED);
        em.flush();

        assertEquals(insertedVersion + 1, a.getVersion());

        em.clear();
        Allocation reloaded = em.find(Allocation.class, a.getId());
        assertEquals(insertedVersion + 1, reloaded.getVersion());
    }

    @Test
    void rejectsNonPositiveQuantity() {
        User admin = user("admin@example.com", UserRole.ADMIN);
        User donor = user("donor@example.com", UserRole.DONOR);
        User acceptor = user("acceptor@example.com", UserRole.ACCEPTOR);
        em.persist(admin);
        em.persist(donor);
        em.persist(acceptor);
        Donation d = donation(donor);
        em.persist(d);
        Request r = request(acceptor);
        em.persist(r);
        em.flush();
        Match m = new Match();
        m.setRequest(r);
        m.setMatchedBy(admin);
        em.persist(m);
        em.flush();

        Allocation a = new Allocation();
        a.setDonation(d);
        a.setRequest(r);
        a.setMatch(m);
        a.setQuantity(0);
        assertThrows(ConstraintViolationException.class, () -> em.persist(a));
    }
}
