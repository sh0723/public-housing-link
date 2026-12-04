package com.cheongyaklink.notice.repository;

import com.cheongyaklink.notice.domain.Notice;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Notice> findForUpdateBySourceAndExternalNoticeId(String source, String externalNoticeId);

	@Query("""
			select notice from Notice notice
			where (:housingProgram is null or notice.housingProgram = :housingProgram)
			  and (:openOnly = false or (
			    notice.status = com.cheongyaklink.notice.enums.NoticeStatus.PUBLISHED
			    and exists (
			      select track.id from SupplyTrack track
			      where track.notice = notice and track.opensAt <= :now and track.closesAt > :now
			    )
			  ))
			order by notice.publishedOn desc, notice.id desc
			""")
	Page<Notice> findNoticePage(@Param("housingProgram") String housingProgram, @Param("openOnly") boolean openOnly,
			@Param("now") Instant now, Pageable pageable);
}
