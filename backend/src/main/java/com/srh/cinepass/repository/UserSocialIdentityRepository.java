package com.srh.cinepass.repository;

import com.srh.cinepass.entity.UserSocialIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserSocialIdentityRepository extends JpaRepository<UserSocialIdentity, Long> {
    Optional<UserSocialIdentity> findByProviderAndProviderSubject(String provider, String providerSubject);
    Optional<UserSocialIdentity> findByUserIdAndProvider(Long userId, String provider);
    boolean existsByProviderAndProviderSubject(String provider, String providerSubject);
}
