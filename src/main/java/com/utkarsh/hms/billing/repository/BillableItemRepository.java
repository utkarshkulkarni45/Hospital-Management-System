package com.utkarsh.hms.billing.repository;

import com.utkarsh.hms.billing.entity.BillableItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BillableItemRepository extends JpaRepository<BillableItem, Long> {

    Optional<BillableItem> findByCode(String code);

    List<BillableItem> findByActiveTrueOrderByCodeAsc();

    Page<BillableItem> findByCategory(com.utkarsh.hms.billing.entity.BillableCategory category, Pageable pageable);
}
