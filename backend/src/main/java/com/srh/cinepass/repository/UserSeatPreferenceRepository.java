package com.srh.cinepass.repository;

import com.srh.cinepass.entity.UserSeatPreference;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserSeatPreferenceRepository extends JpaRepository<UserSeatPreference, Long> {

    Optional<UserSeatPreference> findByUserId(Long userId);

}
