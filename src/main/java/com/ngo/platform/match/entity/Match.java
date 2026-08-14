package com.ngo.platform.match.entity;

import com.ngo.platform.common.AuditEntity;
import com.ngo.platform.request.entity.Request;
import com.ngo.platform.user.entity.User;
import jakarta.persistence.Column;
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

/**
 * Match header: a single admin matching decision that groups one or more
 * {@code Allocation} rows (Phase 0 §2). Kept minimal — functional truth lives
 * in {@code Allocation}. Owned by Dev2.
 *
 * <p>No {@code OneToMany} to allocations here: the 1:N is established by the
 * {@code allocations.match_id} FK, and Dev2's detail endpoint will query
 * allocations by match id directly (avoids an unnecessary object graph).
 */
@Entity
@Table(name = "matches")
public class Match extends AuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false)
    private Request request;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "matched_by_id", nullable = false)
    private User matchedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MatchStatus status = MatchStatus.ACTIVE;

    public Long getId() {
        return id;
    }

    public Request getRequest() {
        return request;
    }

    public void setRequest(Request request) {
        this.request = request;
    }

    public User getMatchedBy() {
        return matchedBy;
    }

    public void setMatchedBy(User matchedBy) {
        this.matchedBy = matchedBy;
    }

    public MatchStatus getStatus() {
        return status;
    }

    public void setStatus(MatchStatus status) {
        this.status = status;
    }
}
