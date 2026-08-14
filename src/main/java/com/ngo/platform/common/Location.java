package com.ngo.platform.common;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Structured pickup/delivery location (Phase 0 §2): address + city, optional
 * lat/lng for future geo features. Embedded in {@code Donation.pickupLocation}
 * and {@code Request.deliveryLocation} (columns overridden per owner).
 *
 * <p>Columns are nullable at the database level because a location is optional
 * for MONETARY donations (Phase 0 §17.10); the non-monetary requirement is
 * enforced at the service layer (Phases 7/8).
 */
@Embeddable
public class Location {

    @Column(length = 255)
    private String address;

    @Column(length = 100)
    private String city;

    private Double latitude;

    private Double longitude;

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }
}
