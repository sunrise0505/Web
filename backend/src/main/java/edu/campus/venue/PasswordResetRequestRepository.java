package edu.campus.venue;

import org.springframework.data.jpa.repository.JpaRepository;

interface PasswordResetRequestRepository extends JpaRepository<PasswordResetRequest, Long> {
    long countByStatus(String status);
}
