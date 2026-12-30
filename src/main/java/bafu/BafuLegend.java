package bafu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import java.util.function.Consumer;

public class BafuLegend extends JavaPlugin implements Listener {

    private enum Senjata {
        TONGKAT("Tongkat Ender", Material.BLAZE_ROD, Color.fromRGB(255, 225, 120), "Peluru Ender", "Badai Ender"),
        BUSUR("Busur Silang Void", Material.CARROT_ON_A_STICK, Color.fromRGB(40, 200, 255), "Baut Void", "Tembakan Kipas"),
        DARAH("Pedang Darah", Material.NETHERITE_SWORD, Color.fromRGB(160, 60, 230), "Tebasan Darah", "Hisap Darah"),
        SABIT("Sabit Racun", Material.NETHERITE_HOE, Color.fromRGB(230, 30, 40), "Sapuan Racun", "Rawa Racun"),
        TENGKORAK("Pedang Tengkorak", Material.NETHERITE_SWORD, Color.fromRGB(60, 180, 255), "Napas Neraka", "Cincin Api"),
        KAPAK("Kapak Iblis", Material.NETHERITE_AXE, Color.fromRGB(90, 240, 50), "Lompat Iblis", "Raungan Iblis");

        final String nama, jurus1, jurus2;
        final Material bahan;
        final Color warna;

        Senjata(String nama, Material bahan, Color warna, String jurus1, String jurus2) {
            this.nama = nama; this.bahan = bahan; this.warna = warna; this.jurus1 = jurus1; this.jurus2 = jurus2;
        }

        String id() { return name().toLowerCase(Locale.ROOT); }
    }

    private NamespacedKey key;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private boolean dariJurus;
    private final Set<ItemDisplay> tampilan = new HashSet<>();
    private final Set<UUID> tanpaJatuh = new HashSet<>();

    @Override public void onDisable() {
        for (ItemDisplay x : tampilan) x.remove();
        tampilan.clear();
    }

    @Override public void onEnable() {
        saveDefaultConfig();
        key = new NamespacedKey(this, "senjata");
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) return false;
        Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player p ? p : null);
        if (t == null) { s.sendMessage("Player tidak ditemukan."); return true; }
        boolean ketemu = false;
        for (Senjata w : Senjata.values()) {
            if (a[0].equalsIgnoreCase("all") || a[0].equalsIgnoreCase(w.id())) { beri(t, w); ketemu = true; }
        }
        return ketemu;
    }

    private void beri(Player p, Senjata w) {
        ItemStack it = new ItemStack(w.bahan);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(w.nama, NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(
                Component.text("Klik kanan: " + w.jurus1, NamedTextColor.GRAY),
                Component.text("Shift + klik kanan: " + w.jurus2, NamedTextColor.GRAY)));
        m.setUnbreakable(true);
        m.setItemModel(new NamespacedKey("bafu", w.id()));
        m.getPersistentDataContainer().set(key, PersistentDataType.STRING, w.id());
        it.setItemMeta(m);
        p.getInventory().addItem(it).values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
    }

    private Senjata cek(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String id = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        for (Senjata w : Senjata.values()) if (w.id().equals(id)) return w;
        return null;
    }

    @EventHandler public void onKlik(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Senjata w = cek(e.getItem());
        if (w == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        boolean shift = p.isSneaking();
        String jurus = shift ? w.jurus2 : w.jurus1;

        String k = p.getUniqueId() + ":" + w.id() + ":" + shift;
        long now = System.currentTimeMillis(), sampai = cooldowns.getOrDefault(k, 0L);
        if (now < sampai) {
            p.sendActionBar(Component.text(jurus + ": " + ((sampai - now) / 1000 + 1) + " detik", NamedTextColor.RED));
            return;
        }
        cooldowns.put(k, now + getConfig().getInt(w.id() + (shift ? ".cooldown2" : ".cooldown")) * 1000L);
        p.sendActionBar(Component.text(jurus, NamedTextColor.GOLD));
        jurus(p, w, shift, getConfig().getDouble(w.id() + ".damage"));
    }

    private void jurus(Player p, Senjata w, boolean shift, double d) {
        Location kaki = p.getLocation();
        Vector arah = p.getEyeLocation().getDirection();
        Vector datar = kaki.getDirection().setY(0);
        Vector maju = datar.lengthSquared() < 0.001 ? new Vector(0, 0, 1) : datar.normalize();
        float yaw = (float) Math.toRadians(-kaki.getYaw());
        switch (w) {
            case TONGKAT -> {
                bunyi(p, Sound.ENTITY_EVOKER_CAST_SPELL);
                if (!shift) {
                    terbang(p, "bola_tongkat", p.getEyeLocation(), arah, 1.2, 24, 0.5f, true, l -> {
                        area(p, l, 3, d, null);
                        ledak(l, w, 3);
                    });
                } else {
                    Location pusat = target(p, 16);
                    lingkaran(pusat, "cincin_tongkat", 3.5f, 70);
                    ulang(48, t -> {
                        if (t % 4 != 0) return;
                        Location dari = pusat.clone().add(Math.random() * 8 - 4, 10, Math.random() * 8 - 4);
                        terbang(p, "bola_tongkat", dari, new Vector(0, -1, 0), 0.9, 14, 0.45f, false, l -> {
                            area(p, l, 2.5, d * 0.35, null);
                            ledak(l, w, 1.5f);
                        });
                    });
                }
            }
            case BUSUR -> {
                bunyi(p, Sound.ITEM_CROSSBOW_SHOOT);
                if (!shift) panah(p, w, arah, d, false);
                else {
                    lingkaran(kaki, "cincin_busur", 1.5f, 15);
                    for (int i = -2; i <= 2; i++) panah(p, w, arah.clone().rotateAroundY(i * 0.18), d * 0.35, true);
                }
            }
            case DARAH -> {
                bunyi(p, Sound.ENTITY_PLAYER_ATTACK_SWEEP);
                if (!shift) gelombang(p, "tebas_darah", w, maju, yaw, d);
                else {
                    lingkaran(kaki, "cincin_darah", 3.5f, 24);
                    int jumlah = 0;
                    for (LivingEntity x : dekat(p, kaki, 5)) {
                        if (!kena(p, x, d)) continue;
                        jumlah++;
                        ItemDisplay bola = efekModel("bola_darah", x.getLocation().add(0, 1, 0), 0.35f);
                        Location awal = bola.getLocation();
                        ulang(16, t -> {
                            Vector jarak = p.getLocation().add(0, 1, 0).toVector().subtract(awal.toVector()).multiply(t / 15.0);
                            bola.teleport(awal.clone().add(jarak).add(0, Math.sin(t / 15.0 * Math.PI) * 1.5, 0));
                        }, () -> hapus(bola));
                    }
                    double max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
                    p.setHealth(Math.min(max, p.getHealth() + jumlah * 3));
                }
            }
            case SABIT -> {
                bunyi(p, Sound.ENTITY_WITHER_SHOOT);
                if (!shift) {
                    area(p, kaki, 4.5, d, this::racun);
                    lingkaran(kaki, "cincin_sabit", 3f, 16);
                    ItemDisplay sabit = efekModel("sabit", kaki.clone().add(0, 1, 0), 1.6f);
                    ulang(14, t -> {
                        float putar = t * 0.5f;
                        Location l = p.getLocation().add(Math.sin(putar) * 2, 1, Math.cos(putar) * 2);
                        sabit.teleport(l);
                        pose(sabit, 1.6f, new Quaternionf().rotateY(putar).rotateX(1.5708f));
                        debu(l, w, 8);
                    }, () -> hapus(sabit));
                } else {
                    Location pusat = target(p, 14);
                    lingkaran(pusat, "cincin_sabit", 4f, 100);
                    ulang(100, t -> {
                        if (t % 10 == 0) muncul("tengkorak_sabit", pusat.clone().add(Math.random() * 6 - 3, 0, Math.random() * 6 - 3), 0.5f, 18, 0.1);
                        if (t % 20 == 0) area(p, pusat, 4, d * 0.4, this::racun);
                    });
                }
            }
            case TENGKORAK -> {
                bunyi(p, Sound.ENTITY_BLAZE_SHOOT);
                if (!shift) {
                    Set<LivingEntity> sudah = new HashSet<>();
                    ItemDisplay kepala = efekModel("tengkorak_tengkorak", p.getEyeLocation().add(arah), 0.4f);
                    pose(kepala, 0.4f, new Quaternionf().rotateY(yaw));
                    Location mata = p.getEyeLocation();
                    ulang(14, t -> {
                        Location l = mata.clone().add(arah.clone().multiply(1 + t * 0.6));
                        kepala.teleport(l);
                        pose(kepala, 0.4f + t * 0.07f, new Quaternionf().rotateY(yaw));
                        l.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, l, 25, 0.3 + t * 0.06, 0.3, 0.3 + t * 0.06, 0.02);
                        for (LivingEntity x : dekat(p, l, 1.6)) if (sudah.add(x) && kena(p, x, d)) x.setFireTicks(100);
                    }, () -> hapus(kepala));
                } else {
                    area(p, kaki, 6, d * 1.3, x -> x.setFireTicks(120));
                    lingkaran(kaki, "cincin_tengkorak", 5f, 20);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        muncul("bola_tengkorak", kaki.clone().add(Math.cos(a) * 4, 0, Math.sin(a) * 4), 0.8f, 22, 0.12);
                    }
                    kaki.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, kaki, 120, 3, 0.3, 3, 0.05);
                }
            }
            case KAPAK -> {
                if (!shift) lompat(p, w, maju, d);
                else {
                    bunyi(p, Sound.ENTITY_ENDER_DRAGON_GROWL);
                    efek(p, PotionEffectType.STRENGTH, 160, 1);
                    efek(p, PotionEffectType.SPEED, 160, 1);
                    area(p, kaki, 7, d * 0.5, x -> {
                        efek(x, PotionEffectType.WEAKNESS, 100, 0);
                        Vector dorong = x.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                        if (dorong.lengthSquared() > 0.001) x.setVelocity(dorong.normalize().multiply(1.2).setY(0.5));
                    });
                    lingkaran(kaki, "cincin_kapak", 6f, 20);
                    muncul("tengkorak_kapak", kaki.clone().add(0, 2.5, 0), 1.2f, 30, 0.04);
                    ItemDisplay sayap = efekModel("sayap_kapak", p.getLocation().add(0, 1.4, 0), 1.2f);
                    ulang(160, t -> {
                        Location badan = p.getLocation();
                        Vector belakang = badan.getDirection().setY(0);
                        if (belakang.lengthSquared() > 0.001) belakang.normalize().multiply(-0.5);
                        sayap.teleport(badan.add(belakang).add(0, 1.4, 0));
                        pose(sayap, 1.2f + (float) Math.sin(t * 0.3) * 0.12f, new Quaternionf().rotateY((float) Math.toRadians(-p.getLocation().getYaw())));
                        if (!p.isOnline() || p.isDead()) sayap.remove();
                    }, () -> hapus(sayap));
                }
            }
        }
    }

    // meledak saat benar-benar mendarat (maksimal 5 detik di udara)
    private void lompat(Player p, Senjata w, Vector datar, double d) {
        bunyi(p, Sound.ENTITY_RAVAGER_ATTACK);
        p.setVelocity(datar.clone().multiply(1.1).setY(0.9));
        tanpaJatuh.add(p.getUniqueId());
        ItemDisplay kapak = efekModel("kapak", p.getLocation().add(0, 2, 0), 1.5f);
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                t++;
                Location l = p.getLocation();
                boolean mendarat = t > 5 && !l.clone().subtract(0, 0.2, 0).getBlock().isPassable();
                if (!p.isOnline() || p.isDead() || mendarat || t >= 100 || p.isInWater()) {
                    if (mendarat) {
                        ledak(l, w, 5);
                        bunyi(p, Sound.ENTITY_GENERIC_EXPLODE);
                        area(p, l, 5, d * 1.4, x -> x.setVelocity(new Vector(0, 0.8, 0)));
                    }
                    hapus(kapak);
                    UUID id = p.getUniqueId();
                    getServer().getScheduler().runTaskLater(BafuLegend.this, () -> tanpaJatuh.remove(id), 10L);
                    cancel();
                    return;
                }
                kapak.teleport(l.add(0, 2.2, 0));
                pose(kapak, 1.5f, new Quaternionf().rotateY((float) Math.toRadians(-l.getYaw() + 90)).rotateZ(-t * 0.7f));
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    @EventHandler public void onJatuh(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && tanpaJatuh.contains(e.getEntity().getUniqueId())) e.setCancelled(true);
    }

    // ===== mesin animasi =====
    private ItemDisplay efekModel(String model, Location l, float ukuran) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey("bafu", model));
        it.setItemMeta(m);
        Location di = l.clone();
        di.setYaw(0);
        di.setPitch(0);
        ItemDisplay x = di.getWorld().spawn(di, ItemDisplay.class, e -> {
            e.setItemStack(it);
            e.setPersistent(false);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setTeleportDuration(2);
        });
        pose(x, ukuran, new Quaternionf());
        tampilan.add(x);
        return x;
    }

    private void pose(ItemDisplay x, float ukuran, Quaternionf putar) {
        x.setInterpolationDelay(0);
        x.setInterpolationDuration(2);
        x.setTransformation(new Transformation(new Vector3f(), putar, new Vector3f(ukuran, ukuran, ukuran), new Quaternionf()));
    }

    private void hapus(ItemDisplay x) {
        x.remove();
        tampilan.remove(x);
    }

    // cincin sihir rebah di tanah: membesar, berputar, lalu hilang
    private void lingkaran(Location l, String model, float ukuran, int lama) {
        ItemDisplay x = efekModel(model, l.clone().add(0, 0.15, 0), 0.2f);
        ulang(lama, t -> {
            float s = ukuran * Math.min(1f, (t + 1) / 6f) * Math.min(1f, (lama - t) / 5f);
            pose(x, s, new Quaternionf().rotateY(t * 0.12f).rotateX(1.5708f));
        }, () -> hapus(x));
    }

    // muncul dari bawah lalu naik sambil berputar
    private void muncul(String model, Location l, float ukuran, int lama, double naik) {
        ItemDisplay x = efekModel(model, l.clone().add(0, 0.5, 0), 0.1f);
        Location awal = x.getLocation();
        ulang(lama, t -> {
            x.teleport(awal.clone().add(0, t * naik, 0));
            float s = ukuran * Math.min(1f, (t + 1) / 5f) * Math.min(1f, (lama - t) / 5f);
            pose(x, s, new Quaternionf().rotateY(t * 0.25f));
        }, () -> hapus(x));
    }

    private void terbang(Player p, String model, Location dari, Vector arah, double laju, int lama, float ukuran,
                         boolean kenaMakhluk, Consumer<Location> kenaApa) {
        Location l = dari.clone();
        Vector langkah = arah.clone().normalize().multiply(laju);
        ItemDisplay x = efekModel(model, l, ukuran);
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                l.add(langkah);
                if (++t >= lama || !p.isOnline() || !l.getBlock().isPassable() || (kenaMakhluk && !dekat(p, l, 1.2).isEmpty())) {
                    hapus(x);
                    if (p.isOnline()) kenaApa.accept(l);
                    cancel();
                    return;
                }
                x.teleport(l);
                pose(x, ukuran, new Quaternionf().rotateY(t * 0.4f).rotateZ(t * 0.5f));
                l.getWorld().spawnParticle(Particle.END_ROD, l, 2, 0.1, 0.1, 0.1, 0.01);
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void panah(Player p, Senjata w, Vector arah, double d, boolean tembusJeda) {
        Location l = p.getEyeLocation();
        Vector langkah = arah.clone().normalize().multiply(1.3);
        Quaternionf putar = new Quaternionf().rotationTo(new Vector3f(0, 1, 0),
                new Vector3f((float) langkah.getX(), (float) langkah.getY(), (float) langkah.getZ()).normalize());
        ItemDisplay x = efekModel("panah_busur", l.clone().add(langkah), 0.45f);
        pose(x, 0.45f, putar);
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                l.add(langkah);
                if (++t > 22 || !p.isOnline() || !l.getBlock().isPassable()) { hapus(x); cancel(); return; }
                x.teleport(l);
                debu(l, w, 4);
                for (LivingEntity m : dekat(p, l, 1.2)) {
                    if (tembusJeda) m.setNoDamageTicks(0);
                    if (kena(p, m, d)) efek(m, PotionEffectType.SLOWNESS, 60, 1);
                    ledak(l, w, 1);
                    hapus(x);
                    cancel();
                    return;
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void gelombang(Player p, String model, Senjata w, Vector datar, float yaw, double d) {
        Location l = p.getLocation().add(0, 1, 0).add(datar);
        ItemDisplay x = efekModel(model, l, 0.6f);
        Set<LivingEntity> sudah = new HashSet<>();
        ulang(12, t -> {
            l.add(datar);
            x.teleport(l);
            pose(x, 0.6f + t * 0.12f, new Quaternionf().rotateY(yaw).rotateX(-1.2f));
            debu(l, w, 12);
            for (LivingEntity m : dekat(p, l, 2)) if (sudah.add(m)) kena(p, m, d);
        }, () -> hapus(x));
    }

    private void ledak(Location l, Senjata w, float ukuran) {
        ItemDisplay x = efekModel("bola_" + w.id(), l, 0.2f);
        ulang(7, t -> pose(x, ukuran * (t + 1) / 7f, new Quaternionf().rotateZ(t * 0.3f)), () -> hapus(x));
        l.getWorld().spawnParticle(Particle.END_ROD, l, 15, 0.2, 0.2, 0.2, 0.15);
    }

    private void racun(LivingEntity x) {
        // mayat hidup kebal racun, jadi diberi wither
        boolean mayatHidup = x instanceof Zombie || x instanceof AbstractSkeleton || x instanceof Phantom
                || x instanceof Wither || x instanceof Zoglin || x instanceof SkeletonHorse || x instanceof ZombieHorse;
        efek(x, mayatHidup ? PotionEffectType.WITHER : PotionEffectType.POISON, 80, 1);
    }

    // efek tambahan saat memukul biasa
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void onPukul(EntityDamageByEntityEvent e) {
        if (dariJurus || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity x)) return;
        Senjata w = cek(p.getInventory().getItemInMainHand());
        if (w == Senjata.SABIT) racun(x);
        if (w == Senjata.TENGKORAK) x.setFireTicks(60);
        if (w == Senjata.DARAH) efek(x, PotionEffectType.WITHER, 40, 0);
    }

    private void ulang(int lama, Consumer<Integer> aksi) {
        ulang(lama, aksi, null);
    }

    private void ulang(int lama, Consumer<Integer> aksi, Runnable selesai) {
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                if (t >= lama) {
                    if (selesai != null) selesai.run();
                    cancel();
                    return;
                }
                aksi.accept(t++);
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private List<LivingEntity> dekat(Player p, Location l, double r) {
        List<LivingEntity> hasil = new ArrayList<>();
        for (Entity en : l.getWorld().getNearbyEntities(l, r, r, r)) {
            if (!(en instanceof LivingEntity x) || en.equals(p) || en instanceof ArmorStand) continue;
            if (en instanceof Player o && (o.getGameMode() == GameMode.CREATIVE || o.getGameMode() == GameMode.SPECTATOR)) continue;
            hasil.add(x);
        }
        return hasil;
    }

    // damage lewat event biasa, jadi plugin proteksi tetap berlaku
    private boolean kena(Player p, LivingEntity x, double d) {
        if (!p.isOnline() || x.isDead()) return false;
        double sebelum = x.getHealth() + x.getAbsorptionAmount();
        dariJurus = true;
        try { x.damage(d, p); } finally { dariJurus = false; }
        return x.getHealth() + x.getAbsorptionAmount() < sebelum;
    }

    private int area(Player p, Location l, double r, double d, Consumer<LivingEntity> extra) {
        int n = 0;
        for (LivingEntity x : dekat(p, l, r)) {
            if (!kena(p, x, d)) continue;
            n++;
            if (extra != null) extra.accept(x);
        }
        return n;
    }

    private Location target(Player p, int jarak) {
        var b = p.getTargetBlockExact(jarak);
        if (b != null) return b.getLocation().add(0.5, 1, 0.5);
        return p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(8));
    }

    private void efek(LivingEntity x, PotionEffectType tipe, int tick, int level) {
        x.addPotionEffect(new PotionEffect(tipe, tick, level));
    }

    private void debu(Location l, Senjata w, int jumlah) {
        l.getWorld().spawnParticle(Particle.DUST, l, jumlah, 0.15, 0.15, 0.15, 0, new Particle.DustOptions(w.warna, 1.4f));
    }

    private void bunyi(Player p, Sound s) {
        p.getWorld().playSound(p.getLocation(), s, 1f, 1f);
    }
}
