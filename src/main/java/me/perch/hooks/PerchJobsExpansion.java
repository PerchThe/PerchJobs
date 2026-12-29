package me.perch.hooks;

import me.perch.Jobs;
import me.perch.data.JobProfile;
import me.perch.manager.JobConfigManager;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.stream.Collectors;

public class PerchJobsExpansion extends PlaceholderExpansion {

    private final Jobs plugin;
    private final String identifier;

    public PerchJobsExpansion(Jobs plugin) { this(plugin, "perchjobs"); }
    public PerchJobsExpansion(Jobs plugin, String identifier) {
        this.plugin = plugin;
        this.identifier = identifier;
    }
    @Override public @NotNull String getIdentifier() { return identifier; }
    @Override public @NotNull String getAuthor() { return "Evergreen"; }
    @Override public @NotNull String getVersion() { return plugin.getDescription().getVersion(); }
    @Override public boolean persist() { return true; }

    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return str;
        return str.substring(0, 1).toUpperCase() + str.substring(1);
    }

    private String fmt0(long v) {
        return String.valueOf(v);
    }

    private String fmt0(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
        return String.valueOf(Math.round(v));
    }

    private String fmt1(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0.0";
        return String.format(Locale.US, "%.1f", v);
    }

    private String fmt2(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0.00";
        return String.format(Locale.US, "%.2f", v);
    }

    private String fmtCommas(long v) {
        return NumberFormat.getIntegerInstance(Locale.US).format(Math.max(0L, v));
    }

    private String actionUnit(String jobId, long count) {
        String id = jobId == null ? "" : jobId.toLowerCase(Locale.ROOT);
        return switch (id) {
            case "builder", "miner" -> count == 1 ? "block" : "blocks";
            case "farmer" -> count == 1 ? "crop" : "crops";
            case "lumberjack" -> count == 1 ? "log" : "logs";
            case "fisherman" -> "fish";
            default -> count == 1 ? "action" : "actions";
        };
    }

    private String actionUnitCapitalized(String jobId, long count) {
        return capitalize(actionUnit(jobId, count));
    }

    private long getActionsToNextLevel(JobProfile profile, JobConfigManager.JobConfig config, String job) {
        int level = profile.getLevel(job);
        long req = config.getRequiredXp(level);
        if (req <= 0) return -1L; // Max level
        double xpPerAction = config.getXpPerAction();
        if (xpPerAction <= 0.0) return 0L;
        double remainingXp = Math.max(0.0, req - profile.getXp(job));
        return (long) Math.ceil(remainingXp / xpPerAction);
    }

    private long getActionsToMaxLevel(JobProfile profile, JobConfigManager.JobConfig config, String job) {
        int level = profile.getLevel(job);
        int maxLevel = config.getMaxLevel();
        if (level >= maxLevel) return -1L; // Max level
        double xpPerAction = config.getXpPerAction();
        if (xpPerAction <= 0.0) return 0L;
        long totalNeeded = config.getCumulativeXpBeforeLevel(maxLevel);
        double currentTotal = config.getCumulativeXpBeforeLevel(level) + profile.getXp(job);
        double remainingXp = Math.max(0.0, totalNeeded - currentTotal);
        return (long) Math.ceil(remainingXp / xpPerAction);
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";

        String p = params.toLowerCase(Locale.ROOT);

        if (p.equals("limit")) {
            if (player.isOnline()) return fmt0(plugin.getJobManager().getPlayerJobLimit(player.getPlayer()));
            return fmt0(plugin.getConfig().getInt("jobs.limit", 2));
        }

        JobProfile profile = plugin.getJobManager().getProfile(player.getUniqueId());

        if (p.equals("jobs_count")) {
            if (profile == null) return "0";
            long count = plugin.getJobConfigManager().getAllJobIds().stream()
                    .filter(profile::isJoined)
                    .count();
            return fmt0(count);
        }

        if (p.equals("jobs_list")) {
            if (profile == null) return "";
            return plugin.getJobConfigManager().getAllJobIds().stream()
                    .filter(profile::isJoined)
                    .map(this::capitalize)
                    .collect(Collectors.joining(", "));
        }

        if (p.equals("total_level")) {
            if (profile == null) return "0";
            long total = 0;
            for (String rawJob : plugin.getJobConfigManager().getAllJobIds()) {
                String lowerJob = rawJob.toLowerCase(Locale.ROOT);
                if (!profile.isJoined(lowerJob) && !profile.isJoined(rawJob)) continue;
                int level = profile.isJoined(lowerJob) ? profile.getLevel(lowerJob) : profile.getLevel(rawJob);
                total += level;
            }
            return fmt0(total);
        }

        if (p.equals("total_income") || p.equals("income_total")) {
            if (profile == null) return "0.00";
            double totalIncome = 0.0;

            for (String rawJob : plugin.getJobConfigManager().getAllJobIds()) {
                String lowerJob = rawJob.toLowerCase(Locale.ROOT);
                if (!profile.isJoined(lowerJob) && !profile.isJoined(rawJob)) continue;

                var config = plugin.getJobConfigManager().getJob(lowerJob);
                if (config == null) config = plugin.getJobConfigManager().getJob(rawJob);

                if (config != null) {
                    int level = profile.isJoined(lowerJob) ? profile.getLevel(lowerJob) : profile.getLevel(rawJob);
                    totalIncome += config.getIncome(level);
                }
            }
            return fmt2(totalIncome);
        }

        if (p.startsWith("count_")) return fmt0(plugin.getLeaderboardManager().getCount(p.replace("count_", "")));

        if (p.startsWith("rank_")) {
            int rank = plugin.getLeaderboardManager().getRank(p.replace("rank_", ""), player.getUniqueId());
            return (rank == 0) ? ">100" : String.valueOf(rank);
        }

        if (p.startsWith("top_name_")) {
            try {
                String[] parts = p.split("_");
                int rank = Integer.parseInt(parts[parts.length - 1]);
                String job = p.replace("top_name_", "").replace("_" + rank, "");
                var topUUID = plugin.getLeaderboardManager().getPlayerAtRank(job, rank);
                return (topUUID != null) ? plugin.getServer().getOfflinePlayer(topUUID).getName() : "---";
            } catch (Exception e) { return "---"; }
        }

        if (profile == null) return "";

        // Active / most recently worked job placeholders (for EvergreenScoreboard module)
        if (p.startsWith("active_")) {
            String activeJob = plugin.getJobManager().getActiveJob(player.getUniqueId());
            if (activeJob == null) {
                return switch (p) {
                    case "active_name" -> "Job";
                    case "active_job", "active_level_str" -> "None";
                    case "active_next" -> "Join /jobs";
                    case "active_level" -> "0";
                    case "active_percent" -> "0";
                    default -> "";
                };
            }
            var cfg = plugin.getJobConfigManager().getJob(activeJob);
            if (cfg == null) return "";
            int level = profile.getLevel(activeJob);
            long req = cfg.getRequiredXp(level);
            long nextActions = getActionsToNextLevel(profile, cfg, activeJob);
            double pct = (req <= 0) ? 100.0 : Math.clamp((profile.getXp(activeJob) / req) * 100.0, 0.0, 100.0);

            return switch (p) {
                case "active_name" -> cfg.getDisplayName();
                case "active_level" -> String.valueOf(level);
                case "active_percent" -> fmt0(pct);
                case "active_level_str" -> req <= 0
                        ? "Level " + level + " (MAX)"
                        : "Level " + level + " (" + fmt0(pct) + "%)";
                case "active_job" -> req <= 0
                        ? cfg.getDisplayName() + " Lv." + level + " (MAX)"
                        : cfg.getDisplayName() + " Lv." + level + " (" + fmt0(pct) + "%)";
                case "active_next" -> nextActions < 0
                        ? "Max Level!"
                        : fmtCommas(nextActions) + " " + actionUnitCapitalized(activeJob, nextActions);
                default -> null;
            };
        }

        if (p.startsWith("next_actions_")) {
            String job = p.substring("next_actions_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0";
            long actions = getActionsToNextLevel(profile, config, job);
            return actions < 0 ? "Max Level!" : fmtCommas(actions) + " " + actionUnit(job, actions);
        }

        if (p.startsWith("next_")) {
            String job = p.substring("next_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0";
            long actions = getActionsToNextLevel(profile, config, job);
            return actions < 0 ? "Max Level!" : fmtCommas(actions) + " " + actionUnitCapitalized(job, actions);
        }

        if (p.startsWith("max_percent_")) {
            String job = p.substring("max_percent_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0.0";
            int level = profile.getLevel(job);
            int maxLevel = config.getMaxLevel();
            if (level >= maxLevel) return fmt1(100.0);
            long totalNeeded = config.getCumulativeXpBeforeLevel(maxLevel);
            if (totalNeeded <= 0) return fmt1(100.0);
            double currentTotal = config.getCumulativeXpBeforeLevel(level) + profile.getXp(job);
            double pct = Math.clamp((currentTotal / totalNeeded) * 100.0, 0.0, 100.0);
            return fmt1(pct);
        }

        if (p.startsWith("max_actions_")) {
            String job = p.substring("max_actions_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0";
            long actions = getActionsToMaxLevel(profile, config, job);
            return actions < 0 ? "Max Level!" : fmtCommas(actions) + " " + actionUnit(job, actions);
        }

        if (p.startsWith("actions_next_")) {
            String job = p.substring("actions_next_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0";
            long actions = getActionsToNextLevel(profile, config, job);
            return actions < 0 ? "0" : fmtCommas(actions);
        }

        if (p.startsWith("actions_max_")) {
            String job = p.substring("actions_max_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0";
            long actions = getActionsToMaxLevel(profile, config, job);
            return actions < 0 ? "0" : fmtCommas(actions);
        }

        if (p.startsWith("bonus_income_")) {
            String job = p.substring("bonus_income_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0.00";
            int level = profile.getLevel(job);
            double base = config.getIncome(level);
            double mult = profile.getTenureMultiplier(job);
            return fmt2(Math.max(0.0, base * (mult - 1.0)));
        }

        if (p.startsWith("bonus_")) {
            String job = p.substring("bonus_".length());
            return fmt1(profile.getTenureBonusPercent(job));
        }

        if (p.startsWith("totalincome_")) {
            String job = p.substring("totalincome_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0.00";
            int level = profile.getLevel(job);
            return fmt2(config.getIncome(level) * profile.getTenureMultiplier(job));
        }

        if (p.startsWith("level_str_")) {
            String job = p.substring("level_str_".length());
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "None";
            int level = profile.getLevel(job);
            long req = config.getRequiredXp(level);
            if (req <= 0) return "Level " + level + " (MAX)";
            double pct = Math.clamp((profile.getXp(job) / req) * 100.0, 0.0, 100.0);
            return "Level " + level + " (" + fmt0(pct) + "%)";
        }

        if (p.startsWith("level_")) {
            String job = p.replace("level_", "");
            return String.valueOf(profile.getLevel(job));
        }

        if (p.startsWith("income_")) {
            String job = p.replace("income_", "");
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0.00";
            int level = profile.getLevel(job);
            double income = config.getIncome(level);
            return fmt2(income);
        }

        if (p.startsWith("xp_total_")) {
            String job = p.replace("xp_total_", "");
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0.0";
            int level = profile.getLevel(job);
            double total = profile.getXp(job) + config.getCumulativeXpBeforeLevel(level);
            return fmt1(total);
        }

        if (p.startsWith("xp_") && !p.contains("_req") && !p.contains("_percent") && !p.contains("_total")) {
            String job = p.replace("xp_", "");
            return fmt1(profile.getXp(job));
        }

        if (p.startsWith("xp_req_")) {
            String job = p.replace("xp_req_", "");
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0";
            long req = config.getRequiredXp(profile.getLevel(job));
            return (req == -1) ? "Max" : fmt0(req);
        }

        if (p.startsWith("xp_percent_")) {
            String job = p.replace("xp_percent_", "");
            var config = plugin.getJobConfigManager().getJob(job);
            if (config == null) return "0.0";
            long req = config.getRequiredXp(profile.getLevel(job));
            if (req <= 0) return fmt1(100);
            double pct = (profile.getXp(job) / req) * 100.0;
            if (pct < 0) pct = 0;
            if (pct > 100) pct = 100;
            return fmt1(pct);
        }

        if (p.startsWith("in_job_")) return String.valueOf(profile.isJoined(p.replace("in_job_", "")));

        return null;
    }
}