package com.opsdesk.admin.teams;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Team administration rules that need no database. */
public final class TeamRules {

    /** Upper bound of one membership update, which keeps requests and audit entries small. */
    public static final int MAX_MEMBERS = 200;

    private TeamRules() {}

    /** What the rules need to know about a person. */
    public record UserInfo(String displayName, boolean active, Set<Role> roles) {

        boolean isStaff() {
            return roles.contains(Role.AGENT) || roles.contains(Role.TEAM_LEAD) || roles.contains(Role.ADMIN);
        }

        boolean canLead() {
            return roles.contains(Role.TEAM_LEAD) || roles.contains(Role.ADMIN);
        }
    }

    /** One requested membership. */
    public record Member(UUID userId, TeamRole role) {}

    /**
     * A team may be switched off only when nothing depends on it: no active category routes new tickets to it and no
     * open ticket is waiting in it.
     */
    public static void assertCanDeactivate(long activeCategoriesUsingTeam, long openTickets) {
        if (activeCategoriesUsingTeam > 0) {
            throw ApiException.businessRule("This team is the default team of " + activeCategoriesUsingTeam
                    + " active categor" + (activeCategoriesUsingTeam == 1 ? "y" : "ies")
                    + ". Choose another default team first.");
        }
        if (openTickets > 0) {
            throw ApiException.businessRule("This team still has " + openTickets + " open ticket"
                    + (openTickets == 1 ? "" : "s") + ". Reassign or resolve them first.");
        }
    }

    /**
     * Validates the complete new member list of a team.
     *
     * <ul>
     *   <li>no duplicates, no unknown people;
     *   <li>people who join must have an active account and a staff role (agent, team lead or administrator);
     *   <li>only a team lead or administrator can be made the lead of a team;
     *   <li>people who already belong are not re-checked, so an unrelated change never fails because of an old entry.
     * </ul>
     */
    public static void validateMembers(List<Member> requested, Map<UUID, UserInfo> users, Map<UUID, TeamRole> current) {
        if (requested == null) {
            throw ApiException.validation("members", "The member list is required.");
        }
        if (requested.size() > MAX_MEMBERS) {
            throw ApiException.validation("members", "A team can have at most " + MAX_MEMBERS + " members.");
        }
        Set<UUID> seen = new HashSet<>();
        for (Member member : requested) {
            if (member == null || member.userId() == null || member.role() == null) {
                throw ApiException.validation("members", "Every member needs a person and a team role.");
            }
            UserInfo info = users.get(member.userId());
            if (info == null) {
                throw ApiException.validation("members", "Unknown person: " + member.userId() + ".");
            }
            if (!seen.add(member.userId())) {
                throw ApiException.validation("members", info.displayName() + " is listed more than once.");
            }
            TeamRole before = current.get(member.userId());
            if (before == null) {
                if (!info.active()) {
                    throw ApiException.validation("members", info.displayName() + " is disabled and cannot join a team.");
                }
                if (!info.isStaff()) {
                    throw ApiException.validation("members",
                            info.displayName() + " has no support role (agent, team lead or administrator).");
                }
            }
            if (member.role() == TeamRole.LEAD && before != TeamRole.LEAD && !info.canLead()) {
                throw ApiException.validation("members",
                        info.displayName() + " needs the Team Lead role to lead a team.");
            }
        }
    }

    /**
     * People cannot leave a team while they still hold open tickets of it: the tickets would stay assigned to someone who
     * no longer belongs to the team.
     *
     * @param holders display name -> open tickets in this team, for the people who are being removed
     */
    public static void assertCanRemove(Map<String, Long> holders) {
        if (holders.isEmpty()) {
            return;
        }
        StringBuilder names = new StringBuilder();
        holders.forEach((name, count) -> {
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(name).append(" (").append(count).append(')');
        });
        throw ApiException.businessRule("Reassign the open tickets first before removing: " + names + ".");
    }
}
