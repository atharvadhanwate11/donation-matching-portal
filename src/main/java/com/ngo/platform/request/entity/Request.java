package com.ngo.platform.request.entity;

import com.ngo.platform.common.AuditEntity;
import com.ngo.platform.common.Category;
import com.ngo.platform.common.Location;
import com.ngo.platform.user.entity.User;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * An acceptor's structured resource request (Phase 0 §4). Owned by Dev1.
 *
 * <p>{@code remainingQuantity} is derived ({@code quantity - allocatedQuantity}),
 * never stored — the counter {@code allocatedQuantity} is the single write point
 * owned by Dev2's matching transaction (Phase 0 §9/§14).
 */
@Entity
@Table(name = "requests")
public class Request extends AuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "acceptor_id", nullable = false)
    private User acceptor;

    @Column(name = "item_name", nullable = false, length = 255)
    private String itemName;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 20)
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(name = "urgency", nullable = false, length = 20)
    private RequestUrgency urgency;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    // Single-writer counter: Dev2 increments this inside the matching transaction
    // (Phase 0 §14). Dev1 only ever reads it (derived remainingQuantity).
    @Column(name = "allocated_quantity", nullable = false)
    private Integer allocatedQuantity = 0;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "address", column = @Column(name = "delivery_address", length = 255)),
            @AttributeOverride(name = "city", column = @Column(name = "delivery_city", length = 100)),
            @AttributeOverride(name = "latitude", column = @Column(name = "delivery_latitude")),
            @AttributeOverride(name = "longitude", column = @Column(name = "delivery_longitude"))
    })
    private Location deliveryLocation;

    @Column(name = "purpose", length = 1000)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private RequestStatus status = RequestStatus.OPEN;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public Long getId() {
        return id;
    }

    public User getAcceptor() {
        return acceptor;
    }

    public void setAcceptor(User acceptor) {
        this.acceptor = acceptor;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public RequestUrgency getUrgency() {
        return urgency;
    }

    public void setUrgency(RequestUrgency urgency) {
        this.urgency = urgency;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public Integer getAllocatedQuantity() {
        return allocatedQuantity;
    }

    public void setAllocatedQuantity(Integer allocatedQuantity) {
        this.allocatedQuantity = allocatedQuantity;
    }

    public Location getDeliveryLocation() {
        return deliveryLocation;
    }

    public void setDeliveryLocation(Location deliveryLocation) {
        this.deliveryLocation = deliveryLocation;
    }

    public String getPurpose() {
        return purpose;
    }

    public void setPurpose(String purpose) {
        this.purpose = purpose;
    }

    public RequestStatus getStatus() {
        return status;
    }

    public void setStatus(RequestStatus status) {
        this.status = status;
    }

    public long getVersion() {
        return version;
    }

    /**
     * Derived value (Phase 0 §9): {@code requestedQuantity − allocatedQuantity}.
     * Never stored.
     */
    public int getRemainingQuantity() {
        return quantity - allocatedQuantity;
    }
}
