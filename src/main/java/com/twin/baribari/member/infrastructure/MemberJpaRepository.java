package com.twin.baribari.member.infrastructure;

import com.twin.baribari.member.infrastructure.entity.MemberJpaEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MemberJpaRepository extends JpaRepository<MemberJpaEntity, Long> {

    @Query("SELECT m.id FROM MemberJpaEntity m WHERE m.socialId = :socialId")
    Optional<Long> findIdBySocialId(String socialId);
}
