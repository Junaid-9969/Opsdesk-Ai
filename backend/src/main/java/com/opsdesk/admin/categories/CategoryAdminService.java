package com.opsdesk.admin.categories;

import com.opsdesk.admin.categories.dto.CategoryDto;
import com.opsdesk.admin.categories.dto.CategoryUpsertRequest;
import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.categories.TicketCategory;
import com.opsdesk.categories.TicketCategoryRepository;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.util.Texts;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.teams.Team;
import com.opsdesk.teams.TeamRepository;
import com.opsdesk.tickets.domain.TicketType;
import java.time.Clock;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Ticket categories: what people can raise tickets about, and which team receives them by default. */
@Service
public class CategoryAdminService {

    private final TicketCategoryRepository categories;
    private final TeamRepository teams;
    private final RefLookup refs;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    public CategoryAdminService(TicketCategoryRepository categories, TeamRepository teams, RefLookup refs,
                                AuditService audit, JdbcClient jdbc, Clock clock) {
        this.categories = categories;
        this.teams = teams;
        this.refs = refs;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Active categories for the "new ticket" form; optionally only those that accept the given ticket type. */
    @Transactional(readOnly = true)
    public List<CategoryDto> listActive(TicketType type, AppUser viewer) {
        List<TicketCategory> list = categories.findAllByActiveTrueOrderBySortOrderAscNameAsc().stream()
                .filter(category -> type == null || category.accepts(type))
                .toList();
        return toDtos(list, viewer);
    }

    /** Every category including inactive ones, for the administration page. */
    @Transactional(readOnly = true)
    public List<CategoryDto> listAll(AppUser viewer) {
        return toDtos(categories.findAllByOrderBySortOrderAscNameAsc(), viewer);
    }

    @Transactional
    public CategoryDto create(AppUser actor, CategoryUpsertRequest request) {
        String name = name(request.name());
        String description = description(request.description());
        if (categories.existsByNameIgnoreCase(name)) {
            throw ApiException.validation("name", "A category with this name already exists.");
        }
        boolean active = request.active() == null || request.active();
        checkRoutable(active, request.defaultTeamId());
        int sortOrder = jdbc.sql("SELECT COALESCE(MAX(sort_order), 0) + 10 FROM ticket_categories")
                .query(Integer.class).single();
        TicketCategory category = TicketCategory.create(UUID.randomUUID(), name, description, request.ticketType(),
                request.defaultTeamId(), active, sortOrder, clock.instant());
        saveUnique(category);
        audit.record(AuditAction.CATEGORY_CREATED, AuditEntityType.CATEGORY, category.getId(),
                "Category '" + name + "' created", describe(category));
        return toDtos(List.of(category), actor).get(0);
    }

    @Transactional
    public CategoryDto update(AppUser actor, UUID id, CategoryUpsertRequest request) {
        TicketCategory category = categories.findById(id).orElseThrow(() -> ApiException.notFound("Category"));
        String name = name(request.name());
        String description = description(request.description());
        Optional<TicketCategory> sameName = categories.findByNameIgnoreCase(name);
        if (sameName.isPresent() && !sameName.get().getId().equals(id)) {
            throw ApiException.validation("name", "A category with this name already exists.");
        }
        boolean active = request.active() == null ? category.isActive() : request.active();
        checkRoutable(active, request.defaultTeamId());
        CategoryRules.assertCoverage(category.isActive(), category.getTicketType(), active, request.ticketType(),
                otherActiveCoverage(id));

        Map<String, String> before = describe(category);
        category.update(name, description, request.ticketType(), request.defaultTeamId(), active, clock.instant());
        saveUnique(category);
        Map<String, String> after = describe(category);

        Map<String, String> changes = new LinkedHashMap<>();
        after.forEach((key, value) -> {
            if (!Objects.equals(before.get(key), value)) {
                changes.put(key, before.get(key) + " -> " + value);
            }
        });
        if (!changes.isEmpty()) {
            audit.record(AuditAction.CATEGORY_UPDATED, AuditEntityType.CATEGORY, id,
                    "Category '" + name + "' updated", changes);
        }
        return toDtos(List.of(category), actor).get(0);
    }

    // ---- helpers ------------------------------------------------------------------------------

    private void checkRoutable(boolean active, UUID defaultTeamId) {
        Optional<Team> team = defaultTeamId == null ? Optional.empty() : teams.findById(defaultTeamId);
        CategoryRules.assertRoutable(active, defaultTeamId, team.isPresent(), team.map(Team::isActive).orElse(false));
        if (!active && defaultTeamId != null && team.isEmpty()) {
            throw ApiException.validation("defaultTeamId", "The default team does not exist.");
        }
    }

    private Map<TicketType, Long> otherActiveCoverage(UUID excludedId) {
        Map<TicketType, Long> coverage = new EnumMap<>(TicketType.class);
        List<TicketCategory> others = categories.findAllByActiveTrueOrderBySortOrderAscNameAsc().stream()
                .filter(category -> !category.getId().equals(excludedId))
                .toList();
        for (TicketType type : TicketType.values()) {
            coverage.put(type, others.stream().filter(category -> category.accepts(type)).count());
        }
        return coverage;
    }

    private void saveUnique(TicketCategory category) {
        try {
            categories.saveAndFlush(category);
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.validation("name", "A category with this name already exists.");
        }
    }

    private List<CategoryDto> toDtos(Collection<TicketCategory> list, AppUser viewer) {
        boolean showTeam = viewer.has(Permission.TEAM_VIEW) || viewer.has(Permission.CATEGORY_MANAGE);
        Map<UUID, TeamRef> teamRefs = showTeam
                ? refs.teams(list.stream().map(TicketCategory::getDefaultTeamId).filter(Objects::nonNull)
                        .collect(Collectors.toSet()))
                : Map.of();
        return list.stream()
                .map(category -> new CategoryDto(category.getId(), category.getName(), category.getDescription(),
                        category.getTicketType(),
                        category.getDefaultTeamId() == null ? null : teamRefs.get(category.getDefaultTeamId()),
                        category.isActive()))
                .toList();
    }

    private static Map<String, String> describe(TicketCategory category) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("name", category.getName());
        map.put("ticketType", category.getTicketType() == null ? "ALL" : category.getTicketType().name());
        map.put("defaultTeamId", category.getDefaultTeamId() == null ? "none" : category.getDefaultTeamId().toString());
        map.put("active", String.valueOf(category.isActive()));
        map.put("description", category.getDescription() == null ? "" : "set");
        return map;
    }

    private static String name(String raw) {
        String name = Texts.cleanSingleLine(raw);
        if (name == null || name.length() < 2 || name.length() > 80) {
            throw ApiException.validation("name", "The name must be between 2 and 80 characters.");
        }
        return name;
    }

    private static String description(String raw) {
        String text = Texts.cleanSingleLine(raw);
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (text.length() > 300) {
            throw ApiException.validation("description", "The description can have at most 300 characters.");
        }
        return text;
    }
}
