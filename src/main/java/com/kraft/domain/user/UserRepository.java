package com.kraft.domain.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** DB 정렬 규칙에 따라 대소문자를 구분하지 않는다. */
    boolean existsByUsername(String username);

    boolean existsByRole(Role role);
}
