package org.zifeng.skilltree.skill;

import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.compat.ModDependencies;
import org.zifeng.skilltree.data.PlayerSkillRecord;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central runtime gate for skill usability.
 *
 * <p>2026-12-20: introduced so every effect path can be closed by one check:
 * <ul>
 *   <li>pack-author global disable list ({@link Config#DISABLED_SKILLS});</li>
 *   <li>trial runtime profiles (allowed preset levels and permanently banned skills).</li>
 * </ul>
 *
 * <p>Author-disable and trial suppression both make {@link PlayerSkillRecord#getLearnedPoints}
 * and {@link PlayerSkillRecord#getActiveLevel} return 0, and {@link PlayerSkillRecord#isEnabled}
 * return false. Raw learned data remains intact for saves, refunds, admin commands and UI ledgers.
 */
public final class SkillGate {
    private SkillGate() {
    }

    /** Validated, cached author-disabled skill IDs. null = not loaded yet. */
    private static volatile Set<String> authorDisabled = null;

    /** Runtime-only trial profiles, keyed by player UUID. Never serialized into player data. */
    private static final Map<UUID, TrialProfile> TRIALS = new ConcurrentHashMap<>();

    /**
     * @param levels  skillId -> temporary preset level (for trial use)
     * @param banned  skills that can never be used in the trial
     */
    public record TrialProfile(Map<String, Integer> levels, Set<String> banned) {
        public TrialProfile {
            levels = levels == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(levels));
            banned = banned == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(banned));
        }
    }

    // ---------------------------------------------------------------------
    // Author config
    // ---------------------------------------------------------------------

    /**
     * Reload the author-disabled set from config and validate it.
     * Called on config load/reload and lazily before the first gate query.
     */
    public static void refreshAuthorDisabledConfig() {
        final Set<String> next = new LinkedHashSet<>();
        try {
            List<? extends String> raw = Config.DISABLED_SKILLS.get();
            if (raw != null) {
                for (String value : raw) {
                    if (value == null) {
                        continue;
                    }
                    String id = value.trim().toLowerCase(java.util.Locale.ROOT);
                    if (!id.isEmpty()) {
                        next.add(id);
                    }
                }
            }
        } catch (IllegalStateException configNotLoaded) {
            // Config not loaded yet (early class loading / data construction): stay closed safely.
            return;
        }
        authorDisabled = Collections.unmodifiableSet(next);
        validateAuthorDisabled(next);
    }

    private static void validateAuthorDisabled(Set<String> disabled) {
        if (disabled.isEmpty()) {
            return;
        }
        for (String id : disabled) {
            if (!Skills.ALL_SKILLS.contains(id)) {
                SkillTreeMod.LOGGER.warn("[技能禁用配置] 未知或非活跃技能 ID: {}", id);
            }
        }
        // Warn when an enabled node depends on a disabled prerequisite. We intentionally do not
        // silently rewrite the author's list: the author may be mid-edit.
        for (String dependent : Skills.ALL_SKILLS) {
            if (disabled.contains(dependent)) {
                continue;
            }
            for (Map.Entry<String, Integer> req : Skills.getPrerequisites(dependent)) {
                if (req.getValue() > 0 && disabled.contains(req.getKey())) {
                    SkillTreeMod.LOGGER.warn("[技能禁用配置] {} 需要已禁用技能 {}，请确认是否也要禁用前者",
                            dependent, req.getKey());
                }
            }
        }
    }

    public static Set<String> getAuthorDisabledSkills() {
        Set<String> current = authorDisabled;
        if (current == null) {
            refreshAuthorDisabledConfig();
            current = authorDisabled;
        }
        return current == null ? Set.of() : current;
    }

    public static boolean isDisabledByAuthor(String skillId) {
        return skillId != null && getAuthorDisabledSkills().contains(skillId);
    }

    // ---------------------------------------------------------------------
    // Runtime trial profile
    // ---------------------------------------------------------------------

    public static void beginTrial(UUID owner, Map<String, Integer> levels, Collection<String> banned) {
        if (owner == null) {
            return;
        }
        TRIALS.put(owner, new TrialProfile(levels, banned == null ? Set.of() : new LinkedHashSet<>(banned)));
    }

    public static void endTrial(UUID owner) {
        if (owner != null) {
            TRIALS.remove(owner);
        }
    }

    public static void clearAllTrials() {
        TRIALS.clear();
    }

    public static boolean isInTrial(UUID owner) {
        return owner != null && TRIALS.containsKey(owner);
    }

    public static TrialProfile getTrialProfile(UUID owner) {
        return owner == null ? null : TRIALS.get(owner);
    }

    public static int getTrialPresetLevel(UUID owner, String skillId) {
        TrialProfile profile = getTrialProfile(owner);
        if (profile == null || skillId == null) {
            return 0;
        }
        if (profile.banned().contains(skillId)) {
            return 0;
        }
        Integer level = profile.levels().get(skillId);
        return level == null ? 0 : Math.max(0, Math.min(Skills.GLOBAL_MAX_SKILL_LEVEL, level));
    }

    // ---------------------------------------------------------------------
    // Queries used by PlayerSkillRecord / packets / UI
    // ---------------------------------------------------------------------

    /** True if this skill must not have any effect right now. */
    public static boolean isSuppressed(UUID owner, String skillId) {
        if (isDisabledByAuthor(skillId)) {
            return true;
        }
        if (ModDependencies.isMissing(skillId)) {
            // 兼容模组缺失：旧版本可能学过该技能，但当前没有可执行本体，统一按不生效处理。
            return true;
        }
        TrialProfile profile = getTrialProfile(owner);
        if (profile != null) {
            return profile.banned().contains(skillId) || !profile.levels().containsKey(skillId);
        }
        return false;
    }

    /** Effective learned level, after author-disable/trial gates. Raw data is not modified. */
    public static int effectiveLearnedLevel(UUID owner, String skillId, int rawLevel) {
        if (isDisabledByAuthor(skillId)) {
            return 0;
        }
        if (ModDependencies.isMissing(skillId)) {
            return 0;
        }
        TrialProfile profile = getTrialProfile(owner);
        if (profile != null) {
            return getTrialPresetLevel(owner, skillId);
        }
        return rawLevel;
    }

    /** Learning is blocked for author-disabled skills and while a trial profile is active. */
    public static boolean isBlockedForLearning(UUID owner, String skillId) {
        return isDisabledByAuthor(skillId) || ModDependencies.isMissing(skillId) || isInTrial(owner);
    }
}
