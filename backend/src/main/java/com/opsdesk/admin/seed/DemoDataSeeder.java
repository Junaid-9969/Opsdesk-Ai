package com.opsdesk.admin.seed;

import static com.opsdesk.tickets.domain.TicketStatus.CLOSED;
import static com.opsdesk.tickets.domain.TicketStatus.REOPENED;
import static com.opsdesk.tickets.domain.TicketStatus.RESOLVED;
import static com.opsdesk.tickets.domain.TicketStatus.WAITING_FOR_USER;

import com.opsdesk.admin.categories.CategoryAdminService;
import com.opsdesk.admin.categories.dto.CategoryUpsertRequest;
import com.opsdesk.admin.seed.DemoContent.ArticlePlan;
import com.opsdesk.admin.seed.DemoContent.CategoryPlan;
import com.opsdesk.admin.seed.DemoContent.Comment;
import com.opsdesk.admin.seed.DemoContent.Person;
import com.opsdesk.admin.seed.DemoContent.TeamPlan;
import com.opsdesk.admin.seed.DemoContent.TicketPlan;
import com.opsdesk.admin.teams.TeamAdminService;
import com.opsdesk.admin.teams.dto.TeamMembersUpdateRequest;
import com.opsdesk.admin.teams.dto.TeamUpsertRequest;
import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.kb.dto.KbArticleDetailDto;
import com.opsdesk.kb.dto.KbArticleUpsertRequest;
import com.opsdesk.kb.service.KbCommandService;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.AuthenticatedUserLoader;
import com.opsdesk.security.PasswordPolicy;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.dto.AssignRequest;
import com.opsdesk.tickets.dto.CreateCommentRequest;
import com.opsdesk.tickets.dto.CreateTicketRequest;
import com.opsdesk.tickets.dto.TicketDetail;
import com.opsdesk.tickets.dto.TransitionRequest;
import com.opsdesk.tickets.service.TicketCommandService;
import com.opsdesk.users.User;
import com.opsdesk.users.UserRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates demonstration data on a fresh development database: one account per role, three teams, five categories,
 * published knowledge-base articles and about seventeen tickets in different states.
 *
 * <p><b>Development only.</b> The bean exists only in the {@code dev} profile, only when
 * {@code opsdesk.seed.enabled} is true and {@code OPSDESK_SEED_PASSWORD} is set (there is no built-in password), and it
 * refuses to run when the {@code prod} profile is also active. Everything is created through the same services the API
 * uses, as the matching demo user, so the audit trail, ticket history, SLA clocks and notifications are real.
 * It does nothing when the demo administrator already exists.
 */
@Component
@Profile("dev")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final OpsDeskProperties properties;
    private final Environment environment;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuthenticatedUserLoader loader;
    private final TeamAdminService teamAdmin;
    private final CategoryAdminService categoryAdmin;
    private final TicketCommandService tickets;
    private final KbCommandService kb;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public DemoDataSeeder(OpsDeskProperties properties, Environment environment, UserRepository users,
                          PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy, AuthenticatedUserLoader loader,
                          TeamAdminService teamAdmin, CategoryAdminService categoryAdmin, TicketCommandService tickets,
                          KbCommandService kb, AuditService audit, JdbcClient jdbc, Clock clock,
                          PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.environment = environment;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.loader = loader;
        this.teamAdmin = teamAdmin;
        this.categoryAdmin = categoryAdmin;
        this.tickets = tickets;
        this.kb = kb;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        OpsDeskProperties.Seed seed = properties.seed();
        if (seed == null || !seed.enabled()) {
            return;
        }
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            log.error("Demo data is never created while the prod profile is active.");
            return;
        }
        String password = seed.demoPassword();
        if (password == null || password.isBlank()) {
            log.info("Demo data not created: set OPSDESK_SEED_PASSWORD in .env to create the demo accounts "
                    + "(development only).");
            return;
        }
        String adminEmail = new Person("admin", "", null).email();
        if (users.existsByEmailIgnoreCase(adminEmail)) {
            log.info("Demo data already present; nothing to do.");
            return;
        }
        List<String> problems = passwordPolicy.violations(password, adminEmail);
        if (!problems.isEmpty()) {
            log.warn("Demo data not created: OPSDESK_SEED_PASSWORD does not meet the password policy ({}).",
                    String.join(" ", problems));
            return;
        }
        try {
            create(password);
        } catch (RuntimeException ex) {
            log.error("Creating the demo data failed part-way. Drop the development database and start again "
                    + "(docker compose down -v) to retry.", ex);
        }
    }

    private void create(String password) {
        Map<String, UUID> userIds = createUsers(password);
        AppUser admin = load(userIds.get("admin"));
        Map<String, UUID> teamIds = createTeams(admin, userIds);
        Map<String, UUID> categoryIds = createCategories(admin, teamIds);

        // reload now that the team memberships exist
        Map<String, AppUser> actors = new HashMap<>();
        userIds.forEach((key, id) -> actors.put(key, load(id)));

        int articles = createArticles(actors, categoryIds);
        int created = DemoContent.TICKETS.size();
        for (TicketPlan plan : DemoContent.TICKETS) {
            createTicket(plan, actors, categoryIds);
        }
        transaction.executeWithoutResult(status -> audit.recordSystem(AuditAction.DEMO_DATA_SEEDED,
                AuditEntityType.SYSTEM, "demo-data", "Demonstration data created (development profile)",
                Map.of("users", String.valueOf(userIds.size()), "tickets", String.valueOf(created),
                        "articles", String.valueOf(articles))));

        log.info("Demo data created: {} accounts, {} tickets, {} knowledge-base articles. Sign in with one of "
                        + "{} (password: the value of OPSDESK_SEED_PASSWORD).",
                userIds.size(), created, articles,
                DemoContent.PEOPLE.stream().map(Person::email).toList());
    }

    private Map<String, UUID> createUsers(String password) {
        String hash = passwordEncoder.encode(password);
        Map<String, UUID> ids = new HashMap<>();
        transaction.executeWithoutResult(status -> {
            for (Person person : DemoContent.PEOPLE) {
                User user = User.create(UUID.randomUUID(), person.email(), person.name(), hash,
                        Set.of(person.role()), false, clock.instant());
                users.saveAndFlush(user);
                ids.put(person.key(), user.getId());
            }
        });
        return ids;
    }

    private Map<String, UUID> createTeams(AppUser admin, Map<String, UUID> userIds) {
        Map<String, UUID> teamIds = new HashMap<>();
        for (TeamPlan plan : DemoContent.TEAMS) {
            UUID teamId;
            if (DemoContent.SERVICE_DESK.equals(plan.name())) {
                teamId = jdbc.sql("SELECT id FROM teams WHERE name = :name").param("name", plan.name())
                        .query(UUID.class).single();
            } else {
                teamId = as(admin, () -> teamAdmin.create(admin, new TeamUpsertRequest(plan.name(),
                        plan.description(), true)).id());
            }
            List<TeamMembersUpdateRequest.Entry> entries = new ArrayList<>();
            plan.leads().forEach(key -> entries.add(new TeamMembersUpdateRequest.Entry(userIds.get(key), TeamRole.LEAD)));
            plan.members().forEach(key -> entries.add(new TeamMembersUpdateRequest.Entry(userIds.get(key), TeamRole.MEMBER)));
            as(admin, () -> teamAdmin.replaceMembers(admin, teamId, new TeamMembersUpdateRequest(entries)));
            teamIds.put(plan.name(), teamId);
        }
        return teamIds;
    }

    private Map<String, UUID> createCategories(AppUser admin, Map<String, UUID> teamIds) {
        Map<String, UUID> categoryIds = new HashMap<>();
        for (CategoryPlan plan : DemoContent.CATEGORIES) {
            UUID id = as(admin, () -> categoryAdmin.create(admin, new CategoryUpsertRequest(plan.name(),
                    plan.description(), plan.type(), teamIds.get(plan.team()), true)).id());
            categoryIds.put(plan.name(), id);
        }
        return categoryIds;
    }

    private int createArticles(Map<String, AppUser> actors, Map<String, UUID> categoryIds) {
        for (ArticlePlan plan : DemoContent.ARTICLES) {
            AppUser author = actors.get(plan.author());
            AppUser publisher = actors.get(plan.publisher());
            KbArticleDetailDto article = as(author, () -> kb.create(new KbArticleUpsertRequest(plan.title(),
                    plan.summary(), plan.content().strip(), categoryIds.get(plan.category()), plan.tags(),
                    plan.audience(), "First version", null), author));
            as(publisher, () -> kb.publish(article.id(), publisher));
        }
        return DemoContent.ARTICLES.size();
    }

    /** Creates the ticket as its requester, then lets the agent (or lead) bring it to the planned state. */
    private void createTicket(TicketPlan plan, Map<String, AppUser> actors, Map<String, UUID> categoryIds) {
        AppUser requester = actors.get(plan.requester());
        TicketDetail ticket = as(requester, () -> tickets.create(requester, new CreateTicketRequest(plan.title(),
                plan.description(), plan.type(), categoryIds.get(plan.category()), plan.impact(), plan.urgency(),
                List.of()), null).value());
        if (plan.assignee() == null) {
            return;
        }
        UUID id = ticket.id();
        AppUser agent = actors.get(plan.assignee());
        if (plan.assignedBy() != null) {
            AppUser lead = actors.get(plan.assignedBy());
            ticket = as(lead, () -> tickets.assign(lead, id,
                    new AssignRequest(agent.getId(), null, "Routed to the engineer on duty.")));
        } else {
            ticket = as(agent, () -> tickets.accept(agent, id));
        }
        for (Comment comment : plan.comments()) {
            AppUser author = actors.get(comment.author());
            as(author, () -> tickets.addComment(author, id,
                    new CreateCommentRequest(comment.body(), comment.visibility(), false), null));
        }
        TicketStatus current = ticket.status();
        while (current != plan.target()) {
            TicketStatus next = DemoContent.nextStep(current, plan.target());
            if (next == null) {
                break;
            }
            boolean byRequester = next == CLOSED || next == REOPENED;
            AppUser actor = byRequester ? requester : agent;
            TransitionRequest request = new TransitionRequest(next, commentFor(next, plan),
                    next == RESOLVED ? plan.resolution() : null);
            current = as(actor, () -> tickets.transition(actor, id, request)).status();
        }
        if (current != plan.target()) {
            log.warn("Demo ticket '{}' ended in {} instead of {}.", plan.title(), current, plan.target());
        }
    }

    private static String commentFor(TicketStatus next, TicketPlan plan) {
        return switch (next) {
            case WAITING_FOR_USER, REOPENED -> plan.note();
            case CLOSED -> "Confirmed, thank you.";
            default -> null;
        };
    }

    private AppUser load(UUID id) {
        return loader.loadById(id).orElseThrow(() -> new IllegalStateException("Demo user vanished: " + id));
    }

    /** Runs the work with the demo user as the signed-in user, so services and the audit trail see a real actor. */
    private static <T> T as(AppUser actor, Supplier<T> work) {
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor, null, actor.getAuthorities()));
        SecurityContextHolder.setContext(context);
        try {
            return work.get();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }
}
