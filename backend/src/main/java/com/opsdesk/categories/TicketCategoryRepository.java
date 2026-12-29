package com.opsdesk.categories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketCategoryRepository extends JpaRepository<TicketCategory, UUID> {

    boolean existsByNameIgnoreCase(String name);

    Optional<TicketCategory> findByNameIgnoreCase(String name);

    List<TicketCategory> findAllByActiveTrueOrderBySortOrderAscNameAsc();

    List<TicketCategory> findAllByOrderBySortOrderAscNameAsc();
}
