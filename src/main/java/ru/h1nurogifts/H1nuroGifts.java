package ru.h1nurogifts;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.block.data.Rotatable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class H1nuroGifts extends JavaPlugin implements Listener, TabExecutor {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private File dataFile;
    private YamlConfiguration data;
    /** "world;x;y;z" -> номер подарка */
    private final Map<String, Integer> locToId = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        loadData();
        Bukkit.getPluginManager().registerEvents(this, this);
        var cmd = getCommand("gifthunt");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getLogger().info("Подарков зарегистрировано: " + locToId.size());
    }

    // ---------------- Данные ----------------

    private void loadData() {
        data = YamlConfiguration.loadConfiguration(dataFile);
        locToId.clear();
        ConfigurationSection gifts = data.getConfigurationSection("gifts");
        if (gifts == null) return;
        for (String key : gifts.getKeys(false)) {
            ConfigurationSection s = gifts.getConfigurationSection(key);
            if (s == null) continue;
            try {
                int id = Integer.parseInt(key);
                String key2 = s.getString("world") + ";" + s.getInt("x") + ";" + s.getInt("y") + ";" + s.getInt("z");
                locToId.put(key2, id);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Не удалось сохранить data.yml: " + e.getMessage());
        }
    }

    private static String keyOf(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    private void register(int id, Block block) {
        unregister(id);
        locToId.put(keyOf(block), id);
        data.set("gifts." + id + ".world", block.getWorld().getName());
        data.set("gifts." + id + ".x", block.getX());
        data.set("gifts." + id + ".y", block.getY());
        data.set("gifts." + id + ".z", block.getZ());
        saveData();
    }

    private void unregister(int id) {
        locToId.values().removeIf(v -> v == id);
        data.set("gifts." + id, null);
        saveData();
    }

    private static boolean isHead(Block b) {
        return b.getType() == Material.PLAYER_HEAD || b.getType() == Material.PLAYER_WALL_HEAD;
    }

    private String msg(String path, String def) {
        return getConfig().getString("messages." + path, def);
    }

    // ---------------- Сбор подарков ----------------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        Integer id = locToId.get(keyOf(b));
        if (id == null) return;

        e.setCancelled(true);
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();
        String path = "players." + uuid + ".found";
        List<Integer> found = new ArrayList<>(data.getIntegerList(path));
        int total = getConfig().getInt("gifts-count", 5);

        if (found.contains(id)) {
            p.sendActionBar(LEGACY.deserialize(msg("already", "&cТы уже забрал этот подарок!")));
            return;
        }

        found.add(id);
        data.set(path, found);

        Location center = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, center, 20, 0.3, 0.3, 0.3);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);

        String found1 = msg("found", "&aТы нашёл подарок! &e{found}/{total}")
                .replace("{found}", String.valueOf(found.size()))
                .replace("{total}", String.valueOf(total));
        p.sendActionBar(LEGACY.deserialize(found1));

        String donePath = "players." + uuid + ".completed";
        if (found.size() >= total && !data.getBoolean(donePath)) {
            data.set(donePath, true);
            for (String cmd : getConfig().getStringList("reward-commands")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()));
            }
            p.showTitle(Title.title(
                    LEGACY.deserialize(msg("reward-title", "&6&lВсе подарки собраны!")),
                    LEGACY.deserialize(msg("reward-subtitle", "&fТы получил &b3 зимних кейса")),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofSeconds(1))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            Bukkit.broadcast(LEGACY.deserialize(
                    msg("completed", "&6[Подарки] &e{player} &fсобрал все подарки!").replace("{player}", p.getName())));
        }
        saveData();
    }

    // ---------------- Защита подарков ----------------

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        Integer id = locToId.get(keyOf(e.getBlock()));
        if (id == null) return;
        if (e.getPlayer().hasPermission("gifthunt.admin") && e.getPlayer().isSneaking()) {
            unregister(id);
            e.getPlayer().sendMessage(Component.text("§eПодарок №" + id + " удалён."));
            return;
        }
        e.setCancelled(true);
        if (e.getPlayer().hasPermission("gifthunt.admin")) {
            e.getPlayer().sendMessage(Component.text("§7Чтобы сломать подарок, ломай его с зажатым шифтом."));
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> locToId.containsKey(keyOf(b)));
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> locToId.containsKey(keyOf(b)));
    }

    // ---------------- Команды ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("gifthunt.admin")) {
            sender.sendMessage(Component.text("§cНет прав."));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(Component.text("§e/" + label + " place <1-5> §7- поставить голову-подарок"));
            sender.sendMessage(Component.text("§e/" + label + " add <1-5> §7- зарегистрировать голову, на которую смотришь"));
            sender.sendMessage(Component.text("§e/" + label + " remove <номер> §7| §e/" + label + " list §7| §e/" + label + " reset <ник|all> §7| §e/" + label + " reload"));
            return true;
        }

        int total = getConfig().getInt("gifts-count", 5);

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "add", "place" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Component.text("§cТолько для игроков."));
                    return true;
                }
                int id = parseId(args, total);
                if (id < 0) {
                    sender.sendMessage(Component.text("§cУкажи номер подарка от 1 до " + total));
                    return true;
                }
                if (args[0].equalsIgnoreCase("add")) {
                    Block target = p.getTargetBlockExact(6);
                    if (target == null || !isHead(target)) {
                        sender.sendMessage(Component.text("§cСмотри на голову (PLAYER_HEAD) в пределах 6 блоков."));
                        return true;
                    }
                    register(id, target);
                    sender.sendMessage(Component.text("§aГолова зарегистрирована как подарок №" + id));
                } else {
                    RayTraceResult r = p.rayTraceBlocks(6.0);
                    if (r == null || r.getHitBlock() == null || r.getHitBlockFace() == null) {
                        sender.sendMessage(Component.text("§cСмотри на блок, на который нужно поставить подарок."));
                        return true;
                    }
                    Block place = r.getHitBlock().getRelative(r.getHitBlockFace());
                    if (!place.getType().isAir()) {
                        sender.sendMessage(Component.text("§cТам занято."));
                        return true;
                    }
                    place.setType(Material.PLAYER_HEAD);
                    if (place.getBlockData() instanceof Rotatable rot) {
                        BlockFace face = p.getFacing().getOppositeFace();
                        rot.setRotation(face);
                        place.setBlockData(rot);
                    }
                    String tex = getConfig().getString("texture", "");
                    if (tex != null && !tex.isBlank()) {
                        BlockState st = place.getState();
                        if (st instanceof Skull skull) {
                            PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), null);
                            profile.setProperty(new ProfileProperty("textures", tex));
                            skull.setPlayerProfile(profile);
                            skull.update();
                        }
                    } else {
                        sender.sendMessage(Component.text("§7texture в config.yml пуст: поставлена обычная голова."));
                    }
                    register(id, place);
                    sender.sendMessage(Component.text("§aПодарок №" + id + " поставлен."));
                }
            }
            case "remove" -> {
                int id = parseId(args, total);
                if (id < 0) {
                    sender.sendMessage(Component.text("§cУкажи номер подарка от 1 до " + total));
                    return true;
                }
                unregister(id);
                sender.sendMessage(Component.text("§eПодарок №" + id + " убран из списка (блок остался в мире)."));
            }
            case "list" -> {
                if (locToId.isEmpty()) {
                    sender.sendMessage(Component.text("§cПодарков нет."));
                } else {
                    locToId.forEach((k, v) -> sender.sendMessage(Component.text("§e№" + v + " §7- " + k.replace(';', ' '))));
                }
            }
            case "reset" -> {
                if (args.length < 2) {
                    sender.sendMessage(Component.text("§cУкажи ник или all."));
                    return true;
                }
                if (args[1].equalsIgnoreCase("all")) {
                    data.set("players", null);
                } else {
                    var off = Bukkit.getOfflinePlayerIfCached(args[1]);
                    if (off == null) {
                        sender.sendMessage(Component.text("§cИгрок не найден."));
                        return true;
                    }
                    data.set("players." + off.getUniqueId(), null);
                }
                saveData();
                sender.sendMessage(Component.text("§aПрогресс сброшен."));
            }
            case "reload" -> {
                reloadConfig();
                loadData();
                sender.sendMessage(Component.text("§aПерезагружено."));
            }
            default -> sender.sendMessage(Component.text("§cНеизвестная подкоманда."));
        }
        return true;
    }

    private int parseId(String[] args, int total) {
        if (args.length < 2) return -1;
        try {
            int id = Integer.parseInt(args[1]);
            return id >= 1 && id <= total ? id : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("gifthunt.admin")) return out;
        if (args.length == 1) {
            out.addAll(List.of("add", "place", "remove", "list", "reset", "reload"));
        } else if (args.length == 2 && List.of("add", "place", "remove").contains(args[0].toLowerCase(Locale.ROOT))) {
            for (int i = 1; i <= getConfig().getInt("gifts-count", 5); i++) out.add(String.valueOf(i));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            out.add("all");
            Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
  }
              
