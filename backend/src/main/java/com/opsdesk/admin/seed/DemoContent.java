package com.opsdesk.admin.seed;

import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.security.Role;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import java.util.List;

/**
 * The content of the development demo data: who exists, which teams and categories there are, which knowledge-base
 * articles are published and which tickets are in which state. Keys ("emma", "agent", ...) tie the pieces together.
 * Nothing here is ever created by a migration or in production.
 */
final class DemoContent {

    /** Reserved by RFC 2606: addresses on it can never belong to a real person. */
    static final String DOMAIN = "demo.example";

    record Person(String key, String name, Role role) {
        String email() {
            return key + "@" + DOMAIN;
        }
    }

    record TeamPlan(String name, String description, List<String> leads, List<String> members) {}

    record CategoryPlan(String name, String description, TicketType type, String team) {}

    record ArticlePlan(String title, String summary, String content, String category, List<String> tags,
                       KbAudience audience, String author, String publisher) {}

    record Comment(String author, String body, CommentVisibility visibility) {}

    /**
     * @param assignee   key of the agent who works on it, null for a ticket still waiting in its queue
     * @param assignedBy key of a team lead who assigns it instead of the agent accepting it (optional)
     * @param target     the status the ticket is brought to by the normal workflow
     * @param resolution the resolution summary written when the ticket is resolved (targets RESOLVED, CLOSED, REOPENED)
     * @param note       what the agent asks (target WAITING_FOR_USER) or why the requester reopens (target REOPENED)
     */
    record TicketPlan(String title, String description, TicketType type, String category, Level impact, Level urgency,
                      String requester, String assignee, String assignedBy, TicketStatus target, String resolution,
                      String note, List<Comment> comments) {}

    static final List<Person> PEOPLE = List.of(
            new Person("admin", "Rita Root", Role.ADMIN),
            new Person("lead", "Lena Lead", Role.TEAM_LEAD),
            new Person("netlead", "Noah Netlead", Role.TEAM_LEAD),
            new Person("agent", "Ann Agent", Role.AGENT),
            new Person("agent2", "Ben Agent", Role.AGENT),
            new Person("netagent", "Nina Network", Role.AGENT),
            new Person("emma", "Emma Employee", Role.EMPLOYEE),
            new Person("eli", "Eli Employee", Role.EMPLOYEE),
            new Person("auditor", "Audrey Auditor", Role.AUDITOR));

    static final String SERVICE_DESK = "Service Desk";
    static final String NETWORK = "Network Operations";
    static final String APPS = "Business Applications";

    /** "Service Desk" already exists (created by a migration); the other two are created. */
    static final List<TeamPlan> TEAMS = List.of(
            new TeamPlan(SERVICE_DESK, null, List.of("lead"), List.of("agent", "agent2")),
            new TeamPlan(NETWORK, "Networks, VPN, Wi-Fi and connectivity.", List.of("netlead"), List.of("netagent")),
            new TeamPlan(APPS, "Business applications and their access.", List.of("lead"), List.of("agent2")));

    static final List<CategoryPlan> CATEGORIES = List.of(
            new CategoryPlan("Hardware", "Laptops, docking stations, printers and peripherals.", TicketType.INCIDENT, SERVICE_DESK),
            new CategoryPlan("Network and VPN", "Connectivity, VPN and Wi-Fi problems.", TicketType.INCIDENT, NETWORK),
            new CategoryPlan("Access and Accounts", "Passwords, lock-outs and permissions.", null, SERVICE_DESK),
            new CategoryPlan("Business Applications", "CRM, collaboration tools and other applications.", null, APPS),
            new CategoryPlan("New Equipment", "Requests for new hardware or accessories.", TicketType.SERVICE_REQUEST, SERVICE_DESK));

    static final List<ArticlePlan> ARTICLES = List.of(
            new ArticlePlan("Reset your password or unlock your account",
                    "How to choose a new password and what to do when your account is locked.",
                    """
                    ## Reset a forgotten password

                    1. Open the sign-in page and choose **Forgot password**.
                    2. Follow the link in the e-mail. It is valid for one hour.
                    3. Choose a password with at least 10 characters, including a letter and a number.

                    ## Your account is locked

                    An account locks for 15 minutes after five wrong passwords. Wait, then sign in again with the new
                    password. If you still cannot sign in, open a ticket in the category *Access and Accounts*.

                    Remove the old password from every device that stays signed in (phone mail app, saved Wi-Fi
                    profiles): a device that keeps trying the old password locks you out again.
                    """,
                    "Access and Accounts", List.of("password", "account", "login"), KbAudience.ALL, "agent", "lead"),
            new ArticlePlan("VPN keeps disconnecting: what to try first",
                    "Checks that fix most VPN drop-outs before you contact the service desk.",
                    """
                    ## Quick checks

                    - Make sure the VPN client is up to date (**Help, About**).
                    - Switch from Wi-Fi to a cable, or the other way round, and reconnect.
                    - Disable battery saving modes that turn off the network adapter.

                    ## Hotel and public Wi-Fi

                    Some networks block the VPN. Use your phone as a hotspot instead.

                    ## Still dropping?

                    Open a ticket in *Network and VPN* and tell us the **time of the last disconnect** and your location.
                    """,
                    "Network and VPN", List.of("vpn", "network"), KbAudience.ALL, "netagent", "netlead"),
            new ArticlePlan("Printer shows offline or jams: quick fixes",
                    "What to check when a printer is offline, jammed or prints blank pages.",
                    """
                    ## Printer offline

                    1. Check that the printer shows a network address on its display.
                    2. Remove the printer from your computer and add it again from the print portal.

                    ## Paper jams

                    Open every flap, remove the paper in the direction of the paper path, and fan the stack before
                    loading it. Humid paper jams far more often.

                    If it still fails, open a ticket in *Hardware* and give the printer's name from its label.
                    """,
                    "Hardware", List.of("printer", "hardware"), KbAudience.ALL, "agent", "lead"),
            new ArticlePlan("How to request new equipment",
                    "Which equipment you can request and what we need to know.",
                    """
                    ## Before you request

                    - Standard equipment (monitor, keyboard, mouse, headset) is approved by your manager.
                    - Special equipment needs a short business reason.

                    ## What to include

                    The **item**, the **desk or room**, and the **date** you need it. Requests are fulfilled in the order
                    they arrive; most are delivered within five working days.
                    """,
                    "New Equipment", List.of("equipment", "request"), KbAudience.ALL, "agent", "lead"),
            new ArticlePlan("Runbook: restarting the VPN gateway",
                    "Internal procedure for restarting the VPN gateway safely.",
                    """
                    ## When to use

                    Only when more than **ten users** report VPN drop-outs at the same time.

                    ## Steps

                    1. Announce the restart in the operations channel.
                    2. Drain sessions: set the gateway to *maintenance* and wait five minutes.
                    3. Restart the service, then confirm that new sessions connect.
                    4. Record the restart on the incident ticket as an internal note.
                    """,
                    "Network and VPN", List.of("runbook", "vpn"), KbAudience.STAFF, "netagent", "netlead"));

    private static Comment pub(String author, String body) {
        return new Comment(author, body, CommentVisibility.PUBLIC);
    }

    private static Comment internal(String author, String body) {
        return new Comment(author, body, CommentVisibility.INTERNAL);
    }

    static final List<TicketPlan> TICKETS = List.of(
            new TicketPlan("VPN disconnects every hour",
                    "My VPN connection drops almost exactly every hour and I have to sign in again each time.",
                    TicketType.INCIDENT, "Network and VPN", Level.MEDIUM, Level.HIGH, "emma", "netagent", null,
                    TicketStatus.IN_PROGRESS, null, null,
                    List.of(pub("netagent", "Thanks. I can see your session being reset on the hour and I am checking the lease settings."),
                            internal("netagent", "Gateway log shows lease renewal failures for the whole subnet, not only this user."))),
            new TicketPlan("Cannot print to the third floor printer",
                    "Every print job to the third floor printer stays in the queue and nothing comes out.",
                    TicketType.INCIDENT, "Hardware", Level.LOW, Level.MEDIUM, "eli", "agent", null,
                    TicketStatus.RESOLVED,
                    "Cleared the stuck print queue and added the printer again on the laptop. A test page printed.", null,
                    List.of(pub("agent", "The queue on the print server was stuck. I cleared it and I am re-adding the printer on your laptop."))),
            new TicketPlan("Locked out of my account after changing my password",
                    "I changed my password this morning and now my account is locked. I cannot reach mail or the intranet.",
                    TicketType.INCIDENT, "Access and Accounts", Level.HIGH, Level.HIGH, "eli", "agent", null,
                    TicketStatus.CLOSED,
                    "The account locked after five failed attempts from a phone still using the old password. Unlocked it and removed the old password from the phone.", null,
                    List.of(pub("agent", "Your account was locked by repeated sign-ins from your phone with the old password. I unlocked it."),
                            pub("eli", "Thank you, I removed the old password from my phone mail app."))),
            new TicketPlan("Request a second monitor for my desk",
                    "I would like a second monitor for desk 4.12 to work on spreadsheets and documents side by side.",
                    TicketType.SERVICE_REQUEST, "New Equipment", Level.LOW, Level.LOW, "emma", null, null,
                    TicketStatus.NEW, null, null, List.of()),
            new TicketPlan("CRM dashboard shows yesterday's numbers",
                    "The sales dashboard in the CRM still shows yesterday's figures even after reloading the page.",
                    TicketType.INCIDENT, "Business Applications", Level.MEDIUM, Level.MEDIUM, "emma", "agent2", null,
                    TicketStatus.WAITING_FOR_USER, null,
                    "Which browser are you using, and do the numbers change after a hard refresh (Ctrl+F5)?",
                    List.of(internal("agent2", "The nightly import finished at 02:10, so the data itself is current."))),
            new TicketPlan("Laptop battery drains within an hour",
                    "My laptop battery is empty after about an hour of normal use, even when the screen is dimmed.",
                    TicketType.INCIDENT, "Hardware", Level.MEDIUM, Level.MEDIUM, "eli", "agent", null,
                    TicketStatus.IN_PROGRESS, null, null,
                    List.of(pub("agent", "Please keep the laptop plugged in meanwhile. I am running the battery health report."))),
            new TicketPlan("VPN fails on hotel Wi-Fi",
                    "From the hotel network the VPN client says connection failed, while the same laptop connects fine at home.",
                    TicketType.INCIDENT, "Network and VPN", Level.LOW, Level.MEDIUM, "emma", null, null,
                    TicketStatus.NEW, null, null, List.of()),
            new TicketPlan("Request Visio installation",
                    "Please install Visio on my laptop. I need it to draw the network diagrams for the Q1 project.",
                    TicketType.SERVICE_REQUEST, "Business Applications", Level.LOW, Level.MEDIUM, "eli", "agent2", null,
                    TicketStatus.RESOLVED,
                    "Visio installed through the software portal and the licence assigned to the account.", null,
                    List.of()),
            new TicketPlan("Whole floor lost Wi-Fi",
                    "Nobody on the second floor has Wi-Fi since 09:30. Wired desks still work.",
                    TicketType.INCIDENT, "Network and VPN", Level.HIGH, Level.HIGH, "emma", "netagent", "netlead",
                    TicketStatus.IN_PROGRESS, null, null,
                    List.of(pub("netagent", "The access point controller is unreachable. An engineer is on the way to the floor."),
                            internal("netagent", "Controller lost power after the UPS test. Checking the PSU."))),
            new TicketPlan("Need access to the Finance shared folder",
                    "I moved to the finance team this week and need access to the Finance shared folder.",
                    TicketType.SERVICE_REQUEST, "Access and Accounts", Level.MEDIUM, Level.MEDIUM, "eli", "agent", null,
                    TicketStatus.WAITING_FOR_USER, null,
                    "Please ask your new manager to confirm the request in a reply to this ticket.",
                    List.of()),
            new TicketPlan("Microphone not working in Teams",
                    "People cannot hear me in Teams calls. The microphone works in the sound settings test.",
                    TicketType.INCIDENT, "Business Applications", Level.LOW, Level.MEDIUM, "emma", "agent2", null,
                    TicketStatus.REOPENED,
                    "Selected the headset as the default audio device in Teams and made a test call.",
                    "It worked for one day, now nobody can hear me again.",
                    List.of(pub("agent2", "Teams was using the monitor's microphone. I selected the headset as the default device."))),
            new TicketPlan("Password reset link never arrives",
                    "I asked for a password reset three times, but the e-mail with the link never arrives.",
                    TicketType.INCIDENT, "Access and Accounts", Level.MEDIUM, Level.HIGH, "eli", null, null,
                    TicketStatus.NEW, null, null, List.of()),
            new TicketPlan("VPN client crashes on startup",
                    "Since the update yesterday the VPN client closes immediately after I start it.",
                    TicketType.INCIDENT, "Network and VPN", Level.MEDIUM, Level.MEDIUM, "emma", null, null,
                    TicketStatus.NEW, null, null, List.of()),
            new TicketPlan("Docking station does not detect second monitor",
                    "The docking station on desk 2.07 only shows one monitor; the second one stays black.",
                    TicketType.INCIDENT, "Hardware", Level.MEDIUM, Level.MEDIUM, "emma", "agent", null,
                    TicketStatus.IN_PROGRESS, null, null,
                    List.of(internal("agent", "Same model as the two other docking tickets this month; suspect the firmware."))),
            new TicketPlan("Docking station USB ports stopped working",
                    "None of the USB ports on my docking station work any more, the keyboard and mouse are dead.",
                    TicketType.INCIDENT, "Hardware", Level.MEDIUM, Level.LOW, "eli", null, null,
                    TicketStatus.NEW, null, null, List.of()),
            new TicketPlan("Docking station overheats and shuts down",
                    "The docking station gets very hot after an hour and then switches itself off.",
                    TicketType.INCIDENT, "Hardware", Level.HIGH, Level.MEDIUM, "emma", "agent", null,
                    TicketStatus.RESOLVED,
                    "Replaced the docking station with a new unit. The old unit goes back to the supplier under warranty.", null,
                    List.of()),
            new TicketPlan("Printer jams on every second page",
                    "The printer next to the kitchen jams on every second page of any print job.",
                    TicketType.INCIDENT, "Hardware", Level.LOW, Level.LOW, "eli", null, null,
                    TicketStatus.NEW, null, null, List.of()));

    /** The next step of the normal workflow on the way to the target; null when the target cannot be reached. */
    static TicketStatus nextStep(TicketStatus current, TicketStatus target) {
        return switch (current) {
            case TRIAGED -> target == TicketStatus.WAITING_FOR_USER ? TicketStatus.WAITING_FOR_USER : TicketStatus.IN_PROGRESS;
            case IN_PROGRESS -> target == TicketStatus.WAITING_FOR_USER ? TicketStatus.WAITING_FOR_USER : TicketStatus.RESOLVED;
            case RESOLVED -> target == TicketStatus.CLOSED || target == TicketStatus.REOPENED ? target : null;
            default -> null;
        };
    }

    private DemoContent() {}
}
