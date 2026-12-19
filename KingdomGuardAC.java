package com.kingdomguard.ac;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class KingdomGuardAC extends JavaPlugin implements Listener {
    private final Map<UUID, Map<String, Integer>> violations = new HashMap<>();
    private final Map<UUID, Integer> airborneTicks = new HashMap<>();
    private final Map<UUID, Deque<Long>> hitTimes = new HashMap<>();
    private final Map<UUID, Deque<UUID>> hitTargets = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("KingdomGuardAC enabled. Automatic ban duration: "
                + getConfig().getInt("ban-duration-hours", 72) + " hours.");
    }

    @Override
    public void onDisable() {
        violations.clear();
        airborneTicks.clear();
        hitTimes.clear();
        hitTargets.clear();
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (shouldSkip(player) || event.getTo() == null) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getWorld() == null || to.getWorld() == null
                || !from.getWorld().equals(to.getWorld())) return;

        // Ignore rotation-only movement events.
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        if (getConfig().getBoolean("checks.speed.enabled", true)
                && !player.isInsideVehicle() && !player.isFlying()
                && !player.isGliding() && !player.isSwimming()
                && !player.isInWater() && !player.isClimbing()
                && !player.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED)) {
            double max = getConfig().getDouble("checks.speed.max-horizontal-distance-per-tick", 0.82);
            if (horizontal > max) {
                flag(player, "Speed", getConfig().getInt("checks.speed.violations-to-ban", 5));
            }
        }

        if (getConfig().getBoolean("checks.flight.enabled", true)
                && !player.getAllowFlight() && !player.isFlying()
                && !player.isGliding() && !player.isInsideVehicle()
                && !player.isSwimming() && !player.isInWater()
                && !player.isClimbing()) {
            if (!player.isOnGround() && Math.abs(to.getY() - from.getY()) < 0.015) {
                int ticks = airborneTicks.merge(player.getUniqueId(), 1, Integer::sum);
                int maxTicks = getConfig().getInt("checks.flight.max-airborne-ticks", 45);
                if (ticks > maxTicks) {
                    flag(player, "Flight", getConfig().getInt("checks.flight.violations-to-ban", 5));
                    airborneTicks.put(player.getUniqueId(), 0);
                }
            } else if (player.isOnGround()) {
                airborneTicks.put(player.getUniqueId(), 0);
            }
            double upward = to.getY() - from.getY();
            if (!player.isOnGround()
                    && upward > getConfig().getDouble("checks.flight.max-upward-motion", 0.42)
                    && !player.hasPotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST)) {
                flag(player, "Flight", getConfig().getInt("checks.flight.violations-to-ban", 5));
            }
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker) || !(event.getEntity() instanceof Player target)) return;
        if (shouldSkip(attacker)) return;

        if (getConfig().getBoolean("checks.reach.enabled", true)) {
            double distance = attacker.getEyeLocation().distance(target.getLocation().add(0, 0.9, 0));
            if (distance > getConfig().getDouble("checks.reach.max-distance", 4.25)) {
                flag(attacker, "Reach", getConfig().getInt("checks.reach.violations-to-ban", 3));
            }
        }

        if (getConfig().getBoolean("checks.combat-rate.enabled", true)) {
            long now = System.currentTimeMillis();
            Deque<Long> times = hitTimes.computeIfAbsent(attacker.getUniqueId(), k -> new ArrayDeque<>());
            times.addLast(now);
            while (!times.isEmpty() && now - times.peekFirst() > 1000) times.removeFirst();

            Deque<UUID> targets = hitTargets.computeIfAbsent(attacker.getUniqueId(), k -> new ArrayDeque<>());
            targets.addLast(target.getUniqueId());
            while (targets.size() > 12) targets.removeFirst();
            Set<UUID> distinct = new HashSet<>(targets);

            int maxHits = getConfig().getInt("checks.combat-rate.max-hits-per-second", 18);
            int multiTarget = getConfig().getInt("checks.combat-rate.multi-target-hits-to-flag", 5);
            if (times.size() > maxHits && distinct.size() >= 3 && targets.size() >= multiTarget) {
                flag(attacker, "CombatRate/KillAura suspicion",
                        getConfig().getInt("checks.combat-rate.violations-to-ban", 3));
                times.clear();
                targets.clear();
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        airborneTicks.remove(id);
        hitTimes.remove(id);
        hitTargets.remove(id);
        violations.remove(id);
    }

    private boolean shouldSkip(Player player) {
        return player.hasPermission("kingdomguardac.bypass")
                || player.isOp() || player.getGameMode() == org.bukkit.GameMode.CREATIVE
                || player.getGameMode() == org.bukkit.GameMode.SPECTATOR;
    }

    private void flag(Player player, String check, int threshold) {
        int count = violations.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>())
                .merge(check, 1, Integer::sum);
        if (getConfig().getBoolean("alerts.enabled", true)) {
            String message = ChatColor.RED + "[KGAC] " + ChatColor.YELLOW + player.getName()
                    + ChatColor.GRAY + " suspected: " + check + " (" + count + "/" + threshold + ")";
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission("kingdomguardac.notify")) online.sendMessage(message);
            }
        }
        if (count >= threshold) punish(player, check);
    }

    private void punish(Player player, String reason) {
        int hours = Math.max(1, getConfig().getInt("ban-duration-hours", 72));
        Date expiry = Date.from(Instant.now().plusSeconds(hours * 3600L));
        String message = "KingdomGuardAC: " + reason + " suspicion. Temporary ban: " + hours + " hours.";
        Bukkit.getBanList(BanList.Type.NAME).addBan(player.getName(), message, expiry, "KingdomGuardAC");
        player.kickPlayer(ChatColor.RED + "Temporary ban (" + hours + " hours)\n" + ChatColor.GRAY + message);
        getLogger().warning(player.getName() + " temporarily banned for " + reason + " (" + hours + "h).");
        violations.remove(player.getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage(ChatColor.GREEN + "KingdomGuardAC config reloaded.");
            return true;
        }
        sender.sendMessage(ChatColor.YELLOW + "Usage: /kgac reload");
        return true;
    }
}
