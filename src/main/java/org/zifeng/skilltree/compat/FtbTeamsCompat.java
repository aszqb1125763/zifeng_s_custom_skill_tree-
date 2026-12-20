package org.zifeng.skilltree.compat;

import org.zifeng.skilltree.SkillTreeMod;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Optional FTB Teams integration (reflection-only, no compile-time dependency).
 *
 * <p>Used by command-reward integration so a pack author can grant a team reward to
 * every member of the claimant's team (including offline members).
 */
public final class FtbTeamsCompat {
    private FtbTeamsCompat() {
    }

    public static final String MOD_ID = "ftbteams";

    /**
     * Resolve a player's FTB Teams team members, including offline members.
     * Returns an empty set if FTB Teams is absent, has no manager, or the player has no team.
     */
    public static Set<UUID> getTeamMembers(UUID playerId) {
        if (playerId == null) {
            return Set.of();
        }
        try {
            Class<?> apiClass = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
            Class<?> apiInterface = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API");
            Class<?> managerInterface = Class.forName("dev.ftb.mods.ftbteams.api.TeamManager");
            Class<?> teamInterface = Class.forName("dev.ftb.mods.ftbteams.api.Team");

            Object api = apiClass.getMethod("api").invoke(null);
            Method isManagerLoaded = apiInterface.getMethod("isManagerLoaded");
            if (!(isManagerLoaded.invoke(api) instanceof Boolean loaded) || !loaded) {
                return Set.of();
            }
            Object manager = apiInterface.getMethod("getManager").invoke(api);
            if (manager == null) {
                return Set.of();
            }
            Object teamOpt = invokeTeamLookup(managerInterface, manager, playerId);
            if (!(teamOpt instanceof Optional<?> opt) || opt.isEmpty()) {
                return Set.of();
            }
            Object team = opt.get();
            if (!teamInterface.isInstance(team)) {
                return Set.of();
            }
            Object members = teamInterface.getMethod("getMembers").invoke(team);
            // 1.20.1 的 FTB Teams API 可能返回 Collection<UUID> 而非 Set<UUID>；两者都兼容。
            if (!(members instanceof Collection<?> raw)) {
                return Set.of();
            }
            Set<UUID> result = new LinkedHashSet<>();
            for (Object member : raw) {
                if (member instanceof UUID id) {
                    result.add(id);
                }
            }
            return Collections.unmodifiableSet(result);
        } catch (ClassNotFoundException | NoSuchMethodException absentOrIncompatible) {
            return Set.of();
        } catch (ReflectiveOperationException e) {
            SkillTreeMod.LOGGER.warn("[FTB Teams] 反射读取队伍成员失败: {}", e.toString());
            return Set.of();
        }
    }

    private static Object invokeTeamLookup(Class<?> managerInterface, Object manager, UUID playerId)
            throws ReflectiveOperationException {
        try {
            // "Effective" team: returns the party team while the player is in a party, otherwise
            // the player's personal team. This is the correct lookup for team reward membership.
            Method m = managerInterface.getMethod("getTeamForPlayerID", UUID.class);
            return m.invoke(manager, playerId);
        } catch (NoSuchMethodException ignored) {
            // Older builds may only expose the personal-team lookup.
            Method m = managerInterface.getMethod("getPlayerTeamForPlayerID", UUID.class);
            return m.invoke(manager, playerId);
        }
    }
}
