package pl.bosy.eventowki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;

import java.util.*;

public class Eventowki extends JavaPlugin implements Listener {
    private NamespacedKey key;
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Mark> marks = new HashMap<>();   // poswietlony -> kto go poswietlil
    private final Map<UUID, Long> shields = new HashMap<>(); // nietykalnosc do kiedy
    private NamespacedKey killsKey, untilKey, boostKey;
    private record Mark(UUID owner, long until) { }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        key = new NamespacedKey(this, "typ");
        killsKey = new NamespacedKey(this, "kille");
        untilKey = new NamespacedKey(this, "do");
        boostKey = new NamespacedKey(this, "boost");
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, () -> { removeExpired(); effects(); }, 20L, 20L);
    }

    private String type(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private ItemStack crown(String id, String name, NamedTextColor color, int prot, String model, String... lore) {
        ItemStack item = new ItemStack(Material.NETHERITE_HELMET);
        ItemMeta meta = item.getItemMeta();
        base(meta, id, name, color, model, lore);
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.PROTECTION, prot, true);
        meta.addEnchant(Enchantment.RESPIRATION, 3, true);
        meta.addEnchant(Enchantment.AQUA_AFFINITY, 1, true);
        if (id.equals("boss")) meta.addEnchant(Enchantment.THORNS, 3, true);
        // brak modelu zbroi = na glowie renderuje sie model 3D przedmiotu
        EquippableComponent eq = meta.getEquippable();
        eq.setSlot(EquipmentSlot.HEAD);
        eq.setModel(null);
        eq.setEquipSound(Sound.ITEM_ARMOR_EQUIP_NETHERITE);
        meta.setEquippable(eq);
        item.setItemMeta(meta);
        return item;
    }

    private void base(ItemMeta meta, String id, String name, NamedTextColor color, String model, String... lore) {
        meta.displayName(Component.text(name, color, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(Arrays.stream(lore)
                .map(l -> (Component) Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false))
                .toList());
        meta.setItemModel(new NamespacedKey("eventowki", model));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
    }

    private ItemStack create(String id) {
        return switch (id) {
            case "boss" -> crown(id, "Korona Bossa", NamedTextColor.AQUA, 5, "korona_bossa",
                    "Siła II, Szybkość III, Odporność III,", "Odporność na ogień I, Szczęście II, Regeneracja I", "Eventówka");
            case "tworca" -> crown(id, "Korona Twórcy", NamedTextColor.AQUA, 3, "korona_tworcy",
                    "Siła I, Szybkość II, Szczęście I", "Eventówka");
            case "sakura" -> crown(id, "Korona Sakury", NamedTextColor.LIGHT_PURPLE, 3, "korona_sakury",
                    "Szybkość II, Regeneracja I, Szczęście I", "Eventówka");
            case "rog" -> {
                ItemStack item = new ItemStack(Material.GOAT_HORN);
                MusicInstrumentMeta meta = (MusicInstrumentMeta) item.getItemMeta();
                meta.setInstrument(MusicInstrument.CALL_GOAT_HORN);
                base(meta, id, "Róg Bossa", NamedTextColor.DARK_RED, "rog_bossa",
                        "Zew Bossa: poświetla wrogów i bijesz ich mocniej,", "5 s nietykalności z odbiciem, potem Odporność II", "Eventówka");
                item.setItemMeta(meta);
                yield item;
            }
            case "miecz" -> {
                ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
                ItemMeta meta = item.getItemMeta();
                base(meta, id, "Miecz Bossa", NamedTextColor.DARK_RED, "miecz_bossa");
                meta.setUnbreakable(true);
                meta.addEnchant(Enchantment.SHARPNESS, 6, true);
                meta.addEnchant(Enchantment.FIRE_ASPECT, 2, true);
                meta.addEnchant(Enchantment.LOOTING, 3, true);
                meta.addEnchant(Enchantment.SWEEPING_EDGE, 3, true);
                swordLore(meta, 0);
                item.setItemMeta(meta);
                yield item;
            }
            default -> null;
        };
    }

    private void give(Player p, PotionEffectType t, int level) {
        p.addPotionEffect(new PotionEffect(t, 50, level - 1, true, false, true));
    }

    private void effects() {
        for (Player p : getServer().getOnlinePlayers()) {
            String t = type(p.getInventory().getHelmet());
            if (t == null) continue;
            switch (t) {
                case "boss" -> {
                    give(p, PotionEffectType.STRENGTH, boosted(p) ? 3 : 2);
                    give(p, PotionEffectType.SPEED, 3);
                    give(p, PotionEffectType.RESISTANCE, 3);
                    give(p, PotionEffectType.FIRE_RESISTANCE, 1);
                    give(p, PotionEffectType.LUCK, 2);
                    regen(p);
                }
                case "tworca" -> {
                    give(p, PotionEffectType.STRENGTH, 1);
                    give(p, PotionEffectType.SPEED, 2);
                    give(p, PotionEffectType.LUCK, 1);
                }
                case "sakura" -> {
                    give(p, PotionEffectType.SPEED, 2);
                    give(p, PotionEffectType.LUCK, 1);
                    regen(p);
                }
                default -> { }
            }
        }
    }

    @EventHandler
    public void onHorn(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!"rog".equals(type(e.getItem()))) return;
        Player p = e.getPlayer();
        if (p.hasCooldown(Material.GOAT_HORN)) return;
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(p.getUniqueId(), 0L) - now;
        if (left > 0) {
            e.setCancelled(true);
            p.sendActionBar(Component.text("Róg gotowy za " + (left / 1000 + 1) + " s", NamedTextColor.RED));
            return;
        }
        int cd = getConfig().getInt("rog.cooldown-sekundy");
        cooldowns.put(p.getUniqueId(), now + cd * 1000L);
        // dzwiek "Call" gra sama gra; cooldown ustawiamy tick pozniej, zeby nie nadpisala go
        getServer().getScheduler().runTask(this, () -> p.setCooldown(Material.GOAT_HORN, cd * 20));

        double r = getConfig().getDouble("rog.zasieg");
        int debuff = getConfig().getInt("rog.efekt-na-wrogach-sekundy") * 20;
        for (Entity en : p.getNearbyEntities(r, r, r)) {
            if (!(en instanceof LivingEntity le) || en instanceof ArmorStand) continue;
            if (le instanceof Player other && (other.getGameMode() == GameMode.CREATIVE
                    || other.getGameMode() == GameMode.SPECTATOR)) continue;
            var dir = le.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (dir.lengthSquared() > 0.01) {
                le.setVelocity(dir.normalize().multiply(getConfig().getDouble("rog.odrzut")).setY(0.5));
            }
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, debuff, 1));
            le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, debuff, 0));
            marks.put(le.getUniqueId(), new Mark(p.getUniqueId(), now + debuff * 50L));
        }
        int shield = getConfig().getInt("rog.nietykalnosc-sekundy");
        shields.put(p.getUniqueId(), now + shield * 1000L);
        getServer().getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && !p.isDead()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,
                        getConfig().getInt("rog.odpornosc-gracza-sekundy") * 20, 1));
            }
        }, shield * 20L);
        p.getWorld().spawnParticle(Particle.SONIC_BOOM, p.getLocation().add(0, 1, 0), 1);
    }

    private void regen(Player p) {
        // dluzszy czas, inaczej regeneracja nigdy nie zdazy tyknac
        PotionEffect e = p.getPotionEffect(PotionEffectType.REGENERATION);
        if (e == null || (e.getAmplifier() == 0 && e.getDuration() < 20)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 110, 0, true, false, true));
        }
    }

    // bonus na poswietlonych: tyle co Sila II (+6), dodaje sie do efektu Sily
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMarkedHit(EntityDamageByEntityEvent e) {
        Mark m = marks.get(e.getEntity().getUniqueId());
        if (m == null || m.until() < System.currentTimeMillis()) return;
        if (m.owner().equals(e.getDamager().getUniqueId())) {
            e.setDamage(e.getDamage() + getConfig().getDouble("rog.bonus-obrazen"));
        }
    }

    // nietykalnosc po rogu: obrazenia wracaja do atakujacego
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onShield(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (shields.getOrDefault(p.getUniqueId(), 0L) < System.currentTimeMillis()) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID
                || e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        e.setCancelled(true);
        if (!(e instanceof EntityDamageByEntityEvent hit)) return;
        Entity source = hit.getDamager();
        if (source instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) source = shooter;
        if (source instanceof LivingEntity attacker && attacker != p) attacker.damage(e.getDamage());
    }

    private void swordLore(ItemMeta meta, int kills) {
        String status = kills >= getConfig().getInt("miecz.kille-do-ulepszenia")
                ? "Ulepszony: Sharpness VIII"
                : "Zabójstwa: " + kills + "/" + getConfig().getInt("miecz.kille-do-ulepszenia");
        meta.lore(List.of(Component.text(status, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("Eventówka", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || killer == e.getEntity()) return;
        if (!(e.getEntity() instanceof Player) && !getConfig().getBoolean("miecz.licz-moby")) return;
        ItemStack helmet = killer.getInventory().getHelmet();
        // w czasie boosta licznik stoi, rusza od 0 po 2 godzinach
        if ("boss".equals(type(helmet)) && !boostActive(helmet)) {
            setKills(helmet, getKills(helmet) + 1);
            killer.getInventory().setHelmet(helmet);
        }
        if (!(e.getEntity().getLastDamageCause() instanceof EntityDamageByEntityEvent hit)
                || hit.getDamager() != killer) return;
        ItemStack sword = killer.getInventory().getItemInMainHand();
        if (!"miecz".equals(type(sword))) return;
        setKills(sword, getKills(sword) + 1);
        killer.getInventory().setItemInMainHand(sword);
    }

    private int getKills(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(killsKey, PersistentDataType.INTEGER, 0);
    }

    private boolean boostActive(ItemStack item) {
        Long until = item.getItemMeta().getPersistentDataContainer().get(boostKey, PersistentDataType.LONG);
        return until != null && until > System.currentTimeMillis();
    }

    private void setKills(ItemStack item, int kills) {
        String id = type(item);
        ItemMeta meta = item.getItemMeta();
        var data = meta.getPersistentDataContainer();
        if ("miecz".equals(id)) {
            data.set(killsKey, PersistentDataType.INTEGER, kills);
            meta.addEnchant(Enchantment.SHARPNESS,
                    kills >= getConfig().getInt("miecz.kille-do-ulepszenia") ? 8 : 6, true);
            swordLore(meta, kills);
        } else if ("boss".equals(id)) {
            int need = getConfig().getInt("korona.kille-do-boosta");
            data.remove(boostKey);
            String line = "Licznik: " + kills + "/" + need;
            if (kills >= need) {
                long until = System.currentTimeMillis() + getConfig().getInt("korona.boost-minuty") * 60_000L;
                data.set(boostKey, PersistentDataType.LONG, until);
                kills = 0;
                line = "Boost: Siła III do " + date(until);
            }
            data.set(killsKey, PersistentDataType.INTEGER, kills);
            List<Component> lore = new ArrayList<>(meta.hasLore() ? meta.lore() : List.of());
            var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
            lore.removeIf(c -> plain.serialize(c).startsWith("Licznik:") || plain.serialize(c).startsWith("Boost:"));
            lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
        }
        timeLore(meta);
        item.setItemMeta(meta);
    }

    private String date(long ms) {
        return java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                .withZone(java.time.ZoneId.of("Europe/Warsaw")).format(java.time.Instant.ofEpochMilli(ms));
    }

    // czy boost trwa; po jego koncu zeruje licznik i opis
    private boolean boosted(Player p) {
        ItemStack helmet = p.getInventory().getHelmet();
        if (helmet == null || helmet.getType().isAir() || !"boss".equals(type(helmet))) return false;
        if (boostActive(helmet)) return true;
        if (helmet.getItemMeta().getPersistentDataContainer().has(boostKey, PersistentDataType.LONG)) {
            setKills(helmet, 0);
            p.getInventory().setHelmet(helmet);
        }
        return false;
    }

    private int parseKills(String text) {
        return text.matches("\\d{1,6}") ? Integer.parseInt(text) : -1;
    }

    // czas w ms, 0 = na zawsze, -1 = zly zapis
    private long parseTime(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.equals("nazawsze") || t.equals("zawsze")) return 0;
        var m = java.util.regex.Pattern.compile("(\\d{1,6})(s|m|min|h|d|dni|l|lat|lata|rok)").matcher(t);
        if (!m.matches()) return -1;
        long unit = switch (m.group(2)) {
            case "s" -> 1L;
            case "m", "min" -> 60L;
            case "h" -> 3600L;
            case "d", "dni" -> 86400L;
            default -> 31536000L;
        };
        long n = Long.parseLong(m.group(1));
        return n == 0 ? -1 : n * unit * 1000L;
    }

    private void setTime(ItemStack item, long ms) {
        ItemMeta meta = item.getItemMeta();
        if (ms == 0) meta.getPersistentDataContainer().remove(untilKey);
        else meta.getPersistentDataContainer().set(untilKey, PersistentDataType.LONG, System.currentTimeMillis() + ms);
        timeLore(meta);
        item.setItemMeta(meta);
    }

    private void timeLore(ItemMeta meta) {
        List<Component> lore = new ArrayList<>(meta.hasLore() ? meta.lore() : List.of());
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        lore.removeIf(c -> plain.serialize(c).startsWith("Ważność:"));
        Long until = meta.getPersistentDataContainer().get(untilKey, PersistentDataType.LONG);
        String text = until == null ? "na zawsze" : "do " + java.time.format.DateTimeFormatter
                .ofPattern("dd.MM.yyyy HH:mm").withZone(java.time.ZoneId.of("Europe/Warsaw"))
                .format(java.time.Instant.ofEpochMilli(until));
        lore.add(Component.text("Ważność: " + text, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
    }

    private boolean expired(ItemStack item) {
        if (type(item) == null) return false;
        Long until = item.getItemMeta().getPersistentDataContainer().get(untilKey, PersistentDataType.LONG);
        return until != null && until <= System.currentTimeMillis();
    }

    private void clean(Inventory inv) {
        ItemStack[] items = inv.getContents();
        for (int i = 0; i < items.length; i++) {
            if (expired(items[i])) inv.setItem(i, null);
        }
    }

    private void removeExpired() {
        for (Player p : getServer().getOnlinePlayers()) {
            clean(p.getInventory());
            clean(p.getEnderChest());
            if (expired(p.getItemOnCursor())) p.setItemOnCursor(null);
        }
    }

    @EventHandler
    public void onOpen(org.bukkit.event.inventory.InventoryOpenEvent e) {
        clean(e.getInventory());
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (expired(e.getItem().getItemStack())) {
            e.setCancelled(true);
            e.getItem().remove();
        }
    }

    // eventowki na ziemi: nie znikaja i nic ich nie niszczy
    @EventHandler
    public void onDespawn(ItemDespawnEvent e) {
        ItemStack item = e.getEntity().getItemStack();
        if (type(item) != null && !expired(item)) e.setCancelled(true);
    }

    @EventHandler
    public void onItemDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Item i && type(i.getItemStack()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onGrindstone(PrepareGrindstoneEvent e) {
        for (ItemStack i : e.getInventory().getStorageContents()) {
            if (type(i) != null) e.setResult(null);
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        int kills = -1;
        List<String> rest = new ArrayList<>();

        for (String arg : args) {
            if (arg.toLowerCase(Locale.ROOT).startsWith("kille:")) {
                kills = parseKills(arg.substring(6));
                if (kills < 0) return false;
            } else {
                rest.add(arg);
            }
        }

        args = rest.toArray(new String[0]);
        if (args.length == 0 || args.length > 3) return false;

        // /eventowka kille <ile>
        if (args[0].equalsIgnoreCase("kille")) {
            int n = args.length == 2 ? parseKills(args[1]) : -1;
            if (!(s instanceof Player pl) || n < 0) return false;

            ItemStack held = pl.getInventory().getItemInMainHand();
            if (!"miecz".equals(type(held)) && !"boss".equals(type(held))) return false;

            setKills(held, n);
            s.sendMessage(Component.text("Ustawiono kille", NamedTextColor.GREEN));
            return true;
        }

        // /eventowka czas <ile>
        if (args[0].equalsIgnoreCase("czas")) {
            long ms = args.length == 2 ? parseTime(args[1]) : -1;
            if (!(s instanceof Player pl) || ms < 0) return false;

            ItemStack held = pl.getInventory().getItemInMainHand();
            if (type(held) == null) return false;

            setTime(held, ms);
            s.sendMessage(Component.text("Ustawiono czas", NamedTextColor.GREEN));
            return true;
        }

        // /eventowka <typ> [czas] albo /eventowka <typ> <gracz> [czas]
        ItemStack item = create(args[0].toLowerCase(Locale.ROOT));
        Player target = s instanceof Player pl ? pl : null;
        long ms = 0L;

        if (args.length == 2) {
            long parsed = parseTime(args[1]);
            if (parsed >= 0) {
                ms = parsed;
            } else {
                target = getServer().getPlayerExact(args[1]);
            }
        } else if (args.length == 3) {
            target = getServer().getPlayerExact(args[1]);
            ms = parseTime(args[2]);
        }

        if (target == null || item == null || ms < 0) return false;

        setTime(item, ms);
        setKills(item, Math.max(kills, 0));

        final Player finalTarget = target;
        final ItemStack finalItem = item;

        finalTarget.getInventory().addItem(finalItem).values()
                .forEach(left -> finalTarget.getWorld()
                        .dropItem(finalTarget.getLocation(), left));

        s.sendMessage(Component.text(
                "Dano eventówkę graczowi " + finalTarget.getName(),
                NamedTextColor.GREEN
        ));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        return args.length == 1
                ? List.of("boss", "tworca", "sakura", "rog", "miecz", "czas", "kille")
                : null;
    }
}
