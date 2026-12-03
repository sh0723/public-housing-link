package com.cheongyaklink.notice.repository;

import com.cheongyaklink.notice.domain.SupplyTrack;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplyTrackRepository extends JpaRepository<SupplyTrack, Long> {

	List<SupplyTrack> findByNotice_IdInOrderByIdAsc(Collection<Long> noticeIds);
}
