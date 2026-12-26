package me.voiddepths;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class VoidDepthsPlugin extends JavaPlugin {

    private final Set<UUID> travelling = new HashSet<>();
    private World depths;
    private VolcanoGenerator generator;
    private String overworldName;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        overworldName = getConfig().getString("overworld", "world");
        World overworld = getServer().getWorld(overworldName);
        if (overworld == null) {
            getLogger().severe("Overworld '" + overworldName + "' not found. Check config.yml.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        generator = new VolcanoGenerator(overworld.getSeed());
        depths = new WorldCreator(getConfig().getString("depths-world", "void_depths"))
                .environment(World.Environment.NETHER) // dark sky, red haze, no daylight
                .seed(overworld.getSeed())
                .generator(generator)
                .biomeProvider(new DepthsBiomeProvider())
                .createWorld();
        if (depths == null) {
            getLogger().severe("Could not create the depths world.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Polling (not PlayerMoveEvent) so players riding boats, horses etc. are caught too
        getServer().getScheduler().runTaskTimer(this, this::checkVoid, 20L, 4L);
    }

    private void checkVoid() {
        World overworld = getServer().getWorld(overworldName);
        if (overworld == null) return;
        // Vanilla void damage starts 64 below the world, so stay above that
        int depth = Math.max(1, Math.min(60, getConfig().getInt("trigger-depth", 10)));
        double threshold = overworld.getMinHeight() - depth;

        for (Player player : overworld.getPlayers()) {
            if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) continue;
            if (player.getLocation().getY() < threshold) sendToDepths(player);
        }
    }

    private void sendToDepths(Player player) {
        if (!travelling.add(player.getUniqueId())) return;

        Location from = player.getLocation();
        int[] spot = generator.findSafeSpot(from.getBlockX(), from.getBlockZ());
        int x = spot[0], z = spot[1];
        double y = Math.min(depths.getMaxHeight() - 5, Math.max(150, spot[2] + 60));
        Location target = new Location(depths, x + 0.5, y, z + 0.5, from.getYaw(), from.getPitch());

        depths.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            if (!player.isOnline() || player.isDead()) {
                travelling.remove(player.getUniqueId());
                return;
            }
            player.leaveVehicle();
            player.teleportAsync(target).whenComplete((success, error) -> {
                travelling.remove(player.getUniqueId());
                if (error != null || !success) return;
                player.setFallDistance(0);
                player.setVelocity(new Vector());
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 60, 0));
                player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 75, 0));
            });
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("leave")) {
            World overworld = getServer().getWorld(overworldName);
            if (overworld != null) {
                player.setFallDistance(0);
                player.teleportAsync(overworld.getSpawnLocation());
            }
        } else {
            sendToDepths(player);
        }
        return true;
    }
}
