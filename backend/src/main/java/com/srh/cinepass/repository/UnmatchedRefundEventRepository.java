package com.srh.cinepass.repository;

import com.srh.cinepass.entity.UnmatchedRefundEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UnmatchedRefundEventRepository extends JpaRepository<UnmatchedRefundEvent, Long> {

    Optional<UnmatchedRefundEvent> findByEventId(String eventId);

    List<UnmatchedRefundEvent> findAllByProviderRefundIdAndResolvedFalse(String providerRefundId);
}
