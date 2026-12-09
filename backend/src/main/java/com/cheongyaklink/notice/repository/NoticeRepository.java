package com.cheongyaklink.notice.repository;

import com.cheongyaklink.notice.domain.Notice;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoticeRepository extends JpaRepository<Notice, Long> {
	Optional<Notice> findBySourceAndExternalNoticeId(String source, String externalNoticeId);

	List<Notice> findBySourceAndExternalNoticeIdIn(String source, Collection<String> externalNoticeIds);

	@Query("""
			select notice from Notice notice
			where notice.source = :source
			  and notice.status = com.cheongyaklink.notice.enums.NoticeStatus.PUBLISHED
			  and (exists (
			    select track.id from SupplyTrack track
			    where track.notice = notice and (
			      (track.opensAt < track.closesAt and track.closesAt >= :cutoff)
			      or (track.opensOn <= track.closesOn and track.closesOn >= :cutoffOn)
			    )
			  ) or (notice.applicationOpensOn <= notice.applicationClosesOn and notice.applicationClosesOn >= :cutoffOn)
			  or (not exists (
			    select track.id from SupplyTrack track
			    where track.notice = notice and track.opensAt < track.closesAt
			  ) and (
			    (notice.applicationOpensAt < notice.applicationClosesAt and notice.applicationClosesAt >= :cutoff)
			    or (notice.publishedOn between :from and :to and notice.applicationClosesOn is null and not exists (
			      select track.id from SupplyTrack track
			      where track.notice = notice and track.opensOn <= track.closesOn
			    ) and (
			      notice.applicationOpensAt is null or notice.applicationClosesAt is null
			      or notice.applicationOpensAt >= notice.applicationClosesAt
			    ))
			  )))
			order by notice.id
			""")
	List<Notice> findSyncCandidates(@Param("source") String source, @Param("cutoff") Instant cutoff,
			@Param("cutoffOn") LocalDate cutoffOn, @Param("from") LocalDate from, @Param("to") LocalDate to);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Notice> findForUpdateBySourceAndExternalNoticeId(String source, String externalNoticeId);

	@Query("""
			select notice from Notice notice
			where (:housingProgram is null or notice.housingProgram = :housingProgram)
			  and (:openOnly = false or (
			    notice.status = com.cheongyaklink.notice.enums.NoticeStatus.PUBLISHED
			    and (exists (
			      select track.id from SupplyTrack track
			      where track.notice = notice and track.opensAt <= :now and track.closesAt > :now
			        and (track.applicationAvailability is null
			          or track.applicationAvailability = com.cheongyaklink.notice.enums.ApplicationAvailability.STANDARD)
			    ) or (
			      notice.applicationOpensAt <= :now and notice.applicationClosesAt > :now
			      and not exists (
			        select track.id from SupplyTrack track
			        where track.notice = notice and (track.opensAt < track.closesAt
			          or track.applicationAvailability = com.cheongyaklink.notice.enums.ApplicationAvailability.CONDITIONAL)
			      )
			    ))
			  ))
			order by notice.publishedOn desc, notice.id desc
			""")
	Page<Notice> findNoticePage(@Param("housingProgram") String housingProgram, @Param("openOnly") boolean openOnly,
			@Param("now") Instant now, Pageable pageable);
}
