package edu.campus.venue;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PasswordRecoveryCodeRepository extends JpaRepository<PasswordRecoveryCode, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PasswordRecoveryCode c where c.userId = :userId")
    Optional<PasswordRecoveryCode> lockByUserId(@Param("userId") Long userId);
}
