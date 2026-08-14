package com.ngo.platform.donation;

import com.ngo.platform.common.Category;
import com.ngo.platform.common.Location;
import com.ngo.platform.donation.entity.Donation;
import com.ngo.platform.donation.entity.DonationCondition;
import com.ngo.platform.donation.entity.DonationStatus;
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
 * Donation data-model tests. Counter writes and matching are Dev2's later
 * phase — here we verify persistence, relationships, derived availability,
 * constraints, and optimistic locking.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DonationEntityTest {

    @PersistenceContext
    private EntityManager em;

    private User donor() {
        User u = new User();
        u.setEmail("donor@example.com");
        u.setName("Donor");
        u.setPasswordHash("$2a$10$placeholderHashPlaceholderHashPlaceholderHashPlaceholderHash0000");
        u.setRole(UserRole.DONOR);
        return u;
    }

    private Donation donation(User donor) {
        Donation d = new Donation();
        d.setDonor(donor);
        d.setCategory(Category.FOOD);
        d.setItemName("Rice bags");
        d.setCondition(DonationCondition.NEW);
        d.setQuantity(100);
        Location loc = new Location();
        loc.setAddress("10 Main Street");
        loc.setCity("Delhi");
        d.setPickupLocation(loc);
        return d;
    }

    @Test
    void persistsDonationWithRelationshipsAndDefaults() {
        User donor = donor();
        em.persist(donor);
        em.flush();

        Donation d = donation(donor);
        em.persist(d);
        em.flush();

        assertNotNull(d.getId());
        assertEquals(Category.FOOD, d.getCategory());
        assertEquals(DonationStatus.AVAILABLE, d.getStatus());
        assertEquals(0, d.getAllocatedQuantity());
        assertEquals(100, d.getAvailableQuantity());
        assertEquals("Delhi", d.getPickupLocation().getCity());
        assertNotNull(d.getCreatedAt());

        em.clear();
        Donation loaded = em.find(Donation.class, d.getId());
        assertEquals("donor@example.com", loaded.getDonor().getEmail());
        assertEquals(DonationCondition.NEW, loaded.getCondition());
    }

    @Test
    void derivedAvailableQuantityReflectsCounter() {
        User donor = donor();
        em.persist(donor);
        Donation d = donation(donor);
        d.setAllocatedQuantity(40);
        em.persist(d);
        em.flush();

        assertEquals(60, d.getAvailableQuantity());
    }

    @Test
    void optimisticLockVersionIncrementsOnUpdate() {
        User donor = donor();
        em.persist(donor);
        Donation d = donation(donor);
        em.persist(d);
        em.flush();

        long insertedVersion = d.getVersion();

        d.setQuantity(150);
        em.flush();

        assertEquals(insertedVersion + 1, d.getVersion());

        em.clear();
        Donation reloaded = em.find(Donation.class, d.getId());
        assertEquals(insertedVersion + 1, reloaded.getVersion());
    }

    @Test
    void rejectsNonPositiveQuantity() {
        User donor = donor();
        em.persist(donor);
        Donation d = donation(donor);
        d.setQuantity(0);
        assertThrows(ConstraintViolationException.class, () -> em.persist(d));
    }

    @Test
    void rejectsPerishableWithoutExpiryDate() {
        User donor = donor();
        em.persist(donor);
        Donation d = donation(donor);
        d.setCondition(DonationCondition.PERISHABLE);
        assertThrows(ConstraintViolationException.class, () -> em.persist(d));
    }
}
